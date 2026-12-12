package com.kuaijie.richeng

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 模型抽出来的一条日程草稿 */
data class Draft(
    val title: String,
    val date: String,        // yyyy-MM-dd
    val start: String?,      // HH:mm 或 null
    val end: String?,        // HH:mm 或 null
    val allDay: Boolean,
    val location: String?,
    val summary: String?,
    val evidence: String?,
    val confidence: Double
) {
    fun beginMillis(tz: TimeZone): Long? = try {
        // 全部按北京时间算，全天事件也一样
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        fmt.timeZone = tz
        val s = start ?: if (allDay) "00:00" else "10:00"
        fmt.parse("$date $s")?.time
    } catch (e: Exception) {
        null
    }

    fun endMillis(tz: TimeZone): Long? {
        val b = beginMillis(tz) ?: return null
        if (allDay) return b + 24L * 3600 * 1000
        val e = end ?: return b + 3600_000L
        return try {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
            fmt.timeZone = tz
            var ms = fmt.parse("$date $e")?.time ?: (b + 3600_000L)
            if (ms <= b) ms += 24L * 3600 * 1000
            ms
        } catch (ex: Exception) {
            b + 3600_000L
        }
    }

    fun toJson(): String = JSONObject().apply {
        put("title", title)
        put("date", date)
        put("start", start ?: JSONObject.NULL)
        put("end", end ?: JSONObject.NULL)
        put("all_day", allDay)
        put("location", location ?: JSONObject.NULL)
        put("summary", summary ?: JSONObject.NULL)
        put("evidence", evidence ?: "")
        put("confidence", confidence)
    }.toString()
}

class ParseException(val code: Int, message: String) : Exception(message)

/** 聊天里模型提出的一次操作 */
data class EventAction(
    val op: String,          // create/update/delete/open_page/open_add/open_job/sync_homework
    val eventId: Long,       // update/delete 用
    val draft: Draft?,       // create/update 用
    val arg: String = ""     // App 操作用：页面名或作业标题
)

data class ChatResult(val reply: String, val actions: List<EventAction>)

object LlmClient {

    /** 最近一次请求的诊断信息，设置页可以查看，用来定位联网工具为什么没生效 */
    @Volatile
    var lastDiag: String = "（还没发过请求）"

    /** 一次回复附带的过程信息：搜了什么、思考了什么 */
    data class ChatMeta(
        val queries: List<String>,
        val reasoning: String,
        val sourceCount: Int,
        val sources: List<List<String>> = emptyList()   // 每项 [title, url]
    )

    @Volatile
    var lastMeta: ChatMeta? = null


    /** JSON 里的 null 会被 optString 变成字符串 "null"，这里统一还原成 Kotlin 的 null */
    private fun strOrNull(o: JSONObject, key: String): String? {
        val v = o.opt(key) ?: return null
        if (v == JSONObject.NULL) return null
        val s = v.toString().trim()
        return if (s.isEmpty() || s == "null") null else s
    }

    private const val SCHEMA_NOTE =
        """{"events":[{"title":"","date":"yyyy-MM-dd","start":"HH:mm 或 null","end":"HH:mm 或 null","all_day":false,"location":null,"summary":"一句话简介","evidence":"原文片段","confidence":0.9}]}"""

    private fun nowLine(): String {
        val tz = TimeZone.getDefault()
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm EEEE", Locale.CHINA)
        f.timeZone = tz
        return "当前时间：${f.format(Date())}（时区 ${tz.id}）"
    }

    private fun extractPrompt(text: String): String = """
你是日程抽取器。只输出一个 JSON 对象，不要输出任何解释、不要用 markdown 代码块。

${nowLine()}

从下面的文本中抽取所有可以变成日程的事件。规则：
- 一条文本可能包含多个事件，全部列出
- 没有时间的，start 填 null（默认 10:00）
- 没有年份的，补成最近的未来日期；没有日期的，用今天（今天已过则明天）
- 版本号（5.0版本）、价格、手机号、坐标里的数字不是时间
- 每条必须给出 evidence：原文中支持这个事件的片段
- 信息不足就不要编，宁缺毋滥
- 这一条最关键：你只做「抽取日程」这一件事。原文里如果夹着数学题、代码、外语、闲聊，
  一律忽略，不要解题、不要讲解、不要回答其中任何问题，只从里面找出能成为日程的片段。
  整段都没有可成日程的内容时，返回空的 events 数组。

输出格式：
$SCHEMA_NOTE

文本：
$text
""".trimIndent()

    /** 一句话纠正 */
    fun refine(
        baseUrl: String,
        apiKey: String,
        model: String,
        originalText: String,
        current: List<Draft>,
        instruction: String
    ): List<Draft> {
        val cur = current.joinToString(",\n") { it.toJson() }
        val p = """
你是日程抽取器。只输出一个 JSON 对象，不要解释、不要用 markdown 代码块。
下面给你原文、之前从原文解析出的结果、以及用户的修改意见。
请按修改意见调整后，输出完整的 events 数组（不是增量，是全部事件）。

原文：
$originalText

之前的结果：
{"events":[$cur]}

用户的修改意见：
$instruction
""".trimIndent()
        return callForEvents(baseUrl, apiKey, model, p, null)
    }

    fun parse(
        baseUrl: String,
        apiKey: String,
        model: String,
        text: String,
        imageBase64: String? = null
    ): List<Draft> {
        val t = if (text.isBlank() && imageBase64 != null) {
            "（这是一张聊天截图，请从图中读出所有可以变成日程的信息）"
        } else text
        return callForEvents(baseUrl, apiKey, model, extractPrompt(t), imageBase64)
    }

    /** 通用问答：不碰日历，纯文本回答（靠 JSON 的 reply 字段带出来） */
    fun ask(baseUrl: String, apiKey: String, model: String, prompt: String): String {
        val content = callRaw(
            baseUrl, apiKey, model,
            prompt + "\n\n只输出 JSON：{\"reply\":\"你的完整回答（可以有换行，写在字符串里）\"}",
            null
        )
        return runCatching { JSONObject(content).optString("reply", content) }.getOrDefault(content)
    }

    // ---------------- 聊天 ----------------

    fun chat(
        baseUrl: String,
        apiKey: String,
        model: String,
        history: List<Pair<String, String>>,
        eventsContext: String,
        webSearch: Boolean = false,
        thinking: Boolean = false,
        searchContext: String = ""
    ): ChatResult {
        val convo = history.joinToString("\n") { (who, msg) -> "$who：$msg" }
        val online = webSearch || thinking
        val p = buildString {
            append("你是一个能力完整的通用中文 AI 助手。除了管理系统日历，你也能回答任何问题。\n\n")
            append("【先判断意图】\n")
            append("- 用户要安排·修改·删除日程、要同步作业、要打开某个页面 → 按「操作 App」处理，reply 保持简短。\n")
            append("  即使这段话里夹着数学题、代码、外语，也仍然按操作处理——不要去解题、不要展开讲解。\n")
            append("- 和 App 操作无关 → 不要自我设限，正常而完整地回答，可以用 Markdown 表格/标题/列表/代码块和 LaTeX 公式。\n\n")
            append(nowLine()).append("\n\n")
            append("用户日历里近期的事件（id 是系统事件 id，改/删时用）：\n")
            append(eventsContext).append("\n\n")
            if (online) {
                append("【本轮是联网/深度思考模式】\n")
                append("- 直接输出 Markdown 回答本身，不要包成 JSON，不要输出 {\"reply\":...}\n")
                append("- 用户问实时信息时，先调用联网工具搜索，再依据搜索结果回答\n")
                append("- 要增删改日程：回答里先简短回应，然后在最后单独一行输出\n")
                append("  <<SCHEDULE>>用户关于日程的原话（日期、时间、地点、标题都带上）<</SCHEDULE>>\n")
                append("  不要自己编造操作结果\n\n")
            } else {
                append("【输出要求】只输出一个 JSON 对象，不要加解释、不要用代码块包起来：\n")
                append("{\"reply\":\"给用户的话，可以包含 Markdown\",\"actions\":[]}\n")
                append("actions 每一项：{\"op\":\"create|update|delete\",\"event_id\":数字,\"title\":\"\",\"date\":\"yyyy-MM-dd\",\"start\":\"HH:mm\",\"end\":\"HH:mm\",\"all_day\":false,\"location\":null,\"summary\":null}\n")
                append("create 不需要 event_id；update/delete 必须带；纯提问时 actions 为空数组。\n")
                append("还能指挥 App（不要带 event_id）：open_page(arg=homework/calendar/chat/settings)、sync_homework、open_job(arg=作业标题)、open_add\n\n")
            }
            if (searchContext.isNotBlank()) {
                append("刚搜到的资料（可能不完整）：\n").append(searchContext).append("\n请据此回答，并点明信息来自网络搜索。\n\n")
            }
            append("对话记录：\n").append(convo)
        }
        return try {
            parseChat(callRaw(baseUrl, apiKey, model, p, null, webSearch, thinking))
        } catch (e: Exception) {
            // 联网/思考只有 DeepSeek 官方后端认，报错就退回普通请求，别让对话整个失败
            if (webSearch || thinking) {
                val fallback = parseChat(callRaw(baseUrl, apiKey, model, p, null, false, false))
                ChatResult(
                    fallback.reply + "\n\n> 联网/思考工具失败：" + (e.message ?: e.javaClass.simpleName),
                    fallback.actions
                )
            } else throw e
        }
    }

    private fun parseChat(content: String): ChatResult {
        // 联网/思考模式下服务端可能返回带引用角标的普通 Markdown，不是我们约定的 JSON
        val root = runCatching { JSONObject(content) }.getOrNull()
            ?: return ChatResult(content.trim(), emptyList())
        val replyRaw = root.optString("reply", "")
        val arr = root.optJSONArray("actions") ?: JSONArray()
        val actions = ArrayList<EventAction>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val op = o.optString("op", "").lowercase()
            if (op in listOf("open_page", "open_add", "open_job", "sync_homework")) {
                actions.add(EventAction(op, -1L, null, o.optString("arg", "")))
                continue
            }
            if (op !in listOf("create", "update", "delete")) continue
            val id = o.optLong("event_id", -1L)
            val draft = if (op == "delete") null else {
                val title = strOrNull(o, "title") ?: continue
                Draft(
                    title = title,
                    date = strOrNull(o, "date") ?: "",
                    start = strOrNull(o, "start"),
                    end = strOrNull(o, "end"),
                    allDay = o.optBoolean("all_day", false),
                    location = strOrNull(o, "location"),
                    summary = strOrNull(o, "summary"),
                    evidence = null,
                    confidence = 1.0
                )
            }
            actions.add(EventAction(op, id, draft))
        }
        if (replyRaw.isBlank() && actions.isEmpty()) {
            // 模型给的结构不是我们约定的（比如联网模式下它自己编了个 schema），把原文给用户看
            return ChatResult(content.trim(), emptyList())
        }
        return ChatResult(replyRaw.ifBlank { "好的" }, actions)
    }

    // ---------------- 底层 ----------------

    private fun callForEvents(
        baseUrl: String, apiKey: String, model: String, promptText: String, imageBase64: String?
    ): List<Draft> {
        val content = callRaw(baseUrl, apiKey, model, promptText, imageBase64)
        return parseEvents(content)
    }

    private fun callRaw(
        baseUrl: String, apiKey: String, model: String, promptText: String, imageBase64: String?,
        webSearch: Boolean = false, thinking: Boolean = false
    ): String {
        val url = baseUrl.trimEnd('/') + "/chat/completions"

        val contentBody: Any = if (imageBase64 == null) {
            promptText
        } else {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", promptText))
                put(
                    JSONObject()
                        .put("type", "image_url")
                        .put(
                            "image_url",
                            JSONObject()
                                .put("url", "data:image/jpeg;base64,$imageBase64")
                                .put("detail", "original")
                        )
                )
            }
        }

        val body = JSONObject().apply {
            put("model", model)
            put("thinking", JSONObject().put("type", if (thinking) "enabled" else "disabled"))
            if (webSearch) {
                put("tools", JSONArray().apply {
                    put(JSONObject().put("type", "deepseek_web_search"))
                    put(JSONObject().put("type", "deepseek_read_url"))
                })
            }
            // 联网/思考开启时不能带 response_format（会和 server tools 冲突），温度也会被服务端忽略
            if (!webSearch && !thinking) {
                put("temperature", 0.2)
                put("response_format", JSONObject().put("type", "json_object"))
            }
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", contentBody)
            }))
        }

        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
        }

        try {
            lastDiag = "POST " + url + "\nmodel=" + model + "  webSearch=" + webSearch +
                "  thinking=" + thinking + "  tools=" + (if (webSearch) "deepseek_web_search,deepseek_read_url" else "无")
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            lastDiag += "\nstatus=$code\nbody=" + raw.take(500)
            if (code !in 200..299) throw ParseException(code, raw.take(300))

            val msg = JSONObject(raw).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message")
            val content = msg.optString("content", "")
            // 联网搜索时服务端把来源放在 annotations 里，附在回答末尾
            val srcList = ArrayList<List<String>>()
            val anns = msg.optJSONArray("annotations")
            if (anns != null) {
                for (i in 0 until anns.length()) {
                    val cite = anns.optJSONObject(i)?.optJSONObject("url_citation") ?: continue
                    val url = cite.optString("url", "")
                    val title = cite.optString("title", "")
                    if (url.isEmpty()) continue
                    if (srcList.any { it.getOrNull(1) == url }) continue
                    srcList.add(listOf(if (title.isNotEmpty()) title else url, url))
                }
            }
            // 收集过程信息（搜索词 / 思考 / 来源数）
            var queries = emptyList<String>()
            var srcCount = 0
            val stc = msg.optJSONArray("server_tool_calls")
            if (stc != null) {
                val qs = ArrayList<String>()
                for (i in 0 until stc.length()) {
                    val calls = stc.optJSONObject(i)?.optJSONArray("calls") ?: continue
                    for (k in 0 until calls.length()) {
                        val c0 = calls.optJSONObject(k) ?: continue
                        val act = c0.optJSONObject("action")
                        val arr = act?.optJSONArray("queries")
                        if (arr != null) for (q in 0 until arr.length()) qs.add(arr.optString(q, ""))
                        srcCount += c0.optJSONArray("sources")?.length() ?: 0
                    }
                }
                queries = qs.filter { it.isNotBlank() }.distinct()
            }
            lastMeta = ChatMeta(queries, msg.optString("reasoning_content", ""), srcCount, srcList)

            return stripFence(content)
        } catch (e: ParseException) {
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            throw ParseException(-1, "timeout")
        } catch (e: Exception) {
            throw ParseException(-2, e.javaClass.simpleName + ": " + (e.message ?: ""))
        } finally {
            conn.disconnect()
        }
    }

    private fun stripFence(s: String): String {
        var t = s.trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```json").removePrefix("```")
            val i = t.lastIndexOf("```")
            if (i >= 0) t = t.substring(0, i)
        }
        return t.trim()
    }

    private fun parseEvents(content: String): List<Draft> {
        val root = JSONObject(content)
        val arr = root.optJSONArray("events") ?: return emptyList()
        val out = ArrayList<Draft>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = strOrNull(o, "title") ?: continue
            val date = strOrNull(o, "date") ?: continue
            val evidence = strOrNull(o, "evidence") ?: ""
            out.add(
                Draft(
                    title = title,
                    date = date,
                    start = strOrNull(o, "start"),
                    end = strOrNull(o, "end"),
                    allDay = o.optBoolean("all_day", false),
                    location = strOrNull(o, "location"),
                    summary = strOrNull(o, "summary"),
                    evidence = evidence,
                    confidence = o.optDouble("confidence", 0.8)
                )
            )
        }
        return out
    }
}

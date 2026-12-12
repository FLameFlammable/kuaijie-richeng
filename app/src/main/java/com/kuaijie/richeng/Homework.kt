package com.kuaijie.richeng

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** 一条作业。due = 截止时间毫秒，0 表示没解析到。 */
data class Job(
    val id: String,
    val title: String,
    val course: String,
    val due: Long,
    val done: Boolean,
    val src: String,
    /** 学习通原作业页地址，手动添加的为空 */
    val url: String = ""
)

/** 作业本地库（SharedPreferences）。作业不进系统日历。 */
object JobStore {
    private const val PREF = "jobs_v1"

    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun load(c: Context): MutableList<Job> {
        val out = mutableListOf<Job>()
        val raw = prefs(c).getString("list", "[]") ?: "[]"
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out += Job(
                    o.optString("id", ""),
                    o.optString("title", ""),
                    o.optString("course", ""),
                    o.optLong("due", 0L),
                    o.optBoolean("done", false),
                    o.optString("src", "local"),
                    o.optString("url", "")
                )
            }
        }
        return out
    }

    fun save(c: Context, list: List<Job>) {
        val arr = JSONArray()
        for (j in list) {
            arr.put(JSONObject().apply {
                put("id", j.id)
                put("title", j.title)
                put("course", j.course)
                put("due", j.due)
                put("done", j.done)
                put("src", j.src)
                put("url", j.url)
            })
        }
        // 必须 commit：apply 是异步的，清空后进程被系统杀掉会整份回滚
        prefs(c).edit().putString("list", arr.toString()).commit()
    }

    /** 合并导入：同「课程 + 标题」视为同一条作业，用新抓到的截止时间/状态覆盖旧的。
     *  返回新增条数。 */
    fun merge(c: Context, incoming: List<Job>): Int {
        val cur = load(c)

        fun fold(list: List<Job>): MutableList<Job> {
            val out = mutableListOf<Job>()
            for (j in list) {
                val i = out.indexOfFirst { it.title == j.title && it.course == j.course }
                if (i < 0) {
                    out += j
                } else {
                    val a = out[i]
                    out[i] = a.copy(
                        due = if (j.due > 0) j.due else a.due,
                        done = a.done || j.done
                    )
                }
            }
            return out
        }

        val merged = fold(cur)
        var added = 0
        for (j in fold(incoming)) {
            val i = merged.indexOfFirst { it.title == j.title && it.course == j.course }
            if (i < 0) {
                merged += j
                added++
            } else {
                val a = merged[i]
                merged[i] = a.copy(
                    due = if (j.due > 0) j.due else a.due,
                    done = j.done || a.done,
                    id = j.id
                )
            }
        }
        save(c, merged)
        return added
    }

    fun setDone(c: Context, id: String, done: Boolean) {
        save(c, load(c).map { if (it.id == id) it.copy(done = done) else it })
    }

    fun remove(c: Context, id: String) {
        save(c, load(c).filter { it.id != id })
    }

    fun byId(c: Context, id: String): Job? = load(c).firstOrNull { it.id == id }

    fun update(c: Context, job: Job) {
        save(c, load(c).map { if (it.id == job.id) job else it })
    }

    /** onlyDone=true 只清已完成的，false 全清 */
    fun clear(c: Context, onlyDone: Boolean) {
        save(c, if (onlyDone) load(c).filter { !it.done } else emptyList())
    }

    fun add(c: Context, title: String, course: String, due: Long) {
        val list = load(c).toMutableList()
        list += Job(newId(), title, course, due, false, "local")
        save(c, list)
    }

    fun newId(): String = "j" + System.currentTimeMillis().toString(36) + (100..999).random()
}

/**
 * 学习通（超星）作业抓取。
 * 登录交给 WebView 让用户自己登，登完从 CookieManager 取 cookie 再打接口。
 * 各校版本接口结构不一致，解析一律容错：把返回 JSON 整棵树扫一遍，
 * 认「有 title 又有 endTime」的对象当作业，认「有 courseId+classId」的当课程。
 */
object Chaoxing {

    const val LOGIN_URL =
        "https://passport2.chaoxing.com/login?refer=http%3A%2F%2Fmooc1.chaoxing.com%2Fvisit%2Finteraction"

    // 抓接口要用电脑版 UA，手机 UA 会返回移动版页面
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Safari/537.36"

    data class Course(val courseId: String, val classId: String, val cpi: String, val name: String)

    class FetchError(msg: String) : Exception(msg)

    private fun get(url: String, cookie: String, refer: String = "https://mooc2-ans.chaoxing.com/"): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Cookie", cookie)
            conn.setRequestProperty("User-Agent", UA)
            conn.setRequestProperty("Referer", refer)
            conn.setRequestProperty("Accept", "text/html,application/json;q=0.9,*/*;q=0.8")
            val code = conn.responseCode
            if (conn.url?.host?.contains("passport") == true) {
                throw FetchError("登录失效了，请重新登录学习通")
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bytes = stream?.readBytes() ?: return ""
            if (code !in 200..299) throw FetchError("HTTP $code")
            return String(bytes, Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    private fun unescape(t: String): String = t
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
        .trim()

    /** 课程列表：channelList[].content.{id:班级, cpi, course.data[0].{id:课程, name:课程名}} */
    fun courses(cookie: String): List<Course> {
        val body = get(
            "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1",
            cookie,
            "https://mooc1.chaoxing.com/visit/interaction"
        )
        val root = runCatching { JSONObject(body) }.getOrElse {
            throw FetchError("课程接口没返回 JSON，可能登录已失效")
        }
        if (root.has("status") && !root.optBoolean("status", true)) {
            throw FetchError(root.optString("msg", "请重新登录"))
        }
        val chs = root.optJSONArray("channelList") ?: throw FetchError("没取到课程列表")
        val out = mutableListOf<Course>()
        for (i in 0 until chs.length()) {
            val content = chs.optJSONObject(i)?.optJSONObject("content") ?: continue
            val course = content.optJSONObject("course") ?: continue
            val d0 = course.optJSONArray("data")?.optJSONObject(0) ?: continue
            val cid = d0.optString("id", "")
            val clid = content.optString("id", "")
            if (cid.isEmpty() || clid.isEmpty()) continue
            out += Course(cid, clid, content.optString("cpi", ""), d0.optString("name", content.optString("name", "")))
        }
        if (out.isEmpty()) throw FetchError("这个账号下没有课程")
        return out.distinctBy { it.courseId to it.classId }
    }

    /** 每门课的作业加密串，藏在课程页的 #workEnc 里；没有说明这门课没开作业 */
    private fun workEnc(cookie: String, c: Course): String? {
        val html = get(
            "https://mooc1.chaoxing.com/visit/stucoursemiddle" +
                "?courseid=${c.courseId}&clazzid=${c.classId}&cpi=${c.cpi}&ismooc2=1",
            cookie
        )
        return Regex("id=\"workEnc\"[^>]*value=\"([0-9a-f]+)\"").find(html)?.groupValues?.get(1)
    }

    private data class Work(val title: String, val status: String, val url: String)

    private fun works(cookie: String, c: Course, enc: String): List<Work> {
        val html = get(
            "https://mooc1.chaoxing.com/mooc2/work/list" +
                "?courseId=${c.courseId}&classId=${c.classId}&cpi=${c.cpi}&ut=s&enc=$enc",
            cookie,
            "https://mooc1.chaoxing.com/mooc2/work/list"
        )
        if (html.contains("无权限") || html.contains("长时间没有操作")) return emptyList()
        val out = mutableListOf<Work>()
        val itemRe = Regex("<li[^>]*data=\"([^\"]+)\"[^>]*>(.*?)</li>", RegexOption.DOT_MATCHES_ALL)
        for (m in itemRe.findAll(html)) {
            val url = unescape(m.groupValues[1])
            if (!url.contains("work")) continue
            val block = m.groupValues[2]
            val title = Regex("<p class=\"overHidden2 fl\">([^<]*)</p>").find(block)
                ?.groupValues?.get(1)?.let { unescape(it) } ?: continue
            if (title.isEmpty()) continue
            val status = Regex("<p class=\"status fl\">([^<]*)</p>").find(block)
                ?.groupValues?.get(1)?.let { unescape(it) } ?: ""
            out += Work(title, status, url)
        }
        return out.distinctBy { it.title to it.url }
    }

    /** 详情页里捞截止时间。
     *  真实页面结构：<p class="rightBord">作答时间:<em>12-04 16:49</em>至<em>12-06 23:59</em></p>
     *  右端就是截止时间。有的页面直接给「截止时间: 2026-01-10 23:59」，先认这个。 */
    private fun dueOf(cookie: String, taskUrl: String): Long {
        val html = runCatching { get(taskUrl, cookie, "https://mooc1.chaoxing.com/mooc2/work/list") }
            .getOrElse { return 0L }
        Regex("截止时间[:：]?\\s*(?:<[^>]+>)?\\s*(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})")
            .find(html)?.let { m ->
                return build(
                    m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(),
                    m.groupValues[4].toInt(), m.groupValues[5].toInt()
                )
            }
        val ems = Regex("<em>(\\d{2})-(\\d{2}) (\\d{2}):(\\d{2})</em>").findAll(html).toList()
        if (ems.isNotEmpty()) {
            val g = ems.last().groupValues
            return buildWithYear(g[1].toInt(), g[2].toInt(), g[3].toInt(), g[4].toInt())
        }
        return 0L
    }

    private fun build(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long = Calendar.getInstance().apply {
        set(y, mo - 1, d, h, mi, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** 超星只给「月-日 时:分」，年份按离现在最近的来推 */
    private fun buildWithYear(mo: Int, d: Int, h: Int, mi: Int): Long {
        val now = System.currentTimeMillis()
        val thisYear = Calendar.getInstance().apply {
            set(Calendar.MONTH, mo - 1); set(Calendar.DAY_OF_MONTH, d)
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, mi)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return if (thisYear < now - 180L * 86400000L) thisYear + 365L * 86400000L else thisYear
    }

    private fun isDone(status: String): Boolean =
        status.contains("已完成") || status.contains("已交") || status.contains("已提交") ||
            status.contains("待批阅") || status.contains("已批阅") || status.contains("已通过")

    /** 拉全部作业。已完成的不再请求详情页（省一半请求）。 */
    fun fetchJobs(cookie: String, onProgress: ((String) -> Unit)? = null): List<Job> {
        val cs = courses(cookie)
        val out = mutableListOf<Job>()
        val errs = mutableListOf<String>()
        for ((i, c) in cs.withIndex()) {
            onProgress?.invoke("${i + 1}/${cs.size} ${c.name}")
            val enc = runCatching { workEnc(cookie, c) }.getOrNull() ?: continue
            val ws = runCatching { works(cookie, c, enc) }.getOrElse {
                errs += (it.message ?: "作业列表失败"); continue
            }
            for (w in ws) {
                val done = isDone(w.status)
                val due = if (done) 0L else runCatching { dueOf(cookie, w.url) }.getOrDefault(0L)
                out += Job(
                    id = "cx" + (c.courseId + w.title).hashCode().toString(16),
                    title = w.title,
                    course = c.name,
                    due = due,
                    done = done,
                    src = "chaoxing",
                    url = w.url
                )
            }
        }
        if (out.isEmpty()) {
            val why = errs.distinct().take(2).joinToString("；")
            throw FetchError(if (why.isEmpty()) "课程里没有读到作业" else why)
        }
        return out.distinctBy { it.title to it.course }
    }

    /** 截止时间人话：今天 23:59 / 明天 / 3 天后 / 已超时 2 天 */
    fun dueText(due: Long): String {
        if (due <= 0L) return "无截止时间"
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val hm = SimpleDateFormat("HH:mm", Locale.CHINA).format(java.util.Date(due))
        fun dayStart(t: Long): Long {
            cal.timeInMillis = t
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
        val days = Math.round((dayStart(due) - dayStart(now)).toDouble() / 86400000.0).toInt()
        return when {
            due < now -> "已超时 ${Math.max(1, -days)} 天"
            days == 0 -> "今天 $hm"
            days == 1 -> "明天 $hm"
            days == 2 -> "后天 $hm"
            days in 3..13 -> "${days} 天后 · $hm"
            else -> SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(java.util.Date(due))
        }
    }

    /** 3 = 紧急/超时，2 = 72 小时内，1 = 正常，0 = 已完成 */
    fun urgency(due: Long, done: Boolean): Int {
        if (done) return 0
        if (due <= 0L) return 1
        val left = due - System.currentTimeMillis()
        return when {
            left < 24 * 3600_000L -> 3
            left < 72 * 3600_000L -> 2
            else -> 1
        }
    }
}

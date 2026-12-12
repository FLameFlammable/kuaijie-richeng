package com.kuaijie.richeng

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 聊天式：可以新建，也可以改/删已有日程 */
class ChatPanel(val act: Activity) : FrameLayout(act) {

    private lateinit var repo: CalendarRepo
    private lateinit var msgBox: LinearLayout   // 仅用于「思考中」占位，不再承载气泡
    private lateinit var web: WebView
    private var pageReady = false
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var sendBtn: TextView
    private lateinit var conv: Conversation
    private lateinit var drawerBox: LinearLayout
    private lateinit var historyBox: LinearLayout
    private lateinit var scrim: android.view.View
    private lateinit var emptyView: LinearLayout
    private lateinit var inputBar: LinearLayout
    private var drawerW = 0
    private var recording = true

    private val history = ArrayList<Pair<String, String>>()
    private var busy = false

    private fun dp(v: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    ).toInt()

    private fun isNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    init {
        repo = CalendarRepo(act)

        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(act.getColor(R.color.bg))
        }

        val top = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(8f))
        }
        top.setPadding(dp(6f), dp(8f), dp(6f), dp(4f))
        top.setBackgroundColor(act.getColor(R.color.bg))
        top.addView(ImageView(act).apply {
            setImageResource(R.drawable.ic_menu)
            setColorFilter(act.getColor(R.color.text_primary))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            isClickable = true
            setOnClickListener { openDrawer() }
        }, LinearLayout.LayoutParams(dp(44f), dp(44f)))
        top.addView(TextView(act).apply {
            setOnLongClickListener {
                conv.msgs += ChatMsg("user", "帮我算下顶点")
                conv.msgs += ChatMsg("assistant",
                    "## 二次函数顶点\n\n求 $y = x^2 - 4x + 3$ 的顶点。\n\n" +
                    "$$x = \\frac{-b}{2a} = 2,\\quad y = -1$$\n\n" +
                    "- **顶点**：$(2, -1)$\n- *对称轴*：$x = 2$\n\n" +
                    "| 项 | 值 |\n|---|---|\n| a | 1 |\n| b | -4 |\n\n" +
                    "行内代码 `f(2)=-1`，还有 ~~划掉~~ 和 [链接](https://example.com)")
                renderAll()
                true
            }
            text = "AI 助手"
            textSize = 17f
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(act.getColor(R.color.text_primary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(ImageView(act).apply {
            setImageResource(R.drawable.ic_add)
            setColorFilter(act.getColor(R.color.text_primary))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            isClickable = true
            setOnClickListener { newConversation() }
        }, LinearLayout.LayoutParams(dp(44f), dp(44f)))

        msgBox = LinearLayout(act)
        web = WebView(act).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
            clearCache(true)
            setBackgroundColor(0x00000000)
            addJavascriptInterface(CopyBridge(), "KJ")
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: android.webkit.ConsoleMessage?): Boolean {
                    android.util.Log.d("KJJS", (m?.message() ?: "") + " @" + (m?.lineNumber() ?: 0))
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    renderAll()
                }
            }
            loadUrl("file:///android_asset/chat_render.html")
        }
        root.addView(top)
        val contentWrap = FrameLayout(act)
        contentWrap.addView(web, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        emptyView = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28f), dp(56f), dp(28f), 0)
            addView(TextView(act).apply {
                text = "有什么可以帮你？"
                textSize = 26f
                gravity = Gravity.CENTER
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(act.getColor(R.color.text_primary))
            })
            addView(TextView(act).apply {
                text = "建日程、改日程、同步作业、读作业题都可以说"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(act.getColor(R.color.text_secondary))
                setPadding(0, dp(10f), 0, 0)
            })
            // 三条示例，点了直接发，顺手把空白填掉
            val samples = listOf(
                "今天有什么新闻",
                "明天下午三点开会",
                "这周我有什么安排"
            )
            for (t in samples) {
                addView(TextView(act).apply {
                    text = t
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setTextColor(act.getColor(R.color.text_primary))
                    setPadding(dp(18f), dp(11f), dp(18f), dp(11f))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(18f).toFloat()
                        setColor(act.getColor(R.color.card))
                    }
                    isClickable = true
                    setOnClickListener {
                        input.setText(t)
                        input.setSelection(t.length)
                        send()
                    }
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10f) })
            }
        }
        contentWrap.addView(emptyView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ))
        root.addView(contentWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val bar = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(6f), dp(12f), dp(12f))
        }
        inputBar = bar
        // 输入区：大圆角容器，上半是输入框，下半是「深度思考 / 智能搜索」两个胶囊
        val inputFrame = FrameLayout(act).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(24f).toFloat()
                setColor(act.getColor(R.color.card))
            }
        }
        val inputCol = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        input = EditText(act).apply {
            setTextColor(act.getColor(R.color.text_primary))
            setHintTextColor(act.getColor(R.color.text_secondary))
            hint = "给 AI 发送消息，比如「明天下午三点开会」"
            textSize = 15f
            isSingleLine = false
            maxLines = 5
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(dp(16f), dp(14f), dp(52f), dp(4f))
            background = null
        }
        inputCol.addView(input, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val modeRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12f), dp(0f), dp(12f), dp(10f))
        }
        fun modeChip(icon: String, label: String, on: Boolean, click: () -> Unit) = TextView(act).apply {
            text = "$icon $label"
            textSize = 12.5f
            setTextColor(if (on) act.getColor(R.color.accent) else act.getColor(R.color.text_secondary))
            setPadding(dp(13f), dp(7f), dp(13f), dp(7f))
            background = GradientDrawable().apply {
                cornerRadius = dp(15f).toFloat()
                setColor(0x00000000)
                setStroke(dp(1f), if (on) act.getColor(R.color.accent) else 0xFF3A3A3E.toInt())
            }
            isClickable = true
            setOnClickListener { click() }
        }
        fun refreshModes() {
            modeRow.removeAllViews()
            modeRow.addView(modeChip("✳", "深度思考", Settings.thinking(act)) {
                Settings.saveThinking(act, !Settings.thinking(act)); refreshModes()
            })
            modeRow.addView(TextView(act).apply { width = dp(8f) })
            modeRow.addView(modeChip("🌐", "智能搜索", Settings.webSearch(act)) {
                Settings.saveWebSearch(act, !Settings.webSearch(act)); refreshModes()
            })
        }
        refreshModes()
        inputCol.addView(modeRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        inputFrame.addView(inputCol, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        sendBtn = TextView(act).apply {
            text = "↑"
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(act.getColor(R.color.accent))
            }
            isClickable = true
            setOnClickListener { send() }
        }
        inputFrame.addView(sendBtn, FrameLayout.LayoutParams(dp(36f), dp(36f)).apply {
            gravity = Gravity.TOP or Gravity.END
            rightMargin = dp(10f)
            topMargin = dp(10f)
        })
        bar.addView(inputFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(bar)

        val frame = FrameLayout(act)
        frame.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        scrim = android.view.View(act).apply {
            setBackgroundColor(0xFF000000.toInt())
            alpha = 0f
            visibility = View.GONE
            isClickable = true
            setOnClickListener { closeDrawer() }
        }
        frame.addView(scrim, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        drawerW = dp(280f)
        drawerBox = buildDrawer().apply { elevation = dp(8f).toFloat() }
        frame.addView(drawerBox, FrameLayout.LayoutParams(drawerW, ViewGroup.LayoutParams.MATCH_PARENT))
        drawerBox.translationX = -drawerW.toFloat()
        addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        conv = Conversation(ChatStore.newId(), "新会话", mutableListOf(), System.currentTimeMillis())
        updateEmpty()
    }

    /** 键盘高度由 MainActivity 转发进来，只抬输入栏 */
    fun applyIme(imeBottom: Int) {
        if (!this::inputBar.isInitialized) return
        // 面板底下还压着 64dp 的 tab 栏，扣掉它输入框才正好贴在键盘上沿
        val lift = (imeBottom - dp(64f)).coerceAtLeast(0)
        inputBar.setPadding(dp(12f), dp(6f), dp(12f), dp(12f) + lift)
    }

    private fun bubbleBg(mine: Boolean): GradientDrawable? {
        if (!mine) return null
        return GradientDrawable().apply {
            cornerRadius = dp(18f).toFloat()
            setColor(if (isNight()) 0xFF2C2C2E.toInt() else 0xFFEFEFF2.toInt())
        }
    }

    private fun addBubble(text: String, mine: Boolean) {
        val wrap = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (mine) Gravity.END else Gravity.START
            setPadding(0, dp(5f), 0, dp(5f))
        }
        val tv = TextView(act).apply {
            this.text = if (mine) text else Markdown.render(
                text,
                act.getColor(R.color.text_primary),
                act.getColor(R.color.text_primary),
                if (isNight()) 0xFF26262A.toInt() else 0xFFEDEDF0.toInt()
            )
            textSize = if (mine) 15f else 16f
            setTextColor(act.getColor(R.color.text_primary))
            if (mine) {
                setPadding(dp(14f), dp(9f), dp(14f), dp(9f))
                background = bubbleBg(true)
                // 按内容收窄，最长不超过屏宽 72%
                maxWidth = (resources.displayMetrics.widthPixels * 0.72f).toInt()
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            } else {
                setPadding(dp(4f), dp(6f), dp(4f), dp(6f))
                setLineSpacing(dp(4f).toFloat(), 1.15f)
            }
        }
        wrap.addView(tv)
        if (!mine) {
            val copy = TextView(act).apply {
                this.text = "复制"
                textSize = 12f
                setTextColor(act.getColor(R.color.text_secondary))
                setPadding(dp(4f), dp(2f), dp(4f), dp(2f))
                isClickable = true
                setOnClickListener {
                    val cm = act.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("answer", text))
                    android.widget.Toast.makeText(
                        act, "已复制", android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
            wrap.addView(copy)
        }
        appendJs(text, mine)
        if (recording) {
            conv.msgs += ChatMsg(if (mine) "user" else "assistant", text)
            conv.time = System.currentTimeMillis()
            if (mine && (conv.title == "新会话" || conv.title.isBlank())) {
                conv.title = text.replace("\n", " ").take(16)
            }
            // 没有用户发言的会话不落盘
            if (conv.msgs.any { it.role == "user" }) ChatStore.save(act, conv)
        }
        updateEmpty()

    }

    private var query = ""

    /** 把一条消息喂给 WebView 渲染（Markdown + KaTeX） */
    private fun appendJs(text: String, mine: Boolean, meta: LlmClient.ChatMeta? = null) {
        if (!::web.isInitialized || !pageReady) return
        val metaJson = if (meta == null || (meta.queries.isEmpty() && meta.reasoning.isBlank())) "null"
        else org.json.JSONObject().apply {
            put("queries", org.json.JSONArray(meta.queries))
            put("reasoning", meta.reasoning)
            put("sources", meta.sourceCount)
            if (meta.sources.isNotEmpty()) {
                put("links", org.json.JSONArray().apply {
                    for (pair in meta.sources) {
                        put(org.json.JSONObject().apply {
                            put("title", pair.getOrNull(0) ?: "")
                            put("url", pair.getOrNull(1) ?: "")
                        })
                    }
                })
            }
        }.toString()
        val js = "appendMsg(" + org.json.JSONObject.quote(if (mine) "user" else "ai") +
            "," + org.json.JSONObject.quote(text) + "," + metaJson + ")"
        web.evaluateJavascript(js, null)
    }

    /** 重放整个会话 */
    private fun renderAll() {
        if (!::web.isInitialized) return
        web.evaluateJavascript("clearAll()", null)
        pageReady = true
        for (m in conv.msgs.toList()) appendJs(m.text, m.role == "user")
        updateEmpty()
    }

    /** 网页里的「复制」按钮回调 */
    inner class CopyBridge {
        @JavascriptInterface
        fun copy(text: String) {
            act.runOnUiThread {
                val cm = act.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                    as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("answer", text))
                Toast.makeText(act, "已复制", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun buildDrawer(): LinearLayout {
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (isNight()) 0xFF17171A.toInt() else 0xFFF7F7F9.toInt())
        }
        // 搜索
        val search = EditText(act).apply {
            hint = "搜索对话内容…"
            textSize = 14f
            setSingleLine()
            setTextColor(act.getColor(R.color.text_primary))
            setHintTextColor(act.getColor(R.color.text_secondary))
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            background = GradientDrawable().apply {
                cornerRadius = dp(20f).toFloat()
                setColor(act.getColor(R.color.card))
            }
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    query = s?.toString().orEmpty()
                    refreshDrawer()
                }
            })
        }
        box.addView(search, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(14f), dp(14f), dp(14f), dp(4f)) })

        box.addView(drawerRow("新对话", true) { newConversation(); closeDrawer() })
        historyBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        box.addView(ScrollView(act).apply { addView(historyBox) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        box.addView(drawerRow("设置", false) {
            act.startActivity(Intent(act, SettingsActivity::class.java))
            closeDrawer()
        })
        return box
    }

    private fun drawerRow(label: String, accent: Boolean, onClick: () -> Unit) = TextView(act).apply {
        text = label
        textSize = 15f
        setTextColor(act.getColor(if (accent) R.color.accent else R.color.text_primary))
        setPadding(dp(20f), dp(14f), dp(20f), dp(14f))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun refreshDrawer() {
        historyBox.removeAllViews()
        val all = ChatStore.list(act)
        val q = query.trim()
        val hit = if (q.isEmpty()) all else all.filter {
            it.title.contains(q, true) || it.msgs.any { m -> m.text.contains(q, true) }
        }
        if (hit.isEmpty()) {
            historyBox.addView(TextView(act).apply {
                text = if (q.isEmpty()) "还没有历史会话" else "没找到相关会话"
                textSize = 13f
                setTextColor(act.getColor(R.color.text_secondary))
                setPadding(dp(20f), dp(8f), dp(20f), dp(8f))
            })
            return
        }
        val now = System.currentTimeMillis()
        fun dayStart(t: Long): Long {
            val c = Calendar.getInstance().apply { timeInMillis = t }
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
        val today = dayStart(now)
        var lastLabel = ""
        for (c in hit) {
            val label = when {
                c.pinned -> "置顶"
                c.time >= today -> "今天"
                c.time >= today - 86400000L -> "昨天"
                c.time >= today - 7 * 86400000L -> "7 天内"
                else -> "更早"
            }
            if (label != lastLabel) {
                lastLabel = label
                historyBox.addView(TextView(act).apply {
                    text = label
                    textSize = 12f
                    setTextColor(act.getColor(R.color.text_secondary))
                    setPadding(dp(20f), dp(14f), dp(20f), dp(4f))
                })
            }
            historyBox.addView(TextView(act).apply {
                text = c.title
                textSize = 14f
                setTextColor(act.getColor(R.color.text_primary))
                setPadding(dp(20f), dp(11f), dp(20f), dp(11f))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                isClickable = true
                setOnClickListener { loadConversation(c); closeDrawer() }
                setOnLongClickListener { convMenu(c); true }
            })
        }
    }

    /** 长按会话：重命名 / 置顶 / 删除 */
    private fun convMenu(c: Conversation) {
        val pinLabel = if (c.pinned) "取消置顶" else "置顶"
        AlertDialog.Builder(act)
            .setTitle(c.title)
            .setItems(arrayOf("重命名", pinLabel, "删除")) { _, which ->
                when (which) {
                    0 -> renameConv(c)
                    1 -> {
                        c.pinned = !c.pinned
                        ChatStore.save(act, c)
                        refreshDrawer()
                    }
                    2 -> AlertDialog.Builder(act)
                        .setTitle("删除这条会话？")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("删除") { _, _ ->
                            ChatStore.remove(act, c.id)
                            if (conv.id == c.id) newConversation()
                            refreshDrawer()
                        }.show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun renameConv(c: Conversation) {
        val et = EditText(act).apply {
            setText(c.title)
            setSelection(c.title.length)
            setTextColor(act.getColor(R.color.text_primary))
        }
        AlertDialog.Builder(act)
            .setTitle("重命名")
            .setView(et)
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ ->
                val t = et.text.toString().trim()
                if (t.isNotEmpty()) {
                    c.title = t
                    ChatStore.save(act, c)
                    refreshDrawer()
                }
            }.show()
    }

    private fun openDrawer() {
        refreshDrawer()
        scrim.visibility = View.VISIBLE
        drawerBox.animate().translationX(0f).setDuration(220).start()
        scrim.animate().alpha(0.62f).setDuration(220).start()
    }

    private fun closeDrawer() {
        drawerBox.animate().translationX(-drawerW.toFloat()).setDuration(200).start()
        scrim.animate().alpha(0f).setDuration(200)
            .withEndAction { scrim.visibility = View.GONE }.start()
    }

    /** 快捷条上的「同步作业」：不走模型，直接本地拉一次 */
    /** 没有用户消息时显示居中空态，有了就收起来 */
    private fun updateEmpty() {
        if (!this::emptyView.isInitialized) return
        emptyView.visibility = if (conv.msgs.none { it.role == "user" }) View.VISIBLE else View.GONE
    }

    private fun quickSync() {
        val ck = android.webkit.CookieManager.getInstance()
            .getCookie("https://mooc1.chaoxing.com")
        if (ck.isNullOrBlank()) {
            Toast.makeText(act, "还没登录学习通（作业页长按铅笔）", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(act, "正在同步作业…", Toast.LENGTH_SHORT).show()
        Thread {
            val r = runCatching { Chaoxing.fetchJobs(ck) }
            act.runOnUiThread {
                r.onSuccess { jobs ->
                    val added = JobStore.merge(act, jobs)
                    addBubble("已同步作业：抓到 ${jobs.size} 条，新增 $added 条。", false)
                }.onFailure { e ->
                    addBubble("同步失败：" + (e.message ?: "网络问题"), false)
                }
            }
        }.start()
    }

    private fun newConversation() {
        val hadMsgs = conv.msgs.isNotEmpty()
        conv = Conversation(ChatStore.newId(), "新会话", mutableListOf(), System.currentTimeMillis())
        pageReady = false
        web.loadUrl("file:///android_asset/chat_render.html")  // 重载页面，旧气泡一并清掉
        Toast.makeText(
            act,
            if (hadMsgs) "已开始新对话" else "已经是新对话了",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showHistory() {
        val list = ChatStore.list(act)
        if (list.isEmpty()) {
            android.widget.Toast.makeText(act, "还没有历史会话", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val f = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
        val items = list.map { "${it.title}  ·  ${f.format(Date(it.time))}  ·  ${it.msgs.size} 条" }
            .toTypedArray()
        AlertDialog.Builder(act)
            .setTitle("历史会话")
            .setItems(items) { _, which -> loadConversation(list[which]) }
            .setNegativeButton("取消", null)
            .setNeutralButton("清空全部") { _, _ ->
                for (v in ChatStore.list(act)) ChatStore.remove(act, v.id)
                newConversation()
            }
            .show()
    }

    private fun loadConversation(c: Conversation) {
        conv = c
        recording = false
        renderAll()
        if (c.msgs.isEmpty()) {
            updateEmpty()
        } else {
            for (m in c.msgs.toList()) addBubble(m.text, m.role == "user")
        }
        recording = true
    }

    private fun contextJson(): String {
        val now = System.currentTimeMillis()
        val list = try {
            repo.events(now - 30L * 86400_000L, now + 90L * 86400_000L)
        } catch (e: Exception) {
            emptyList()
        }
        if (list.isEmpty()) return "（暂无事件）"
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
        f.timeZone = TimeZone.getDefault()
        return list.joinToString("\n") { e ->
            val end = f.format(Date(e.end))
            "id=${e.eventId} | ${e.title} | 开始 ${f.format(Date(e.begin))} | 结束 $end" +
                (e.location?.let { " | 地点 $it" } ?: "")
        }
    }

    private fun send() {
        if (busy) return
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        val key = Settings.apiKey(act)
        if (key.isBlank()) {
            act.startActivity(Intent(act, SettingsActivity::class.java))
            return
        }

        input.setText("")
        addBubble(text, true)
        history.add("用户" to text)

        busy = true
        sendBtn.isEnabled = false
        val thinking = addThinking()

        Thread {
            try {
                val result = LlmClient.chat(
                    Settings.baseUrl(act), key, Settings.model(act),
                    history.toList(), contextJson(), Settings.webSearch(act), Settings.thinking(act), ""
                )
                runCatching {
                    java.io.File(act.filesDir, "diag.txt").writeText(LlmClient.lastDiag)
                }
                // 联网模式下主 AI 会用 <<SCHEDULE>>...<</SCHEDULE>> 把日程任务交回来
                val marker = Regex("<<SCHEDULE>>([\\s\\S]*?)<</SCHEDULE>>")
                val hit = marker.find(result.reply)
                if (hit != null && result.actions.isEmpty()) {
                    val task = hit.groupValues[1].trim()
                    val shown = result.reply.replace(hit.value, "").trim()
                    val extra = if (shown.isEmpty()) "好的，我来处理日程。" else shown
                    act.runOnUiThread {
                        msgBox.removeView(thinking)
                        addBubble(extra, false)
                        addBubble("正在让日程助手处理…", false)
                    }
                    // 第二次请求：不联网、JSON 模式，就是「日程 AI」
                    val r2 = runCatching {
                        LlmClient.chat(
                            Settings.baseUrl(act), key, Settings.model(act),
                            listOf("用户" to task), contextJson(), false, false, ""
                        )
                    }
                    val planned = r2.getOrNull()
                    act.runOnUiThread {
                        if (planned == null || planned.actions.isEmpty()) {
                            addBubble("没识别出可以加入日历的日程，换个说法再试试。", false)
                        } else {
                            addBubble(planned.reply, false)
                            runActions(planned.actions, planned.reply)
                        }
                        busy = false
                        sendBtn.isEnabled = true
                    }
                    return@Thread
                }

                val delCount = result.actions.count { it.op == "delete" }
                if (delCount > 0) {
                    // 删除不可撤销，必须先问
                    act.runOnUiThread {
                        msgBox.removeView(thinking)
                        addBubble(result.reply, false)
                        android.app.AlertDialog.Builder(act)
                            .setTitle("要删除 $delCount 条日程？")
                            .setMessage("删除后不能恢复。新建和修改的部分会照常执行。")
                            .setPositiveButton("确认删除") { _, _ ->
                                runActions(result.actions, result.reply)
                            }
                            .setNegativeButton("跳过删除") { _, _ ->
                                runActions(
                                    result.actions.filter { it.op != "delete" },
                                    result.reply
                                )
                            }
                            .setCancelable(false)
                            .show()
                    }
                } else {
                    val applied = applyActions(result.actions)
                    act.runOnUiThread {
                        msgBox.removeView(thinking)
                        addBubble(result.reply, false)
                        if (applied.isNotEmpty()) addBubble(applied, false)
                        history.add("助手" to result.reply)
                        busy = false
                        sendBtn.isEnabled = true
                    }
                }
            } catch (e: ParseException) {
                act.runOnUiThread {
                    msgBox.removeView(thinking)
                    addBubble(
                        when (e.code) {
                            401 -> "API Key 不对"
                            403 -> "没权限或余额不足"
                            429 -> "太频繁了，稍等"
                            -1 -> "网络超时"
                            else -> "出错了（${e.code}）"
                        }, false
                    )
                    busy = false
                    sendBtn.isEnabled = true
                }
            } catch (e: Exception) {
                act.runOnUiThread {
                    msgBox.removeView(thinking)
                    addBubble("出错了：${e.message}", false)
                    busy = false
                    sendBtn.isEnabled = true
                }
            }
        }.start()
    }

    private fun addThinking(): TextView {
        val tv = TextView(act).apply {
            text = "思考中…"
            textSize = 14f
            setTextColor(act.getColor(R.color.text_secondary))
            setPadding(0, dp(6f), 0, dp(6f))
        }
        // 思考中不插入布局

        return tv
    }

    /** 用户在确认框里点了之后，再真正落库 */
    private fun runActions(actions: List<EventAction>, reply: String) {
        Thread {
            val applied = applyActions(actions)
            act.runOnUiThread {
                if (applied.isNotEmpty()) addBubble(applied, false)
                history.add("助手" to reply)
                busy = false
                sendBtn.isEnabled = true
            }
        }.start()
    }

    /** 标题模糊匹配：模型给的词只要是被标题包含、或标题被它包含，就算命中 */
    private fun windowContains(title: String, want: String): Boolean {
        if (want.isBlank()) return false
        val t = title.replace(" ", "").lowercase()
        val w = want.replace(" ", "").lowercase()
        return t.contains(w) || w.contains(t)
    }

    /** 执行模型给的 actions，返回给用户看的结果摘要 */
    private fun applyActions(actions: List<EventAction>): String {
        if (actions.isEmpty()) return ""
        val tz = TimeZone.getDefault()
        val calId = Settings.calendarId(act).let {
            if (it > 0) it else repo.calendars().firstOrNull { c -> c.writable }?.id ?: -1L
        }
        val lines = ArrayList<String>()
        for (a in actions) {
            try {
                when (a.op) {
                    "create" -> {
                        val d = a.draft ?: continue
                        val b = d.beginMillis(tz) ?: continue
                        val e = d.endMillis(tz) ?: continue
                        if (calId <= 0) { lines.add("✗ 没有可写日历"); continue }
                        if (repo.findDuplicate(calId, d.title, b) != null) {
                            lines.add("= 已存在，跳过：${d.title}")
                            continue
                        }
                        repo.insertEvent(
                            calId, d.title, b, e, d.allDay, d.location,
                            d.summary, 15
                        )
                        lines.add("✓ 新建：${d.title}")
                    }
                    "update" -> {
                        val d = a.draft ?: continue
                        val b = d.beginMillis(tz) ?: continue
                        val e = d.endMillis(tz) ?: continue
                        val n = repo.updateEvent(a.eventId, d.title, b, e, d.allDay, d.location, d.summary)
                        lines.add(if (n > 0) "✓ 已改：${d.title}" else "✗ 没找到要改的事件")
                    }
                    "delete" -> {
                        val n = repo.deleteEvent(a.eventId)
                        lines.add(if (n > 0) "✓ 已删 1 条" else "✗ 没找到要删的事件")
                    }
                    "sync_homework" -> {
                        val ck = android.webkit.CookieManager.getInstance()
                            .getCookie("https://mooc1.chaoxing.com")
                        if (ck.isNullOrBlank()) {
                            lines.add("✗ 还没登录学习通（去作业页长按铅笔登录）")
                        } else {
                            val r = runCatching { Chaoxing.fetchJobs(ck) }
                            r.onSuccess { jobs ->
                                val added = JobStore.merge(act, jobs)
                                lines.add("✓ 同步作业：抓到 ${jobs.size} 条，新增 $added 条")
                            }.onFailure { e ->
                                lines.add("✗ 同步失败：${e.message ?: "网络问题"}")
                            }
                        }
                    }
                    "open_add" -> {
                        act.runOnUiThread { act.startActivity(Intent(act, AddActivity::class.java)) }
                        lines.add("✓ 打开新建日程")
                    }
                    "open_page" -> {
                        val page = a.arg.lowercase().trim()
                        val tab = when {
                            page.contains("homework") || page.contains("作业") -> 1
                            page.contains("chat") || page.contains("对话") -> 2
                            page.contains("settings") || page.contains("设置") -> 3
                            else -> 0
                        }
                        act.runOnUiThread {
                            act.startActivity(
                                Intent(act, MainActivity::class.java)
                                    .putExtra("tab", tab)
                                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            )
                        }
                        lines.add("✓ 已切到" + when (tab) {
                            1 -> "作业页"; 2 -> "对话页"; 3 -> "设置页"; else -> "日历页"
                        })
                    }
                    "open_job" -> {
                        val want = a.arg.trim()
                        val hit = JobStore.load(act).firstOrNull {
                            windowContains(it.title, want)
                        }
                        if (hit == null) {
                            lines.add("✗ 没找到作业：$want")
                        } else {
                            act.runOnUiThread { JobDetailActivity.start(act, hit.id) }
                            lines.add("✓ 打开作业：${hit.title}")
                        }
                    }
                }
            } catch (e: Exception) {
                lines.add("✗ ${a.op} 失败：${e.javaClass.simpleName}")
                android.util.Log.e("CHAT", "apply action failed", e)
            }
        }
        return lines.joinToString("\n")
    }
}

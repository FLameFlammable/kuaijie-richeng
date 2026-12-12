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
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 聊天式：可以新建，也可以改/删已有日程 */
class ChatActivity : Activity() {

    private lateinit var repo: CalendarRepo
    private lateinit var msgBox: LinearLayout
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        repo = CalendarRepo(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(8f))
        }
        top.setPadding(dp(6f), dp(8f), dp(6f), dp(4f))
        top.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_menu)
            setColorFilter(getColor(R.color.text_primary))
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            isClickable = true
            setOnClickListener { openDrawer() }
        }, LinearLayout.LayoutParams(dp(44f), dp(44f)))
        top.addView(TextView(this).apply {
            text = "AI 助手"
            textSize = 17f
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_add)
            setColorFilter(getColor(R.color.text_primary))
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            isClickable = true
            setOnClickListener { newConversation() }
        }, LinearLayout.LayoutParams(dp(44f), dp(44f)))
        root.addView(top)

        msgBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(10f), dp(20f), dp(10f))
        }
        scroll = ScrollView(this)
        scroll.addView(msgBox)
        val contentWrap = FrameLayout(this)
        contentWrap.addView(scroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        emptyView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32f), 0, dp(32f), dp(60f))
            addView(TextView(this@ChatActivity).apply {
                text = "有什么可以帮你？"
                textSize = 26f
                gravity = Gravity.CENTER
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
            })
            addView(TextView(this@ChatActivity).apply {
                text = "建日程、改日程、同步作业、读作业题都可以说"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(getColor(R.color.text_secondary))
                setPadding(0, dp(10f), 0, 0)
            })
        }
        contentWrap.addView(emptyView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        root.addView(contentWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(6f), dp(12f), dp(12f))
        }
        inputBar = bar
        // 快捷操作条
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(8f))
        }
        fun chip(label: String, onClick: () -> Unit) = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
            background = GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(getColor(R.color.card))
            }
            isClickable = true
            setOnClickListener { onClick() }
        }
        chips.addView(chip("同步作业") { quickSync() })
        chips.addView(TextView(this).apply { width = dp(8f) })
        chips.addView(chip("新建日程") { startActivity(Intent(this, AddActivity::class.java)) })
        bar.addView(chips)

        val inputFrame = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(24f).toFloat()
                setColor(getColor(R.color.card))
            }
        }
        input = EditText(this).apply {
            setTextColor(getColor(R.color.text_primary))
            setHintTextColor(getColor(R.color.text_secondary))
            hint = "给 AI 发消息，比如「明天下午三点开会」"
            textSize = 15f
            isSingleLine = false
            maxLines = 5
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setPadding(dp(16f), dp(14f), dp(52f), dp(14f))
            background = null
        }
        inputFrame.addView(input, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        sendBtn = TextView(this).apply {
            text = "↑"
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(getColor(R.color.accent))
            }
            isClickable = true
            setOnClickListener { send() }
        }
        inputFrame.addView(sendBtn, FrameLayout.LayoutParams(dp(36f), dp(36f)).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            rightMargin = dp(8f)
            bottomMargin = dp(8f)
        })
        bar.addView(inputFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(bar)

        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        scrim = android.view.View(this).apply {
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
        setContentView(frame)
        applyInsets()

        conv = Conversation(ChatStore.newId(), "新会话", mutableListOf(), System.currentTimeMillis())
        updateEmpty()
    }

    private fun applyInsets() {
        val v = window.decorView
        v.setBackgroundColor(getColor(R.color.bg))
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            v.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
                // 整页只让系统栏；键盘高度单独加到输入栏上，否则会把整页压扁
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                if (this::inputBar.isInitialized) {
                    inputBar.setPadding(
                        dp(12f), dp(6f), dp(12f),
                        dp(12f) + (ime.bottom - bars.bottom).coerceAtLeast(0)
                    )
                }
                insets
            }
        }
        v.requestApplyInsets()
    }

    /** 参考 DeepSeek：用户消息是灰色圆角块，AI 消息不加底、直接铺文字 */
    private fun bubbleBg(mine: Boolean): GradientDrawable? {
        if (!mine) return null
        return GradientDrawable().apply {
            cornerRadius = dp(18f).toFloat()
            setColor(if (isNight()) 0xFF2C2C2E.toInt() else 0xFFEFEFF2.toInt())
        }
    }

    private fun addBubble(text: String, mine: Boolean) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (mine) Gravity.END else Gravity.START
            setPadding(0, dp(5f), 0, dp(5f))
        }
        val tv = TextView(this).apply {
            this.text = text
            textSize = if (mine) 15f else 16f
            setTextColor(getColor(R.color.text_primary))
            if (mine) {
                setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
                background = bubbleBg(true)
                maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
            } else {
                setPadding(dp(4f), dp(6f), dp(4f), dp(6f))
                setLineSpacing(dp(4f).toFloat(), 1.15f)
            }
        }
        wrap.addView(tv)
        if (!mine) {
            val copy = TextView(this).apply {
                this.text = "复制"
                textSize = 12f
                setTextColor(getColor(R.color.text_secondary))
                setPadding(dp(4f), dp(2f), dp(4f), dp(2f))
                isClickable = true
                setOnClickListener {
                    val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("answer", text))
                    android.widget.Toast.makeText(
                        this@ChatActivity, "已复制", android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
            wrap.addView(copy)
        }
        msgBox.addView(wrap)
        updateEmpty()
        if (recording) {
            conv.msgs += ChatMsg(if (mine) "user" else "assistant", text)
            conv.time = System.currentTimeMillis()
            if (mine && (conv.title == "新会话" || conv.title.isBlank())) {
                conv.title = text.replace("\n", " ").take(16)
            }
            // 没有用户发言的会话不落盘
            if (conv.msgs.any { it.role == "user" }) ChatStore.save(this, conv)
        }
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun buildDrawer(): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (isNight()) 0xFF17171A.toInt() else 0xFFF7F7F9.toInt())
        }
        box.addView(drawerRow("新对话", true) { newConversation(); closeDrawer() })
        box.addView(TextView(this).apply {
            text = "历史会话"
            textSize = 12f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(dp(20f), dp(14f), dp(20f), dp(4f))
        })
        historyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(ScrollView(this).apply { addView(historyBox) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        box.addView(drawerRow("设置", false) {
            startActivity(Intent(this, SettingsActivity::class.java))
            closeDrawer()
        })
        return box
    }

    private fun drawerRow(label: String, accent: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 15f
        setTextColor(getColor(if (accent) R.color.accent else R.color.text_primary))
        setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun refreshDrawer() {
        historyBox.removeAllViews()
        val list = ChatStore.list(this)
        if (list.isEmpty()) {
            historyBox.addView(TextView(this).apply {
                text = "还没有历史会话"
                textSize = 13f
                setTextColor(getColor(R.color.text_secondary))
                setPadding(dp(20f), dp(8f), dp(20f), dp(8f))
            })
            return
        }
        val f = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
        for (c in list) {
            historyBox.addView(TextView(this).apply {
                text = c.title + "\n" + f.format(Date(c.time))
                textSize = 14f
                setTextColor(getColor(R.color.text_primary))
                setPadding(dp(20f), dp(11f), dp(20f), dp(11f))
                maxLines = 2
                isClickable = true
                setOnClickListener { loadConversation(c); closeDrawer() }
                setOnLongClickListener {
                    ChatStore.remove(this@ChatActivity, c.id)
                    refreshDrawer()
                    true
                }
            })
        }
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
            Toast.makeText(this, "还没登录学习通（作业页长按铅笔）", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "正在同步作业…", Toast.LENGTH_SHORT).show()
        Thread {
            val r = runCatching { Chaoxing.fetchJobs(ck) }
            runOnUiThread {
                r.onSuccess { jobs ->
                    val added = JobStore.merge(this, jobs)
                    addBubble("已同步作业：抓到 ${jobs.size} 条，新增 $added 条。", false)
                }.onFailure { e ->
                    addBubble("同步失败：" + (e.message ?: "网络问题"), false)
                }
            }
        }.start()
    }

    private fun newConversation() {
        conv = Conversation(ChatStore.newId(), "新会话", mutableListOf(), System.currentTimeMillis())
        msgBox.removeAllViews()
        updateEmpty()
    }

    private fun showHistory() {
        val list = ChatStore.list(this)
        if (list.isEmpty()) {
            android.widget.Toast.makeText(this, "还没有历史会话", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val f = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
        val items = list.map { "${it.title}  ·  ${f.format(Date(it.time))}  ·  ${it.msgs.size} 条" }
            .toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("历史会话")
            .setItems(items) { _, which -> loadConversation(list[which]) }
            .setNegativeButton("取消", null)
            .setNeutralButton("清空全部") { _, _ ->
                for (v in ChatStore.list(this)) ChatStore.remove(this, v.id)
                newConversation()
            }
            .show()
    }

    private fun loadConversation(c: Conversation) {
        conv = c
        recording = false
        msgBox.removeAllViews()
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
        val key = Settings.apiKey(this)
        if (key.isBlank()) {
            startActivity(Intent(this, SettingsActivity::class.java))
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
                    Settings.baseUrl(this), key, Settings.model(this),
                    history.toList(), contextJson()
                )
                val delCount = result.actions.count { it.op == "delete" }
                if (delCount > 0) {
                    // 删除不可撤销，必须先问
                    runOnUiThread {
                        msgBox.removeView(thinking)
                        addBubble(result.reply, false)
                        android.app.AlertDialog.Builder(this)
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
                    runOnUiThread {
                        msgBox.removeView(thinking)
                        addBubble(result.reply, false)
                        if (applied.isNotEmpty()) addBubble(applied, false)
                        history.add("助手" to result.reply)
                        busy = false
                        sendBtn.isEnabled = true
                    }
                }
            } catch (e: ParseException) {
                runOnUiThread {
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
                runOnUiThread {
                    msgBox.removeView(thinking)
                    addBubble("出错了：${e.message}", false)
                    busy = false
                    sendBtn.isEnabled = true
                }
            }
        }.start()
    }

    private fun addThinking(): TextView {
        val tv = TextView(this).apply {
            text = "思考中…"
            textSize = 14f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(6f), 0, dp(6f))
        }
        msgBox.addView(tv)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        return tv
    }

    /** 用户在确认框里点了之后，再真正落库 */
    private fun runActions(actions: List<EventAction>, reply: String) {
        Thread {
            val applied = applyActions(actions)
            runOnUiThread {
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
        val calId = Settings.calendarId(this).let {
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
                                val added = JobStore.merge(this, jobs)
                                lines.add("✓ 同步作业：抓到 ${jobs.size} 条，新增 $added 条")
                            }.onFailure { e ->
                                lines.add("✗ 同步失败：${e.message ?: "网络问题"}")
                            }
                        }
                    }
                    "open_add" -> {
                        runOnUiThread { startActivity(Intent(this, AddActivity::class.java)) }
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
                        runOnUiThread {
                            startActivity(
                                Intent(this, MainActivity::class.java)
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
                        val hit = JobStore.load(this).firstOrNull {
                            windowContains(it.title, want)
                        }
                        if (hit == null) {
                            lines.add("✗ 没找到作业：$want")
                        } else {
                            runOnUiThread { JobDetailActivity.start(this, hit.id) }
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

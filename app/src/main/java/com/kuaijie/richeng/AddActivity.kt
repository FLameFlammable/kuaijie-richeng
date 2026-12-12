package com.kuaijie.richeng

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.TimeZone

/** 输入 → 解析 → 确认 → 写入 */
class AddActivity : Activity() {

    private lateinit var repo: CalendarRepo
    private lateinit var input: EditText
    private lateinit var resultBox: LinearLayout
    private lateinit var saveBtn: Button
    private lateinit var status: TextView

    private val checks = ArrayList<Pair<CheckBox, Int>>()
    private var calendarId = -1L
    private var imageB64: String? = null
    private var lastText: String = ""

    companion object {
        const val EXTRA_INCOMING_TEXT = "incoming_text"
        const val EXTRA_INCOMING_IMAGE = "incoming_image"
        const val EXTRA_ERROR = "incoming_error"
    }

    private fun dp(v: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    ).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = CalendarRepo(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(20f), dp(16f), dp(16f))
            setBackgroundColor(getColor(R.color.bg))
        }

        root.addView(TextView(this).apply {
            text = "把微信里的消息粘进来"
            textSize = 17f
            setTextColor(getColor(R.color.text_primary))
            setPadding(0, 0, 0, dp(10f))
        })

        input = EditText(this).apply {
                setTextColor(getColor(R.color.text_primary))
                setHintTextColor(getColor(R.color.text_secondary))
            hint = "例如：周五下午3点开会，A会议室"
            textSize = 15f
            minLines = 3
            maxLines = 6
            setBackgroundColor(getColor(R.color.card))
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        }
        root.addView(input, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10f), 0, dp(4f))
        }
        val pasteBtn = Button(this).apply { text = "粘贴" }
        pasteBtn.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            if (!t.isNullOrBlank()) input.setText(t)
            else Toast.makeText(this, "剪贴板是空的", Toast.LENGTH_SHORT).show()
        }
        btnRow.addView(pasteBtn)

        val parseBtn = Button(this).apply { text = "解析" }
        parseBtn.setOnClickListener { doParse() }
        btnRow.addView(parseBtn)

        val imgBtn = Button(this).apply { text = "选图" }
        imgBtn.setOnClickListener {
            val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            startActivityForResult(Intent.createChooser(i, "选择截图"), 200)
        }
        btnRow.addView(imgBtn)
        root.addView(btnRow)

        status = TextView(this).apply {
            textSize = 13f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(6f), 0, dp(6f))
        }
        root.addView(status)

        resultBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this)
        scroll.addView(resultBox)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        saveBtn = Button(this).apply {
            text = "保存到日历"
            isEnabled = false
        }
        saveBtn.setOnClickListener { doSave() }
        root.addView(saveBtn)

        // 一句话纠正
        val fixRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8f), 0, 0)
        }
        val fixInput = EditText(this).apply {
                setTextColor(getColor(R.color.text_primary))
                setHintTextColor(getColor(R.color.text_secondary))
            hint = "哪里不对？例如：是这周五不是下周五"
            textSize = 14f
            setSingleLine(true)
        }
        val fixBtn = Button(this).apply { text = "改" }
        fixBtn.setOnClickListener {
            val ins = fixInput.text.toString().trim()
            if (ins.isEmpty()) {
                Toast.makeText(this, "先说一句要怎么改", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (drafts.isEmpty()) {
                Toast.makeText(this, "还没有解析结果", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val key = Settings.apiKey(this)
            if (key.isBlank()) {
                startActivity(Intent(this, SettingsActivity::class.java))
                return@setOnClickListener
            }
            status.text = "按你说的改…"
            fixBtn.isEnabled = false
            Thread {
                try {
                    val next = LlmClient.refine(
                        Settings.baseUrl(this), key, Settings.model(this),
                        lastText, drafts.toList(), ins
                    )
                    runOnUiThread {
                        fixBtn.isEnabled = true
                        fixInput.setText("")
                        showDrafts(next)
                    }
                } catch (e: ParseException) {
                    runOnUiThread {
                        fixBtn.isEnabled = true
                        status.text = "改不了（${e.code}）：${e.message}"
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        fixBtn.isEnabled = true
                        status.text = "改不了：${e.message}"
                    }
                }
            }.start()
        }
        fixRow.addView(fixInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fixRow.addView(fixBtn)
        root.addView(fixRow)

        setContentView(root)

        calendarId = Settings.calendarId(this)
        if (calendarId <= 0) {
            calendarId = repo.calendars().firstOrNull { it.writable }?.id ?: -1L
        }

        // 从分享进来：带文本、或带图片
        val incomingText = intent.getStringExtra(EXTRA_INCOMING_TEXT).orEmpty()
        imageB64 = intent.getStringExtra(EXTRA_INCOMING_IMAGE)
        intent.getStringExtra(EXTRA_ERROR)?.let {
            Toast.makeText(this, it, Toast.LENGTH_LONG).show()
        }
        if (incomingText.isNotBlank()) {
            input.setText(incomingText)
        }
        if (imageB64 != null) {
            status.text = "已读取截图，点「解析」让模型直接看图"
            input.hint = "（截图已附带，也可以补充文字）"
        }

        // 从分享进来：有 Key 就直接开跑，不用再点一次
        val fromShare = incomingText.isNotBlank() || imageB64 != null
        if (fromShare && Settings.apiKey(this).isNotBlank()) {
            input.postDelayed({ doParse() }, 250)
        }

        val v = window.decorView
        v.setBackgroundColor(getColor(R.color.bg))
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            v.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
                view.setPadding(0, bars.top, 0, maxOf(bars.bottom, ime.bottom))
                insets
            }
        }
        v.requestApplyInsets()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 200 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            status.text = "处理图片…"
            Thread {
                val b64 = ImageUtil.toBase64Jpeg(this, uri)
                runOnUiThread {
                    if (b64 != null) {
                        imageB64 = b64
                        status.text = "已附带图片，点「解析」让模型读图"
                    } else {
                        status.text = "读不到这张图"
                    }
                }
            }.start()
        }
    }

    private fun doParse() {
        val text = input.text.toString().trim()
        if (text.isEmpty() && imageB64 == null) {
            Toast.makeText(this, "先粘贴或输入一段文字", Toast.LENGTH_SHORT).show()
            return
        }
        val key = Settings.apiKey(this)
        if (key.isBlank()) {
            status.text = "还没填 API Key"
            startActivity(android.content.Intent(this, SettingsActivity::class.java))
            return
        }
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(input.windowToken, 0)

        status.text = "解析中…"
        lastText = text
        resultBox.removeAllViews()
        checks.clear()
        saveBtn.isEnabled = false

        Thread {
            try {
                val drafts = LlmClient.parse(
                    Settings.baseUrl(this), key, Settings.model(this), text, imageB64
                )
                runOnUiThread { showDrafts(drafts) }
            } catch (e: ParseException) {
                runOnUiThread {
                    status.text = when (e.code) {
                        401 -> "API Key 不正确，请检查"
                        403 -> "账户无权限或余额不足"
                        429 -> "请求太频繁，稍后再试"
                        -1 -> "网络较慢，超时了。可以手动填写"
                        else -> "解析失败（${e.code}）：${e.message}"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "解析失败：${e.message}" }
            }
        }.start()
    }

    private var drafts = mutableListOf<Draft>()

    private fun showDrafts(list: List<Draft>) {
        drafts = list.toMutableList()
        renderDrafts()
    }

    private fun renderDrafts() {
        resultBox.removeAllViews()
        checks.clear()
        if (drafts.isEmpty()) {
            status.text = "没解析出日程，可以手动填写"
            saveBtn.isEnabled = false
            return
        }
        status.text = "解析出 ${drafts.size} 条，点任意一条可手动改"

        for ((idx, d) in drafts.withIndex()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8f), 0, dp(8f))
            }
            val cb = CheckBox(this).apply { isChecked = true }
            row.addView(cb)

            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val title = TextView(this).apply {
                text = d.title
                textSize = 16f
                setTextColor(getColor(R.color.text_primary))
            }
            val tz = TimeZone.getDefault()
            val b = d.beginMillis(tz)
            val e = d.endMillis(tz)
            val timeText = if (b != null && e != null) {
                val f = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                val fd = java.text.SimpleDateFormat("MM-dd", java.util.Locale.CHINA)
                if (d.allDay) "${fd.format(java.util.Date(b))} 全天"
                else {
                    val mins = (e - b) / 60000
                    "${f.format(java.util.Date(b))} – ${f.format(java.util.Date(e))} · ${mins}分钟"
                }
            } else "时间没解析出来，点一下自己填"
            val time = TextView(this).apply {
                text = timeText + (d.location?.let { "  · $it" } ?: "")
                textSize = 13f
                setTextColor(getColor(R.color.text_secondary))
            }
            val ev = TextView(this).apply {
                text = "原文：${d.evidence}"
                textSize = 12f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(getColor(R.color.text_tertiary))
            }
            col.addView(title)
            col.addView(time)
            col.addView(ev)
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val bar = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(getColor(R.color.accent))
                    cornerRadius = dp(2f).toFloat()
                }
                alpha = if (d.confidence >= 0.7) 1f else 0.35f
            }
            row.addView(bar, LinearLayout.LayoutParams(dp(3f), dp(36f)))

            row.isClickable = true
            row.setOnClickListener { editDialog(idx) }

            resultBox.addView(row)
            checks.add(cb to idx)
        }
        saveBtn.isEnabled = true
    }

    /** 手动修改某一条 */
    private fun editDialog(index: Int) {
        val d = drafts[index]
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(4f))
        }

        fun field(label: String, value: String): EditText {
            box.addView(TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(getColor(R.color.text_secondary))
                setPadding(0, dp(8f), 0, 0)
            })
            val et = EditText(this).apply {
                setTextColor(getColor(R.color.text_primary))
                setHintTextColor(getColor(R.color.text_secondary))
                setText(value)
                textSize = 15f
                setSingleLine(true)
            }
            box.addView(et)
            return et
        }

        val tz0 = TimeZone.getDefault()
        val tf0 = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA)
        val b0 = d.beginMillis(tz0)
        val e0 = d.endMillis(tz0)
        val startDefault = d.start ?: if (d.allDay) "" else (b0?.let { tf0.format(java.util.Date(it)) } ?: "")
        val endDefault = d.end ?: (e0?.let { tf0.format(java.util.Date(it)) } ?: "")

        val etTitle = field("标题", d.title)
        val etDate = field("日期（yyyy-MM-dd）", d.date)
        val etStart = field("开始（HH:mm，留空＝全天）", startDefault)
        val etEnd = field("结束（HH:mm，留空＝开始 + 1 小时）", endDefault)
        val etLoc = field("地点", d.location ?: "")
        val etSum = field("简介", d.summary ?: "")

        val cbAll = CheckBox(this).apply {
            text = "全天事件"
            isChecked = d.allDay
        }
        box.addView(cbAll)

        val scroll = ScrollView(this)
        scroll.addView(box)

        android.app.AlertDialog.Builder(this)
            .setTitle("修改这一条")
            .setView(scroll)
            .setPositiveButton("好") { _, _ ->
                drafts[index] = d.copy(
                    title = etTitle.text.toString().trim().ifBlank { d.title },
                    date = etDate.text.toString().trim().ifBlank { d.date },
                    start = etStart.text.toString().trim().ifBlank { null },
                    end = etEnd.text.toString().trim().ifBlank { null },
                    allDay = cbAll.isChecked,
                    location = etLoc.text.toString().trim().ifBlank { null },
                    summary = etSum.text.toString().trim().ifBlank { null }
                )
                renderDrafts()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun doSave() {
        val picked = checks.filter { it.first.isChecked }.map { drafts[it.second] }
        if (picked.isEmpty()) {
            Toast.makeText(this, "没有勾选任何日程", Toast.LENGTH_SHORT).show()
            return
        }
        if (calendarId <= 0) {
            Toast.makeText(this, "没有可写的日历", Toast.LENGTH_SHORT).show()
            return
        }
        val tz = TimeZone.getDefault()
        var ok = 0
        var fail = 0
        var dup = 0
        var lastError = ""
        for (d in picked) {
            val begin = d.beginMillis(tz)
            val end = d.endMillis(tz)
            if (begin == null || end == null) {
                fail++
                lastError = "时间解析失败：${d.date} ${d.start}"
                continue
            }
            if (repo.findDuplicate(calendarId, d.title, begin) != null) {
                dup++
                continue
            }
            try {
                repo.insertEvent(
                    calendarId = calendarId,
                    title = d.title,
                    begin = begin,
                    end = end,
                    allDay = d.allDay,
                    location = d.location,
                    description = listOfNotNull(d.summary, d.evidence?.let { "原文：$it" })
                        .joinToString("\n"),
                    reminderMinutes = 15
                )
                ok++
            } catch (e: Exception) {
                fail++
                lastError = "${e.javaClass.simpleName}: ${e.message}"
                android.util.Log.e("SAVE", "写入失败 calendarId=$calendarId", e)
            }
        }
        val msg = buildString {
            append("写入 $ok 条")
            if (dup > 0) append("，跳过 $dup 条重复")
            if (fail > 0) append("，$fail 条失败")
            if (lastError.isNotEmpty()) append("\n$lastError")
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        if (ok > 0) finish()
    }
}

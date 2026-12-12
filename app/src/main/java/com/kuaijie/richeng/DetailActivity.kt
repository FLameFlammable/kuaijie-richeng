package com.kuaijie.richeng

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 日程详情：照小米日历那套做——大标题、圆角卡片、底部悬浮胶囊 */
class DetailActivity : Activity() {

    private lateinit var repo: CalendarRepo
    private var ev: CalEvent? = null
    private var eventId = -1L

    /** 打开系统日历自己的编辑页（小米日历是 com.android.calendar.event.EditEventActivity） */
    private fun openSystemEditor() {
        val e = ev ?: return
        val uri = android.content.ContentUris.withAppendedId(
            android.provider.CalendarContract.Events.CONTENT_URI, e.eventId
        )
        val explicit = Intent(Intent.ACTION_EDIT).apply {
            setClassName("com.android.calendar", "com.android.calendar.event.EditEventActivity")
            data = uri
            putExtra("eventId", e.eventId)
            putExtra("beginTime", e.begin)
            putExtra("endTime", e.end)
            putExtra("allDay", e.allDay)
            putExtra("title", e.title)
            putExtra("eventColor", 0)
        }
        val ok = runCatching { startActivity(explicit); true }.getOrElse {
            runCatching { startActivity(Intent(Intent.ACTION_EDIT, uri)); true }.getOrElse { false }
        }
        if (ok) finish() else Toast.makeText(this, "系统日历没提供编辑界面", Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    ).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = CalendarRepo(this)

        eventId = intent.getLongExtra("eventId", -1L)
        val title = intent.getStringExtra("title") ?: "(无标题)"
        val begin = intent.getLongExtra("begin", 0L)
        val end = intent.getLongExtra("end", 0L)
        val allDay = intent.getBooleanExtra("allDay", false)
        val location = intent.getStringExtra("location")
        val summary = intent.getStringExtra("summary")
        val calendarId = intent.getLongExtra("calendarId", -1L)
        val ev: CalEvent = CalEvent(
            instanceId = 0L,
            eventId = eventId,
            title = title,
            begin = begin,
            end = end,
            allDay = allDay,
            location = location,
            calendarId = calendarId,
            color = 0
        )
        this.ev = ev

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bgColor())
        }

        // 顶部返回
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(4f))
        }
        top.addView(TextView(this).apply {
            text = "‹"
            textSize = 30f
            setTextColor(textPrimary())
            setPadding(dp(6f), 0, dp(16f), dp(6f))
            setOnClickListener { finish() }
        })
        root.addView(top)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), 0, dp(16f), dp(24f))
        }

        // 大标题
        content.addView(TextView(this).apply {
            text = title
            textSize = 27f
            setTextColor(textPrimary())
            setPadding(dp(6f), dp(6f), dp(6f), dp(18f))
        })

        // 时间卡片
        val tfFull = SimpleDateFormat("yyyy年M月d日 EEEE HH:mm", Locale.CHINA)
        val tfDay = SimpleDateFormat("yyyy年M月d日 EEEE", Locale.CHINA)
        val minutes = (end - begin) / 60000

        val timeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
        }
        timeCard.addView(TextView(this).apply {
            text = if (allDay) tfDay.format(Date(begin)) + " · 全天" else tfFull.format(Date(begin))
            textSize = 17f
            setTextColor(textPrimary())
        })
        timeCard.addView(TextView(this).apply {
            text = when {
                allDay -> tfDay.format(Date(end - 1)) + " 结束"
                minutes >= 60 && minutes % 60L == 0L -> "时长 ${minutes / 60} 小时 · 至 " +
                    SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(end))
                else -> "时长 $minutes 分钟 · 至 " +
                    SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(end))
            }
            textSize = 14f
            setTextColor(textSecondary())
            setPadding(0, dp(6f), 0, 0)
        })
        content.addView(timeCard)
        content.addView(spacer())

        // 信息行卡片
        val rows = ArrayList<Pair<String, String>>()
        try {
            repo.calendars().firstOrNull { it.id == calendarId }?.displayName()?.let {
                rows.add("日历账户" to it)
            }
        } catch (e: Exception) {
        }
        location?.takeIf { it.isNotBlank() }?.let { rows.add("地点" to it) }
        if (allDay) rows.add("类型" to "全天事件")

        if (rows.isNotEmpty()) {
            content.addView(cardOf(rows))
            content.addView(spacer())
        }

        val desc = repo.descriptionOf(eventId)
        if (!desc.isNullOrBlank()) {
            content.addView(cardOf(listOf("简介" to desc)))
            content.addView(spacer())
        }

        val scroll = ScrollView(this)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // 底部胶囊
        val pillWrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6f), 0, dp(20f))
        }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = pillBg()
            setPadding(dp(26f), dp(12f), dp(26f), dp(12f))
        }
        pill.addView(pillItem("编辑") { openSystemEditor() })
        pill.addView(View(this).apply { setBackgroundColor(textTertiary()) }.also {
            it.layoutParams = LinearLayout.LayoutParams(dp(1f), dp(20f)).apply {
                leftMargin = dp(28f); rightMargin = dp(28f)
            }
        })
        pill.addView(pillItem("删除") {
            android.app.AlertDialog.Builder(this)
                .setTitle("删除这条日程？")
                .setMessage("会同时从系统日历里删掉，不能恢复。")
                .setPositiveButton("删除") { _, _ ->
                    try {
                        val n = repo.deleteEvent(eventId)
                        if (n > 0) {
                            Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show()
                            finish()
                        } else {
                            Toast.makeText(this, "这条可能已不存在", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(this, "删除失败：${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
        })
        pillWrap.addView(pill)
        root.addView(pillWrap)

        setContentView(root)
        applyInsets()
    }

    // ---------- 视觉 ----------

    private fun isNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun bgColor(): Int = if (isNight()) 0xFF000000.toInt() else 0xFFF7F7F7.toInt()
    private fun cardColor(): Int = if (isNight()) 0xFF1C1C1E.toInt() else 0xFFFFFFFF.toInt()
    private fun textPrimary(): Int = if (isNight()) 0xFFF2F2F7.toInt() else 0xFF1C1C1E.toInt()
    private fun textSecondary(): Int = if (isNight()) 0xFF9A9AA0.toInt() else 0xFF8A8A8E.toInt()
    private fun textTertiary(): Int = if (isNight()) 0xFF3A3A3C.toInt() else 0xFFE0E0E3.toInt()

    private fun cardBg(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(22f).toFloat()
        setColor(cardColor())
    }

    private fun pillBg(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = dp(30f).toFloat()
        setColor(if (isNight()) 0xFF2C2C2E.toInt() else 0xFFFFFFFF.toInt())
    }

    private fun spacer(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10f))
    }

    private fun cardOf(rows: List<Pair<String, String>>): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(18f), dp(6f), dp(18f), dp(6f))
        }
        rows.forEachIndexed { i, (k, v) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(14f), 0, dp(14f))
            }
            row.addView(TextView(this).apply {
                text = k
                textSize = 16f
                setTextColor(textPrimary())
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(this).apply {
                text = v
                textSize = 16f
                setTextColor(textSecondary())
                gravity = Gravity.END
                maxWidth = dp(230f)
            })
            card.addView(row)
            if (i != rows.lastIndex) {
                card.addView(View(this).apply {
                    setBackgroundColor(textTertiary())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1f)
                    )
                })
            }
        }
        return card
    }

    private fun pillItem(label: String, action: () -> Unit): LinearLayout {
        val item = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setOnClickListener { action() }
        }
        item.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(textPrimary())
        })
        return item
    }

    private fun applyInsets() {
        val v = window.decorView
        v.setBackgroundColor(bgColor())
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            v.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        v.requestApplyInsets()
    }
}

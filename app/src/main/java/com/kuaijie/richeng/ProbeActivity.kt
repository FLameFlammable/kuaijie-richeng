package com.kuaijie.richeng

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import android.text.method.ScrollingMovementMethod
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 诊断页：列出日历、写一条测试事件、读回、删除。
 * 主界面长按标题进入。
 */
class ProbeActivity : Activity() {

    private lateinit var tv: TextView
    private val sb = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tv = TextView(this).apply {
            textSize = 12f
            setPadding(24, 24, 24, 24)
            movementMethod = ScrollingMovementMethod()
            setTextIsSelectable(true)
            setBackgroundColor(Color.WHITE)
            setTextColor(Color.BLACK)
        }
        val btn = Button(this).apply { text = "重新检测" }
        btn.setOnClickListener { ensurePermissionAndRun() }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(btn, LinearLayout.LayoutParams(-1, -2))
            addView(ScrollView(this@ProbeActivity).apply { addView(tv) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(root)

        ensurePermissionAndRun()
    }

    private fun ensurePermissionAndRun() {
        val need = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) runProbe() else requestPermissions(need.toTypedArray(), 1001)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        runProbe()
    }

    private fun line(s: String) {
        sb.append(s).append('\n')
        Log.i("PROBE", s)
        tv.text = sb.toString()
    }

    private fun fmt(ms: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ms))

    private fun runProbe() {
        sb.setLength(0)
        val canRead = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val canWrite = checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val tz = TimeZone.getDefault()

        line("机型 ${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        line("时区 ${tz.id}   现在 ${fmt(System.currentTimeMillis())}")
        line("读权限=$canRead  写权限=$canWrite")

        val insertIntent = Intent(Intent.ACTION_INSERT).setData(Events.CONTENT_URI)
        line("ACTION_INSERT 可解析 -> ${insertIntent.resolveActivity(packageManager)?.packageName ?: "(无)"}")

        if (!canRead || !canWrite) {
            line("")
            line("!! 权限不足，探针终止")
            line("== PROBE END ==")
            return
        }

        line("")
        line("== 1. 日历列表 ==")
        var writableId = -1L
        val proj = arrayOf(
            Calendars._ID, Calendars.ACCOUNT_NAME, Calendars.ACCOUNT_TYPE,
            Calendars.CALENDAR_DISPLAY_NAME, Calendars.CALENDAR_ACCESS_LEVEL,
            Calendars.SYNC_EVENTS, Calendars.VISIBLE, Calendars.CALENDAR_COLOR
        )
        try {
            contentResolver.query(Calendars.CONTENT_URI, proj, null, null, null)?.use { c ->
                var i = 0
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val acc = c.getString(1)
                    val accType = c.getString(2)
                    val name = c.getString(3)
                    val level = c.getInt(4)
                    val sync = c.getInt(5)
                    val visible = c.getInt(6)
                    val color = c.getInt(7)
                    line("#$i id=$id [$accType/$acc] \"$name\" level=$level sync=$sync visible=$visible color=#%06X".format(color and 0xFFFFFF))
                    if (writableId < 0 && level >= 500 && sync == 1) writableId = id
                    i++
                }
                if (i == 0) line("(没有任何日历)")
            }
        } catch (e: Exception) {
            line("列举日历异常: ${e.javaClass.simpleName}: ${e.message}")
        }

        if (writableId < 0) {
            line("")
            line("!! 没有可写日历（level>=500 且 sync_events=1），探针终止")
            line("== PROBE END ==")
            return
        }
        line("选用可写日历 id=$writableId")

        line("")
        line("== 2. 写入事件 ==")
        val now = System.currentTimeMillis()
        val start = now + 3_600_000L
        val end = start + 1_800_000L
        var eventId = -1L
        try {
            val cv = ContentValues().apply {
                put(Events.CALENDAR_ID, writableId)
                put(Events.TITLE, "探针事件")
                put(Events.DESCRIPTION, "由「一句话」探针写入，可直接删除")
                put(Events.EVENT_LOCATION, "A 会议室")
                put(Events.DTSTART, start)
                put(Events.DTEND, end)
                put(Events.ALL_DAY, 0)
                put(Events.EVENT_TIMEZONE, tz.id)
                put(Events.HAS_ALARM, 1)
            }
            val uri = contentResolver.insert(Events.CONTENT_URI, cv)
            if (uri == null) {
                line("insert 返回 null（被拒或 provider 拒绝）")
            } else {
                eventId = ContentUris.parseId(uri)
                line("写入成功 uri=$uri  eventId=$eventId")
            }
        } catch (e: SecurityException) {
            line("!! SecurityException: 侧载应用被拒绝写日历 -> ${e.message}")
        } catch (e: Exception) {
            line("!! 写入异常 ${e.javaClass.simpleName}: ${e.message}")
        }

        if (eventId > 0) {
            line("")
            line("== 3. 写提醒（提前 5 分钟）==")
            try {
                val rv = ContentValues().apply {
                    put(Reminders.EVENT_ID, eventId)
                    put(Reminders.MINUTES, 5)
                    put(Reminders.METHOD, Reminders.METHOD_ALERT)
                }
                val r = contentResolver.insert(Reminders.CONTENT_URI, rv)
                line("提醒写入 ${if (r != null) "成功 $r" else "返回 null"}")
            } catch (e: Exception) {
                line("提醒写入异常 ${e.javaClass.simpleName}: ${e.message}")
            }

            line("")
            line("== 4. 用 Instances 读回（月视图就走这条）==")
            try {
                val b = Instances.CONTENT_URI.buildUpon()
                ContentUris.appendId(b, now - 86_400_000L)
                ContentUris.appendId(b, now + 7L * 86_400_000L)
                val ip = arrayOf(Instances._ID, Instances.EVENT_ID, Instances.BEGIN, Instances.END, Instances.TITLE, Instances.EVENT_LOCATION)
                contentResolver.query(b.build(), ip, "${Instances.EVENT_ID} = ?", arrayOf(eventId.toString()), null)?.use { c ->
                    var n = 0
                    while (c.moveToNext()) {
                        line("  实例 #$n begin=${fmt(c.getLong(2))} end=${fmt(c.getLong(3))} 标题=${c.getString(4)} 地点=${c.getString(5)}")
                        n++
                    }
                    if (n == 0) line("  (没查到实例)")
                }
            } catch (e: Exception) {
                line("Instances 查询异常 ${e.javaClass.simpleName}: ${e.message}")
            }

            line("")
            line("== 5. 删除 ==")
            try {
                val rows = contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null)
                line("删除行数=$rows ${if (rows > 0) "（已清理）" else "（未删掉，可能残留一条测试事件）"}")
            } catch (e: Exception) {
                line("删除异常 ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        line("")
        line("== PROBE END ==")
    }
}

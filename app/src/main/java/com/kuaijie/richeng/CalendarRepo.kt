package com.kuaijie.richeng

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances

/** 一条日历事件（已经由 Instances 展开，重复日程也在这里变成具体实例） */
data class CalEvent(
    val instanceId: Long,
    val eventId: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val location: String?,
    val calendarId: Long,
    val color: Int
)

/** 一个日历账户（日历） */
data class CalInfo(
    val id: Long,
    val name: String,
    val account: String,
    val accountType: String,
    val color: Int,
    val visible: Boolean,
    val writable: Boolean
) {
    /** 给用户看的名字：系统资源键 / 纯数字账户都换成可读文本 */
    fun displayName(): String {
        val n = name.trim()
        if (n.isNotEmpty() && !n.startsWith("calendar_displayname")) return n
        return when {
            accountType.equals("com.xiaomi", true) || accountType.contains("xiaomi", true) -> "小米日历"
            accountType.equals("com.google", true) -> "Google 日历"
            accountType.equals("LOCAL", true) || accountType.equals("local", true) -> "本地日历"
            account.isNotBlank() && !account.all { it.isDigit() } -> account
            else -> "我的日历"
        }
    }
}

class CalendarRepo(private val ctx: Context) {

    fun calendars(): List<CalInfo> {
        val out = ArrayList<CalInfo>()
        val proj = arrayOf(
            Calendars._ID,
            Calendars.CALENDAR_DISPLAY_NAME,
            Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE,
            Calendars.CALENDAR_COLOR,
            Calendars.VISIBLE,
            Calendars.CALENDAR_ACCESS_LEVEL,
            Calendars.SYNC_EVENTS
        )
        ctx.contentResolver.query(Calendars.CONTENT_URI, proj, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val level = c.getInt(6)
                out.add(
                    CalInfo(
                        id = c.getLong(0),
                        name = c.getString(1) ?: "",
                        account = c.getString(2) ?: "",
                        accountType = c.getString(3) ?: "",
                        color = c.getInt(4),
                        visible = c.getInt(5) == 1,
                        writable = level >= 500 && c.getInt(7) == 1
                    )
                )
            }
        }
        return out
    }

    /** 活动描述（简介/备注），Instances 表里不一定有，单独查 Events */
    fun descriptionOf(eventId: Long): String? = try {
        ctx.contentResolver.query(
            android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId),
            arrayOf(CalendarContract.Events.DESCRIPTION), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) {
        null
    }

    /** 查询 [from, to) 区间内的全部事件实例，按开始时间升序 */
    fun events(from: Long, to: Long): List<CalEvent> {
        val out = ArrayList<CalEvent>()
        val builder = Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, from)
        ContentUris.appendId(builder, to)
        val proj = arrayOf(
            Instances._ID,
            Instances.EVENT_ID,
            Instances.TITLE,
            Instances.BEGIN,
            Instances.END,
            Instances.ALL_DAY,
            Instances.EVENT_LOCATION,
            Instances.CALENDAR_ID,
            Instances.CALENDAR_COLOR
        )
        val c: Cursor = ctx.contentResolver.query(
            builder.build(), proj, null, null, Instances.BEGIN + " ASC"
        ) ?: return out
        c.use {
            while (it.moveToNext()) {
                out.add(
                    CalEvent(
                        instanceId = it.getLong(0),
                        eventId = it.getLong(1),
                        title = it.getString(2) ?: "(无标题)",
                        begin = it.getLong(3),
                        end = it.getLong(4),
                        allDay = it.getInt(5) == 1,
                        location = it.getString(6),
                        calendarId = it.getLong(7),
                        color = it.getInt(8)
                    )
                )
            }
        }
        return out
    }

    /** 修改已有事件 */
    fun updateEvent(
        eventId: Long,
        title: String,
        begin: Long,
        end: Long,
        allDay: Boolean,
        location: String?,
        description: String?
    ): Int {
        val tz = java.util.TimeZone.getDefault().id
        val values = android.content.ContentValues().apply {
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DTSTART, begin)
            put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
            put(CalendarContract.Events.EVENT_TIMEZONE, tz)
            if (location != null) put(CalendarContract.Events.EVENT_LOCATION, location)
            if (description != null) put(CalendarContract.Events.DESCRIPTION, description)
        }
        return ctx.contentResolver.update(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), values, null, null
        )
    }

    /** 删除事件 */
    fun deleteEvent(eventId: Long): Int = ctx.contentResolver.delete(
        ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), null, null
    )

    /** 判重：同一日历里，标题与开始时间完全相同且未删除，就认为是同一条 */
    fun findDuplicate(calendarId: Long, title: String, begin: Long): Long? {
        val proj = arrayOf(CalendarContract.Events._ID)
        val sel = "${CalendarContract.Events.CALENDAR_ID}=? AND " +
            "${CalendarContract.Events.TITLE}=? AND " +
            "${CalendarContract.Events.DTSTART}=? AND " +
            "${CalendarContract.Events.DELETED}=0"
        val args = arrayOf(calendarId.toString(), title, begin.toString())
        return try {
            ctx.contentResolver.query(CalendarContract.Events.CONTENT_URI, proj, sel, args, null)
                ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        } catch (e: Exception) {
            null
        }
    }

    /** 写入一条事件，返回 eventId；失败抛异常 */
    fun insertEvent(
        calendarId: Long,
        title: String,
        begin: Long,
        end: Long,
        allDay: Boolean,
        location: String?,
        description: String?,
        reminderMinutes: Int
    ): Long {
        findDuplicate(calendarId, title, begin)?.let { return it }
        val tz = java.util.TimeZone.getDefault().id
        val values = android.content.ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title)
            put(CalendarContract.Events.DESCRIPTION, description)
            put(CalendarContract.Events.EVENT_LOCATION, location)
            put(CalendarContract.Events.DTSTART, begin)
            put(CalendarContract.Events.DTEND, end)
            put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
            put(CalendarContract.Events.EVENT_TIMEZONE, tz)
            put(CalendarContract.Events.HAS_ALARM, if (reminderMinutes > 0) 1 else 0)
        }
        val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            ?: throw IllegalStateException("写入返回 null")
        val eventId = ContentUris.parseId(uri)
        if (reminderMinutes > 0) {
            val rv = android.content.ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, eventId)
                put(CalendarContract.Reminders.MINUTES, reminderMinutes)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            }
            ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, rv)
        }
        return eventId
    }
}

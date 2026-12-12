package com.kuaijie.richeng

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 节假日 / 调休数据源：github holiday-cn（按年一个 json，源自国务院通知）。
 * 取回来存 SharedPreferences，每 30 天或换年时刷新一次；离线就用缓存。
 */
object HolidayStore {

    private const val PREF = "holiday_cache"
    private const val URL_TMPL = "https://cdn.jsdelivr.net/gh/NateScarlet/holiday-cn@master/%d.json"

    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    /** "yyyy-MM-dd" -> "春节" */
    private fun nameKey(y: Int) = "n$y"

    /** "yyyy-MM-dd" -> "1"(休) / "0"(班) */
    private fun offKey(y: Int) = "o$y"

    private fun fetchedAt(c: Context, y: Int) = prefs(c).getLong("t$y", 0L)

    fun isStale(c: Context, y: Int): Boolean {
        val t = fetchedAt(c, y)
        return t == 0L || System.currentTimeMillis() - t > 30L * 24 * 3600 * 1000
    }

    /** 拉取某年数据；成功返回 true */
    fun refresh(c: Context, y: Int): Boolean {
        return try {
            val conn = (URL(URL_TMPL.format(y)).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
            }
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            val days = JSONObject(raw).optJSONArray("days") ?: return false
            val names = JSONObject()
            val offs = JSONObject()
            for (i in 0 until days.length()) {
                val o = days.optJSONObject(i) ?: continue
                val date = o.optString("date", "")
                if (date.isEmpty()) continue
                names.put(date, o.optString("name", ""))
                offs.put(date, if (o.optBoolean("isOffDay", true)) "1" else "0")
            }
            prefs(c).edit()
                .putString(nameKey(y), names.toString())
                .putString(offKey(y), offs.toString())
                .putLong("t$y", System.currentTimeMillis())
                .apply()
            true
        } catch (e: Exception) {
            false
        }
    }

    /** 名称（春节/国庆/…），没有则 null */
    fun nameOf(c: Context, y: Int, m0: Int, d: Int): String? {
        val k = "%04d-%02d-%02d".format(y, m0 + 1, d)
        return try {
            val s = prefs(c).getString(nameKey(y), null) ?: return null
            val o = JSONObject(s)
            if (!o.has(k)) null else o.optString(k).ifBlank { null }
        } catch (e: Exception) {
            null
        }
    }

    /** "休" / "班" / null */
    fun adjustOf(c: Context, y: Int, m0: Int, d: Int): String? {
        val k = "%04d-%02d-%02d".format(y, m0 + 1, d)
        return try {
            val s = prefs(c).getString(offKey(y), null) ?: return null
            val o = JSONObject(s)
            if (!o.has(k)) null else if (o.optString(k) == "1") "休" else "班"
        } catch (e: Exception) {
            null
        }
    }
}

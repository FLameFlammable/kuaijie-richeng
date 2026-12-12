package com.kuaijie.richeng

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ChatMsg(val role: String, val text: String)

data class Conversation(
    val id: String,
    var title: String,
    val msgs: MutableList<ChatMsg>,
    var time: Long,
    var pinned: Boolean = false
)

/** 对话历史：每次进来都是新会话，历史留在列表里可翻。 */
object ChatStore {
    private const val PREF = "chats_v1"
    private const val KEY = "list"

    private fun prefs(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun list(c: Context): MutableList<Conversation> {
        val out = mutableListOf<Conversation>()
        runCatching {
            val arr = JSONArray(prefs(c).getString(KEY, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val msgs = mutableListOf<ChatMsg>()
                val mArr = o.optJSONArray("msgs") ?: JSONArray()
                for (k in 0 until mArr.length()) {
                    val m = mArr.optJSONObject(k) ?: continue
                    msgs += ChatMsg(m.optString("role", "user"), m.optString("text", ""))
                }
                out += Conversation(
                    o.optString("id", ""),
                    o.optString("title", "新会话"),
                    msgs,
                    o.optLong("time", 0L),
                    o.optBoolean("pinned", false)
                )
            }
        }
        // 只有真正聊过的才进历史，避免一堆空会话
        return out.filter { v -> v.msgs.any { it.role == "user" } }
            .sortedWith(compareByDescending<Conversation> { it.pinned }.thenByDescending { it.time })
            .toMutableList()
    }

    fun save(c: Context, conv: Conversation) {
        val all = list(c).filter { it.id != conv.id }.toMutableList()
        all += conv
        write(c, all)
    }

    fun remove(c: Context, id: String) {
        write(c, list(c).filter { it.id != id })
    }

    private fun write(c: Context, list: List<Conversation>) {
        val arr = JSONArray()
        for (v in list) {
            val ms = JSONArray()
            for (m in v.msgs) {
                ms.put(JSONObject().apply {
                    put("role", m.role)
                    put("text", m.text)
                })
            }
            arr.put(JSONObject().apply {
                put("id", v.id)
                put("title", v.title)
                put("msgs", ms)
                put("time", v.time)
                put("pinned", v.pinned)
            })
        }
        // 命令式场景，必须同步落盘
        prefs(c).edit().putString(KEY, arr.toString()).commit()
    }

    fun newId(): String = "c" + System.currentTimeMillis().toString(36)
}

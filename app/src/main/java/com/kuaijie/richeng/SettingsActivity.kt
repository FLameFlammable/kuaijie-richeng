package com.kuaijie.richeng

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

object Settings {
    private const val PREF = "kuaijie"
    private const val K_BASE = "base_url"
    private const val K_KEY = "api_key"
    private const val K_MODEL = "model"
    private const val K_CAL = "calendar_id"

    const val DEFAULT_BASE = "https://api.deepseek.com"
    const val DEFAULT_MODEL = "deepseek-flash"

    fun baseUrl(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .getString(K_BASE, DEFAULT_BASE) ?: DEFAULT_BASE

    fun apiKey(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .getString(K_KEY, "") ?: ""

    fun model(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .getString(K_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL

    fun thinking(c: Context): Boolean =
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("thinking", false)

    fun saveThinking(c: Context, on: Boolean) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("thinking", on).commit()
    }

    fun webSearch(c: Context): Boolean =
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("web_search", false)

    fun saveWebSearch(c: Context, on: Boolean) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("web_search", on).commit()
    }

    fun calendarId(c: Context) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        .getLong(K_CAL, -1L)

    fun save(c: Context, base: String, key: String, model: String) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString(K_BASE, base)
            .putString(K_KEY, key)
            .putString(K_MODEL, model)
            .apply()
    }

    fun saveCalendar(c: Context, id: Long) {
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putLong(K_CAL, id).apply()
    }
}

class SettingsActivity : Activity() {

    private fun dp(v: Float) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    ).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(24f), dp(20f), dp(20f))
            setBackgroundColor(getColor(R.color.bg))
        }

        root.addView(label("API 地址"))
        val etBase = input(Settings.baseUrl(this))
        root.addView(etBase)

        root.addView(label("API Key"))
        val etKey = input(Settings.apiKey(this)).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "sk-..."
        }
        root.addView(etKey)

        root.addView(label("模型"))
        val etModel = input(Settings.model(this))
        root.addView(etModel)

        root.addView(TextView(this).apply {
            text = "默认 DeepSeek。换 OpenAI 兼容接口改上面三项即可。Key 只存在本机。"
            textSize = 12f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(12f), 0, dp(16f))
        })

        val webCb = android.widget.CheckBox(this).apply {
            text = "对话里允许联网搜索 / 读链接（仅 DeepSeek 官方接口有效，失败会自动退回普通回答）"
            textSize = 13f
            isChecked = Settings.webSearch(this@SettingsActivity)
            setTextColor(getColor(R.color.text_primary))
            setPadding(0, dp(6f), 0, dp(10f))
            setOnCheckedChangeListener { _, on -> Settings.saveWebSearch(this@SettingsActivity, on) }
        }
        root.addView(webCb)

        val diagBtn = Button(this).apply {
            text = "查看上次请求诊断"
            setOnClickListener {
                android.app.AlertDialog.Builder(this@SettingsActivity)
                    .setTitle("上次请求")
                    .setMessage(LlmClient.lastDiag)
                    .setPositiveButton("知道了", null)
                    .show()
            }
        }
        root.addView(diagBtn)

        val save = Button(this).apply { text = "保存" }
        root.addView(save)

        val testBtn = Button(this).apply { text = "测试连接" }
        root.addView(testBtn)

        val probeBtn = Button(this).apply { text = "诊断（日历读写自检）" }
        probeBtn.setOnClickListener {
            startActivity(android.content.Intent(this, ProbeActivity::class.java))
        }
        root.addView(probeBtn)

        val result = TextView(this).apply {
            textSize = 13f
            setTextColor(getColor(R.color.text_primary))
            setPadding(0, dp(16f), 0, 0)
        }
        root.addView(result)

        save.setOnClickListener {
            Settings.save(
                this,
                etBase.text.toString().trim().ifBlank { Settings.DEFAULT_BASE },
                etKey.text.toString().trim(),
                etModel.text.toString().trim().ifBlank { Settings.DEFAULT_MODEL }
            )
            result.text = "已保存"
        }

        testBtn.setOnClickListener {
            val base = etBase.text.toString().trim().ifBlank { Settings.DEFAULT_BASE }
            val key = etKey.text.toString().trim()
            val model = etModel.text.toString().trim().ifBlank { Settings.DEFAULT_MODEL }
            result.text = "测试中…"
            Thread {
                val t0 = System.currentTimeMillis()
                val msg = try {
                    val list = LlmClient.parse(base, key, model, "明天下午3点开会")
                    val ms = System.currentTimeMillis() - t0
                    "成功 ${ms}ms，解析出 ${list.size} 条：" +
                        list.joinToString("；") { "${it.title} @ ${it.date} ${it.start ?: "全天"}" }
                } catch (e: ParseException) {
                    "失败（${e.code}）：${e.message}"
                } catch (e: Exception) {
                    "失败：" + e.message
                }
                runOnUiThread { result.text = msg }
            }.start()
        }

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)

        val v = window.decorView
        v.setBackgroundColor(getColor(R.color.bg))
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            v.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars())
                val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
                view.setPadding(0, bars.top, 0, bars.bottom)
                insets
            }
        }
        v.requestApplyInsets()
    }

    private fun label(t: String): TextView = TextView(this).apply {
        text = t
        textSize = 13f
        setTextColor(getColor(R.color.text_secondary))
        setPadding(0, dp(12f), 0, dp(4f))
    }

    private fun input(value: String): EditText = EditText(this).apply {
                setTextColor(getColor(R.color.text_primary))
                setHintTextColor(getColor(R.color.text_secondary))
        setText(value)
        textSize = 15f
        setSingleLine(true)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        gravity = Gravity.START
    }
}

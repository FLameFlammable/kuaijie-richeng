package com.kuaijie.richeng

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 作业详情：上面是信息，下面是学习通原页面（直接内嵌显示），底部可以让 AI 读这页 */
class JobDetailActivity : Activity() {

    companion object {
        private const val EXTRA_ID = "job_id"
        fun start(c: Context, id: String) {
            c.startActivity(Intent(c, JobDetailActivity::class.java).putExtra(EXTRA_ID, id))
        }
    }

    private var job: Job? = null
    private var web: WebView? = null
    private var pageText = ""
    private var progress: ProgressBar? = null

    private fun dp(v: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    ).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        job = JobStore.byId(this, intent.getStringExtra(EXTRA_ID) ?: "")
        if (job == null) {
            finish()
            return
        }
        build()
    }

    private fun build() {
        val j = job ?: return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
        }

        // 顶栏：返回 + 标题 + 刷新
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(10f), dp(12f), dp(6f))
        }
        head.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_left)
            setColorFilter(getColor(R.color.text_primary))
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            isClickable = true
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(44f), dp(44f)))
        head.addView(TextView(this).apply {
            text = j.title
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (j.url.isNotEmpty()) {
            head.addView(TextView(this).apply {
                text = "刷新"
                textSize = 15f
                setTextColor(getColor(R.color.accent))
                setPadding(dp(12f), dp(8f), dp(6f), dp(8f))
                isClickable = true
                setOnClickListener {
                    progress?.visibility = View.VISIBLE
                    web?.reload()
                }
            })
        }
        root.addView(head)

        // 紧凑信息行：课程 · 截止 · 状态
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), dp(0f), dp(20f), dp(6f))
        }
        val parts = mutableListOf<String>()
        if (j.course.isNotEmpty()) parts += j.course
        parts += if (j.due > 0)
            "截止 " + SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(j.due))
        else "无截止"
        parts += if (j.done) "已完成" else "未完成"
        info.addView(TextView(this).apply {
            text = parts.joinToString("  ·  ")
            textSize = 13f
            setTextColor(getColor(R.color.text_secondary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(info)

        if (j.url.isEmpty()) {
            // 手动添加的作业没有原页面，显示信息卡 + 操作
            root.addView(buildInfoCard(j), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        } else {
            val progressBar = ProgressBar(this).apply { isIndeterminate = true }
            progress = progressBar
            root.addView(progressBar)
            val wv = WebView(this).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.userAgentString =
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                        "Chrome/124.0.0.0 Safari/537.36"
                CookieManager.getInstance().setAcceptCookie(true)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, u: String?) {
                        super.onPageFinished(view, u)
                        progressBar.visibility = View.GONE
                    }
                }
                loadUrl(j.url)
            }
            web = wv
            root.addView(wv, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        }

        // 底部：AI 读这页 + 常用操作
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(8f), dp(12f), dp(14f))
        }
        bottom.addView(TextView(this).apply {
            text = if (j.url.isEmpty()) "这条是手动记的" else "让 AI 读这页，思路和答案都给"
            textSize = 13f
            setTextColor(getColor(R.color.text_secondary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(TextView(this).apply {
            text = "AI 读题"
            textSize = 15f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(18f), dp(11f), dp(18f), dp(11f))
            background = GradientDrawable().apply {
                cornerRadius = dp(22f).toFloat()
                setColor(getColor(R.color.accent))
            }
            isClickable = true
            setOnClickListener { askAi() }
        })
        root.addView(bottom)

        setContentView(root)
    }

    private fun buildInfoCard(j: Job): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
            background = GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(getColor(R.color.card))
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(16f), dp(8f), dp(16f), dp(8f)) }
            layoutParams = lp
        }
        card.addView(TextView(this).apply {
            text = "手动添加的作业没有学习通原页面"
            textSize = 14f
            setTextColor(getColor(R.color.text_secondary))
        })
        card.addView(TextView(this).apply {
            text = if (j.due > 0)
                "截止：" + SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(j.due))
            else "没设截止时间"
            textSize = 15f
            setTextColor(getColor(R.color.text_primary))
            setPadding(0, dp(10f), 0, 0)
        })
        return card
    }

    /** 取出页面文本，交给模型；答案用弹窗展示 */
    private fun askAi() {
        val wv = web
        if (wv == null) {
            Toast.makeText(this, "这条作业没有原页面", Toast.LENGTH_SHORT).show()
            return
        }
        if (Settings.apiKey(this).isBlank()) {
            Toast.makeText(this, "先去设置里填 API Key", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "正在读这一页…", Toast.LENGTH_SHORT).show()
        wv.evaluateJavascript(
            "(function(){var t=document.body?document.body.innerText:'';" +
                "return t.replace(/\\s+/g,' ').slice(0,4000);})()"
        ) { raw ->
            pageText = raw?.trim()?.removeSurrounding("\"")?.replace("\\n", "\n") ?: ""
            if (pageText.length < 20) {
                Toast.makeText(this, "页面还没加载好，点右上角刷新后再试", Toast.LENGTH_LONG).show()
                return@evaluateJavascript
            }
            showAnswer()
        }
    }

    /** 把答案注入页面里的可编辑区域；找不到就明确说没找到 */
    private fun fill(answer: String) {
        val wv = web
        if (wv == null || answer.isBlank()) return
        val quoted = org.json.JSONObject.quote(answer)
        val js = """(function(a){
          var t=document.querySelector('textarea');
          if(t){t.value=a;t.dispatchEvent(new Event('input',{bubbles:true}));return 'textarea';}
          var ce=document.querySelectorAll('[contenteditable=true]');
          if(ce.length){ce[0].innerHTML='<p>'+a.replace(/\n/g,'</p><p>')+'</p>';return 'editable';}
          var f=document.querySelector('.edui-editor iframe');
          if(f){try{var d=f.contentDocument||f.contentWindow.document;
            d.body.innerHTML='<p>'+a.replace(/\n/g,'</p><p>')+'</p>';return 'ueditor';}catch(e){}}
          return 'none';
        })($quoted)"""
        wv.evaluateJavascript(js) { r ->
            val how = r?.trim()?.removeSurrounding("\"") ?: "none"
            val msg = when (how) {
                "textarea" -> "已填进输入框，检查一下再提交"
                "editable" -> "已填进编辑区，检查一下再提交"
                "ueditor" -> "已填进富文本编辑器，检查一下再提交"
                else -> "这页没找到可填的输入区，答案复制出来自己粘"
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
    }

    private fun showAnswer() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(12f), dp(20f), dp(4f))
        }
        val tv = TextView(this).apply {
            text = "思考中…"
            textSize = 15f
            setTextColor(getColor(R.color.text_primary))
            setTextIsSelectable(true)
        }
        val sc = android.widget.ScrollView(this).apply { addView(tv) }
        box.addView(sc, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(360f)
        ))
        val dlg = AlertDialog.Builder(this)
            .setTitle("AI 读题")
            .setView(box)
            .setNegativeButton("关闭", null)
            .setPositiveButton("填进页面") { _, _ -> fill(tv.text.toString()) }
            .show()

        val prompt = """
你在帮我做学习通的作业。下面是作业页面的文字内容，可能夹着题目和我的作答。

请：
1. 先复述题目（如果是数学题，把题干写清楚）
2. 给出解题思路，再给最终答案
3. 如果是简答/论述题，直接给出可以抄上去的答案文字
页面内容：
$pageText
""".trimIndent()

        Thread {
            val r = runCatching {
                LlmClient.ask(
                    Settings.baseUrl(this), Settings.apiKey(this), Settings.model(this),
                    prompt
                )
            }
            runOnUiThread {
                r.onSuccess { tv.text = it }
                    .onFailure { tv.text = "失败了：" + (it.message ?: "网络问题") }
            }
        }.start()
    }
}

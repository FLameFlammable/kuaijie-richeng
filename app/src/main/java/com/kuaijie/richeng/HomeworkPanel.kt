package com.kuaijie.richeng

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

/**
 * 「作业」页：本地作业本 + 学习通一键抓取。
 * 作业只存在本地，不写系统日历（按用户要求）。
 */
@SuppressLint("SetJavaScriptEnabled")
class HomeworkPanel(ctx: Context) : FrameLayout(ctx) {

    private val listBox = LinearLayout(ctx)
    private val emptyHint = TextView(ctx)
    private var hasLoaded = false
    private var showDone = false

    init {
        setBackgroundColor(ctx.getColor(R.color.bg))
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        // 顶栏：作业 / 学习通 / +
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), dp(14f), dp(12f), dp(6f))
        }
        head.addView(TextView(ctx).apply {
            text = "作业"
            textSize = 24f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(ctx.getColor(R.color.text_primary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(iconBtn(R.drawable.ic_refresh, onLong = { showLogin() }) { openChaoxing() })
        head.addView(iconBtn(R.drawable.ic_delete) { clearDialog() })
        head.addView(iconBtn(R.drawable.ic_add) { JobDialogs.edit(context as Activity, null) { refresh() } })
        root.addView(head)

        emptyHint.apply {
            text = "还没有作业\n\n点右上角 + 手动记一条，或点左边学习通图标登录后自动抓取"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(ctx.getColor(R.color.text_secondary))
            setPadding(dp(32f), dp(60f), dp(32f), 0)
        }
        root.addView(emptyHint, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        listBox.orientation = LinearLayout.VERTICAL
        listBox.setPadding(dp(14f), dp(4f), dp(14f), dp(24f))
        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            addView(listBox)
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun dp(v: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    ).toInt()

    private fun iconBtn(icon: Int, onLong: (() -> Unit)? = null, onClick: () -> Unit) =
        ImageView(context).apply {
            setImageResource(icon)
            setColorFilter(context.getColor(R.color.text_primary))
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            isClickable = true
            setOnClickListener { onClick() }
            if (onLong != null) {
                isLongClickable = true
                setOnLongClickListener { onLong(); true }
            }
            layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
        }

    fun refresh() {
        hasLoaded = true
        val jobs = JobStore.load(context)
        val undone = jobs.filter { !it.done }.sortedBy { if (it.due <= 0L) Long.MAX_VALUE else it.due }
        val done = jobs.filter { it.done }.sortedByDescending { it.due }

        listBox.removeAllViews()
        emptyHint.visibility = if (jobs.isEmpty()) View.VISIBLE else View.GONE
        for (j in undone) listBox.addView(jobCard(j))
        if (undone.isEmpty() && jobs.isNotEmpty()) {
            listBox.addView(TextView(context).apply {
                text = "没有未完成的作业"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(context.getColor(R.color.text_secondary))
                setPadding(0, dp(24f), 0, dp(24f))
            })
        }

        if (done.isNotEmpty()) {
            val toggle = TextView(context).apply {
                text = if (showDone) "已完成 ${done.size} 条 · 收起" else "已完成 ${done.size} 条 · 展开"
                textSize = 14f
                setTextColor(context.getColor(R.color.text_secondary))
                setPadding(dp(6f), dp(14f), 0, dp(10f))
                isClickable = true
                setOnClickListener {
                    showDone = !showDone
                    refresh()
                }
            }
            listBox.addView(toggle)
            if (showDone) for (j in done) listBox.addView(jobCard(j))
        }
    }

    private fun jobCard(j: Job): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            background = GradientDrawable().apply {
                cornerRadius = dp(16f).toFloat()
                setColor(context.getColor(if (j.done) R.color.bg else R.color.card))
            }
            isClickable = true
            setOnClickListener { JobDetailActivity.start(context, j.id) }
            setOnLongClickListener { jobMenu(j); true }
        }
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10f) }

        val top = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(TextView(context).apply {
            text = j.title
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(context.getColor(if (j.done) R.color.text_tertiary else R.color.text_primary))
            maxLines = 2
            if (j.done) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (!j.course.isNullOrEmpty()) {
            top.addView(TextView(context).apply {
                text = j.course
                textSize = 12f
                setTextColor(context.getColor(R.color.text_secondary))
                setPadding(dp(8f), 0, 0, 0)
                maxLines = 1
            })
        }
        card.addView(top)

        val urgent = Chaoxing.urgency(j.due, j.done)
        val tag = TextView(context).apply {
            text = when {
                j.done -> "已完成"
                else -> Chaoxing.dueText(j.due)
            }
            textSize = 13f
            setTextColor(
                context.getColor(
                    when (urgent) {
                        3 -> R.color.accent
                        2 -> R.color.accent
                        else -> R.color.text_secondary
                    }
                )
            )
            setPadding(0, dp(6f), 0, 0)
        }
        card.addView(tag)
        if (urgent == 3 && !j.done) {
            card.addView(TextView(context).apply {
                text = "快到截止时间了"
                textSize = 12f
                setTextColor(context.getColor(R.color.accent))
                setPadding(0, dp(2f), 0, 0)
            })
        }
        return card
    }

    private fun clearDialog() {
        val jobs = JobStore.load(context)
        if (jobs.isEmpty()) {
            Toast.makeText(context, "作业本来就是空的", Toast.LENGTH_SHORT).show()
            return
        }
        val doneN = jobs.count { it.done }
        val options = arrayOf(
            "清空已完成（$doneN 条）",
            "清空全部（${jobs.size} 条）"
        )
        AlertDialog.Builder(context)
            .setTitle("清空作业")
            .setItems(options) { _, which ->
                AlertDialog.Builder(context)
                    .setTitle("确认清空？")
                    .setMessage(if (which == 0) "已完成作业会删掉，学习通里不受影响。"
                    else "本地 ${jobs.size} 条作业全删掉，学习通里不受影响。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("清空") { _, _ ->
                        JobStore.clear(context, which == 0)
                        refresh()
                        Toast.makeText(context, "已清空", Toast.LENGTH_SHORT).show()
                    }
                    .show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 长按：快捷完成 / 编辑 / 删除 */
    private fun jobMenu(j: Job) {
        val items = arrayOf(
            if (j.done) "标记为未完成" else "标记为已完成",
            "编辑",
            "删除"
        )
        AlertDialog.Builder(context)
            .setTitle(j.title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        JobStore.setDone(context, j.id, !j.done)
                        refresh()
                    }
                    1 -> JobDialogs.edit(context as Activity, j) { refresh() }
                    2 -> JobDialogs.confirmDelete(context, j) { refresh() }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------------- 学习通抓取 ----------------

    private fun openChaoxing() {
        val cookie = cookieNow()
        if (!cookie.isNullOrBlank()) {
            // 已经登录过，直接同步；失效了再回落到登录窗
            runFetch(cookie, null, null)
            return
        }
        showLogin()
    }

    /** 从 WebView 的 cookie 里挑一份超星登录态 */
    private fun cookieNow(): String? {
        val cm = CookieManager.getInstance()
        val hosts = listOf(
            "https://mooc1.chaoxing.com",
            "https://passport2.chaoxing.com",
            "https://chaoxing.com",
            "https://mooc1-api.chaoxing.com"
        )
        return hosts.mapNotNull { cm.getCookie(it) }
            .firstOrNull { it.contains("_uid") || it.contains("uf") }
            ?: hosts.take(3).mapNotNull { cm.getCookie(it) }.firstOrNull { it.isNotBlank() }
    }

    /** 抓作业：go/dlg 为 null 表示是「已登录直接同步」的入口 */
    private fun runFetch(cookie: String, go: TextView?, dlg: Dialog?) {
        if (go != null) {
            go.text = "抓取中…"
            go.isEnabled = false
        } else {
            Toast.makeText(context, "正在同步学习通作业…", Toast.LENGTH_SHORT).show()
        }
        Thread {
            val result = runCatching {
                Chaoxing.fetchJobs(cookie) { p -> post { if (go != null && go.isEnabled) go.text = "抓取中 $p" } }
            }
            post {
                result.onSuccess { jobs ->
                    val added = JobStore.merge(context, jobs)
                    refresh()
                    dlg?.dismiss()
                    Toast.makeText(
                        context,
                        if (added > 0) "抓到 ${jobs.size} 条，新增 $added 条"
                        else "抓到 ${jobs.size} 条，都已经在里面了",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { e ->
                    go?.text = "抓作业"
                    go?.isEnabled = true
                    val msg = e.message ?: "网络或登录问题"
                    Toast.makeText(context, "没抓到：" + msg, Toast.LENGTH_LONG).show()
                    // cookie 失效：换成登录窗让用户重登
                    if (go == null && msg.contains("登录")) {
                        dlg?.dismiss()
                        showLogin()
                    }
                }
            }
        }.start()
    }

    private fun showLogin() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val dlg = Dialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(context.getColor(R.color.card))
        }

        // 抓作业按钮放标题栏：键盘弹起时也不会被盖住
        val go = TextView(context).apply {
            text = "抓作业"
            textSize = 15f
            setTextColor(context.getColor(R.color.accent))
            setPadding(dp(14f), dp(8f), dp(10f), dp(8f))
            isClickable = true
        }

        val titleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), dp(14f), dp(8f), dp(6f))
        }
        titleBar.addView(TextView(context).apply {
            text = "登录学习通"
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(context.getColor(R.color.text_primary))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        titleBar.addView(TextView(context).apply {
            text = "取消"
            textSize = 15f
            setTextColor(context.getColor(R.color.text_secondary))
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
            isClickable = true
            setOnClickListener { dlg.dismiss() }
        })
        titleBar.addView(go)
        root.addView(titleBar)

        val wv = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    // 只收掉页面加载时自己弹出来的键盘；之后点输入框照常弹
                    imm.hideSoftInputFromWindow(view?.windowToken ?: return, 0)
                }
            }
            loadUrl(Chaoxing.LOGIN_URL)
        }
        root.addView(wv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))


        dlg.setContentView(root)
        dlg.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * 0.92f).toInt()
        )
        // 开窗时不自动弹输入法；ADJUST_RESIZE 让键盘弹起时页面缩上去，输入框不被挡
        dlg.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        )

        go.setOnClickListener {
            val cookie = cookieNow()
            if (cookie.isNullOrBlank()) {
                Toast.makeText(context, "还没登录成功，先在上面登一下", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            runFetch(cookie, go, dlg)
        }

        dlg.show()
    }
}

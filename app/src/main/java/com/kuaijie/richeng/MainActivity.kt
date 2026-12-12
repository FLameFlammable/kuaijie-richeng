package com.kuaijie.richeng

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var repo: CalendarRepo
    private lateinit var monthView: MonthView
    private lateinit var homeScroll: View
    private lateinit var jobPanel: HomeworkPanel
    private lateinit var headerBar: LinearLayout
    private lateinit var tabBar: LinearLayout
    private var mdOnBar = false
    private lateinit var addFab: FrameLayout
    private lateinit var chatPanel: ChatPanel
    private lateinit var titleView: TextView
    private lateinit var listContainer: LinearLayout

    private var monthMaxH = 0
    private var mdDownY = 0f
    private var mdDownX = 0f
    private var mdStartH = 0
    private var mdVertical = false
    private var mdTracking = false
    private var mdHorizontal = false
    private var mdHTracking = false
    private var mdInCalendar = false

    private var viewYear = 0
    private var viewMonth = 0
    private var selYear = 0
    private var selMonth = 0
    private var selDay = 0

    private var eventsByDay: Map<Long, List<CalEvent>> = emptyMap()

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            reload()
        }
    }
    private var observerRegistered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 键盘直接盖住底部 tab，不把窗口顶上去
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        repo = CalendarRepo(this)

        // 节假日数据：换年或超过 30 天就后台刷新一次
        val hy = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        if (HolidayStore.isStale(this, hy)) {
            Thread {
                if (HolidayStore.refresh(this, hy)) runOnUiThread { reload() }
            }.start()
        }

        val now = Calendar.getInstance()
        viewYear = now.get(Calendar.YEAR)
        viewMonth = now.get(Calendar.MONTH)
        selYear = viewYear; selMonth = viewMonth; selDay = now.get(Calendar.DAY_OF_MONTH)

        setContentView(buildUi())
        applyWindowInsets()

        val need = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1001) else reload()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        reload()
    }

    override fun onResume() {
        super.onResume()
        if (!observerRegistered) {
            contentResolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, observer)
            observerRegistered = true
        }
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) reload()
        // 从作业详情/编辑回来要刷新作业列表
        if (this::jobPanel.isInitialized && jobPanel.visibility == View.VISIBLE) jobPanel.refresh()
    }

    override fun onPause() {
        super.onPause()
        if (observerRegistered) {
            contentResolver.unregisterContentObserver(observer)
            observerRegistered = false
        }
    }

    // ---------------- UI ----------------

    /** targetSdk 35+ 强制 edge-to-edge，自己把系统栏让出来 */
    private fun applyWindowInsets() {
        val v = window.decorView
        v.setBackgroundColor(getColor(R.color.bg))
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            v.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars() or
                        android.view.WindowInsets.Type.displayCutout()
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                // 窗口不再随键盘缩放，键盘会盖住 tab 栏；对话面板自己把输入栏抬上来
                val ime = insets.getInsets(android.view.WindowInsets.Type.ime())
                if (this::chatPanel.isInitialized) {
                    chatPanel.applyIme(ime.bottom)
                }
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            v.setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom
                )
                insets
            }
        }
        v.requestApplyInsets()
    }

    private fun dp(v: Float): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    ).toInt()

    /** 底部标签切换：0 日历 / 1 作业（2、3 是独立页面，不进这里） */
    private fun applyTab(i: Int) {
        homeScroll.visibility = if (i == 0) View.VISIBLE else View.GONE
        jobPanel.visibility = if (i == 1) View.VISIBLE else View.GONE
        if (this::chatPanel.isInitialized) chatPanel.visibility = if (i == 2) View.VISIBLE else View.GONE
        headerBar.visibility = if (i == 0) View.VISIBLE else View.GONE
        if (this::addFab.isInitialized) addFab.visibility = if (i == 0) View.VISIBLE else View.GONE
        if (i == 1) jobPanel.refresh()
        for (idx in 0 until tabBar.childCount) {
            val on = idx == i
            val item = tabBar.getChildAt(idx) as? LinearLayout ?: continue
            val icon = item.getChildAt(0) as? android.widget.ImageView
            val label = item.getChildAt(1) as? TextView
            icon?.setColorFilter(getColor(if (on) R.color.accent else R.color.text_secondary))
            label?.setTextColor(getColor(if (on) R.color.accent else R.color.text_secondary))
        }
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
        }

        // 顶栏
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(14f), dp(8f), dp(6f))
        }
        titleView = TextView(this).apply {
            textSize = 24f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(getColor(R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val addBtn = iconButton(R.drawable.ic_add, getColor(R.color.accent))
        addBtn.setOnClickListener {
            startActivity(Intent(this, AddActivity::class.java))
        }
        header.addView(addBtn)

        // 对话只从底部 tab 进，这里不再放第二个入口
        headerBar = header

        val todayBtn = iconButton(R.drawable.ic_today, getColor(R.color.accent))
        todayBtn.setOnClickListener {
            val n = Calendar.getInstance()
            viewYear = n.get(Calendar.YEAR); viewMonth = n.get(Calendar.MONTH)
            selYear = viewYear; selMonth = viewMonth; selDay = n.get(Calendar.DAY_OF_MONTH)
            reload()
        }
        header.addView(todayBtn)

        val prev = iconButton(R.drawable.ic_chevron_left, getColor(R.color.text_secondary))
        prev.setOnClickListener { shiftMonth(-1) }
        header.addView(prev)

        val next = iconButton(R.drawable.ic_chevron_right, getColor(R.color.text_secondary))
        next.setOnClickListener { shiftMonth(1) }
        header.addView(next)

        // 长按标题进设置（设置页里有诊断入口）
        titleView.setOnLongClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
            true
        }

        root.addView(header)

        monthView = MonthView(this)
        monthView.onSwipe = { delta -> shiftMonth(delta) }
        monthView.onDayClick = { cell ->
            selectDay(cell.year, cell.month, cell.day)
        }

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // 展开上限：铺满整屏（减去状态栏和标题栏），收起下限 70dp
        val screenH = resources.displayMetrics.heightPixels
        monthMaxH = (screenH - dp(96f)).coerceAtLeast(dp(320f))
        content.addView(monthView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(320f)
        ))
        monthView.expandedHeight = dp(320f).toFloat()

        monthView.onDayShift = { delta -> shiftDay(delta) }

        listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // 作业面板（本地作业本 + 学习通抓取，写本地不写日历）
        jobPanel = HomeworkPanel(this)
        jobPanel.visibility = View.GONE
        root.addView(jobPanel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // 对话面板（内嵌，不跳独立页面，底部 tab 始终在）
        chatPanel = ChatPanel(this)
        chatPanel.visibility = View.GONE
        root.addView(chatPanel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // 底部切换栏（外层 FrameLayout 用来托住日历 tab 上方那个凸起的圆形按钮）
        homeScroll = scroll
        root.clipChildren = false
        val bottomWrap = FrameLayout(this).apply { clipChildren = false }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val labels = arrayOf("日历", "作业", "对话", "设置")
        val icons = intArrayOf(
            R.drawable.ic_today, R.drawable.ic_edit, R.drawable.ic_chat, R.drawable.ic_settings
        )
        for (i in labels.indices) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                setPadding(0, dp(8f), 0, dp(4f))
            }
            item.addView(android.widget.ImageView(this).apply {
                setImageResource(icons[i])
                setColorFilter(getColor(if (i == 0) R.color.accent else R.color.text_secondary))
                layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f))
            })
            item.addView(TextView(this).apply {
                text = labels[i]
                textSize = 12f
                gravity = Gravity.CENTER          // 文字在整格宽度里居中，才能和图标对正
                includeFontPadding = false
                setTextColor(getColor(if (i == 0) R.color.accent else R.color.text_secondary))
                setPadding(0, dp(4f), 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
            item.setOnClickListener {
                when (i) {
                    0 -> applyTab(0)
                    1 -> applyTab(1)
                    2 -> applyTab(2)
                    3 -> startActivity(Intent(this, SettingsActivity::class.java))
                }
            }
            bar.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        tabBar = bar
        bottomWrap.addView(bar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(64f), Gravity.BOTTOM
        ))

        // 日历 tab 正上方的圆形「加日程」按钮，只在日历页显示
        val tabW = resources.displayMetrics.widthPixels / 4
        addFab = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(getColor(R.color.accent))
            }
            elevation = dp(6f).toFloat()
            isClickable = true
            setOnClickListener { startActivity(Intent(this@MainActivity, AddActivity::class.java)) }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_add)
                setColorFilter(0xFFFFFFFF.toInt())
            }, FrameLayout.LayoutParams(dp(26f), dp(26f), Gravity.CENTER))
        }
        bottomWrap.addView(addFab, FrameLayout.LayoutParams(dp(50f), dp(50f)).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            leftMargin = tabW / 2 - dp(25f)
            // 完全浮在底栏上方，别压住「日历」这两个字
            bottomMargin = dp(64f) + dp(14f)
        })

        root.addView(bottomWrap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(64f)
        ))

        return root
    }

    /** 切月时给一点位移过渡，别是硬切 */
    private fun animateMonth(delta: Int) {
        val w = monthView.width.toFloat().coerceAtLeast(1f)
        val shift = w * 0.35f * (if (delta > 0) -1f else 1f)
        monthView.animate().translationX(shift).alpha(0.15f).setDuration(110).withEndAction {
            shiftMonth(delta)
            monthView.translationX = -shift
            monthView.alpha = 0.15f
            monthView.animate().translationX(0f).alpha(1f).setDuration(170).start()
        }.start()
    }

    private fun iconButton(res: Int, tint: Int, size: Int = 40): android.widget.ImageView =
        android.widget.ImageView(this).apply {
            setImageResource(res)
            setColorFilter(tint)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(dp(size.toFloat()), dp(size.toFloat()))
        }

    private fun shiftMonth(delta: Int) {
        val c = Calendar.getInstance()
        c.set(viewYear, viewMonth, 1)
        c.add(Calendar.MONTH, delta)
        viewYear = c.get(Calendar.YEAR)
        viewMonth = c.get(Calendar.MONTH)
        selYear = viewYear; selMonth = viewMonth
        selDay = c.getActualMinimum(Calendar.DAY_OF_MONTH)
        reload()
    }

    // ---------------- 数据 ----------------

    private fun reload() {
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            titleView.text = "需要日历权限"
            return
        }
        val cal = Calendar.getInstance()
        cal.set(viewYear, viewMonth, 1, 0, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_MONTH, -40)
        val from = cal.timeInMillis
        cal.set(viewYear, viewMonth, 1, 0, 0, 0)
        cal.add(Calendar.DAY_OF_MONTH, 70)
        val to = cal.timeInMillis

        val events = try {
            repo.events(from, to)
        } catch (e: Exception) {
            emptyList()
        }

        val map = HashMap<Long, MutableList<CalEvent>>()
        for (e in events) {
            val c = Calendar.getInstance().apply { timeInMillis = e.begin }
            val k = MonthView.dayKey(
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)
            )
            map.getOrPut(k) { ArrayList() }.add(e)
        }
        eventsByDay = map

        titleView.text = "%d年%d月".format(viewYear, viewMonth + 1)

        val n = Calendar.getInstance()
        val ty = n.get(Calendar.YEAR)
        val tm = n.get(Calendar.MONTH)
        val td = n.get(Calendar.DAY_OF_MONTH)
        monthView.cells = decorate(MonthView.buildCells(viewYear, viewMonth, eventsByDay, ty, tm, td))

        val pc = Calendar.getInstance().apply {
            set(viewYear, viewMonth, 1); add(Calendar.MONTH, -1)
        }
        monthView.prevCells = decorate(MonthView.buildCells(
            pc.get(Calendar.YEAR), pc.get(Calendar.MONTH), eventsByDay, ty, tm, td
        ))
        val nc = Calendar.getInstance().apply {
            set(viewYear, viewMonth, 1); add(Calendar.MONTH, 1)
        }
        monthView.nextCells = decorate(MonthView.buildCells(
            nc.get(Calendar.YEAR), nc.get(Calendar.MONTH), eventsByDay, ty, tm, td
        ))
        monthView.selectedYear = selYear
        monthView.selectedMonth = selMonth
        monthView.selectedDay = selDay
        monthView.invalidate()

        renderDayList()
    }

    /** 在月网格上竖着拖：把整月收起 / 展开，露出更多日程 */
    /** 全屏竖滑：收起 / 展开月网格（顶部标题栏以外都算） */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        // 作业页、对话页都有自己的滚动和点击，别让日历手势插手
        if (this::jobPanel.isInitialized && jobPanel.visibility == View.VISIBLE) {
            return super.dispatchTouchEvent(ev)
        }
        if (this::chatPanel.isInitialized && chatPanel.visibility == View.VISIBLE) {
            return super.dispatchTouchEvent(ev)
        }
        when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                mdDownY = ev.y
                mdDownX = ev.x
                mdStartH = monthView.height
                mdVertical = false
                mdHorizontal = false
                // 落点在底部标签栏上：直接交给 View 系统，别当日历拖动处理
                if (this::tabBar.isInitialized) {
                    val barLoc = IntArray(2)
                    tabBar.getLocationOnScreen(barLoc)
                    mdOnBar = ev.rawY >= barLoc[1] - dp(2f)
                }
                if (mdOnBar) {
                    mdTracking = false
                    return super.dispatchTouchEvent(ev)
                }
                mdTracking = ev.y > dp(76f)
                mdHTracking = mdTracking && monthView.collapsed
                // 落点在不在那条周条上：决定横滑是换周还是换天
                val loc = IntArray(2)
                monthView.getLocationOnScreen(loc)
                mdInCalendar = ev.rawY >= loc[1] - dp(2f) && ev.rawY <= loc[1] + monthView.height + dp(6f)
            }

            android.view.MotionEvent.ACTION_MOVE -> {
                if (mdOnBar || !mdTracking) return super.dispatchTouchEvent(ev)
                val dy = ev.y - mdDownY
                val dx = ev.x - mdDownX
                if (!mdVertical && !mdHorizontal) {
                    if (kotlin.math.abs(dy) > dp(14f) && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.2f) {
                        mdVertical = true
                    } else if (mdHTracking && kotlin.math.abs(dx) > dp(14f) &&
                        kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.2f
                    ) {
                        mdHorizontal = true
                    }
                }
                if (mdVertical) {
                    val h = (mdStartH + dy).toInt().coerceIn(dp(70f), monthMaxH)
                    val lp = monthView.layoutParams as LinearLayout.LayoutParams
                    if (kotlin.math.abs(lp.height - h) >= 2) {
                        lp.height = h
                        monthView.layoutParams = lp
                        monthView.requestLayout()
                    }
                    return true
                }
                if (mdHorizontal) {
                    monthView.selDragX = dx * 0.6f
                    return true
                }
            }

            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                if (mdOnBar) {
                    mdOnBar = false
                    mdTracking = false
                    return super.dispatchTouchEvent(ev)
                }
                if (mdVertical) {
                    val minH = dp(70f)
                    val normal = dp(320f)
                    val candidates = intArrayOf(minH, normal, monthMaxH)
                    val target = candidates.minByOrNull { kotlin.math.abs(it - monthView.height) } ?: normal
                    monthView.collapsed = (target == minH)
                    animateHeight(monthView, target)
                    mdVertical = false
                    return true
                }
                if (mdHorizontal) {
                    val dx = ev.x - mdDownX
                    monthView.selDragX = 0f
                    mdHorizontal = false
                    if (kotlin.math.abs(dx) > dp(36f)) {
                        val step = if (mdInCalendar) 7 else 1
                        shiftDay(if (dx < 0) step else -step)
                    }
                    return true
                }
                mdVertical = false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun animateHeight(v: android.view.View, target: Int) {
        val anim = android.animation.ValueAnimator.ofInt(v.height, target)
        anim.duration = 320
        anim.interpolator = android.view.animation.DecelerateInterpolator(2.0f)
        anim.addUpdateListener {
            val h = it.animatedValue as Int
            val lp = v.layoutParams as LinearLayout.LayoutParams
            if (lp.height != h) {
                lp.height = h
                v.layoutParams = lp
                v.requestLayout()
            }
        }
        anim.start()
    }

    /** 选中某一天：整月重算，保证网格、日期条、列表三者同步 */
    private fun selectDay(y: Int, m: Int, d: Int) {
        selYear = y; selMonth = m; selDay = d
        viewYear = y; viewMonth = m
        reload()
    }

    /** 日期条左右拖：一次挪一天，到周末自动进下一周 */
    private fun shiftDay(delta: Int) {
        val c = Calendar.getInstance()
        c.set(selYear, selMonth, selDay, 0, 0, 0)
        c.add(Calendar.DAY_OF_MONTH, delta)
        selectDay(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
    }

    private fun renderDayList() {
        listContainer.removeAllViews()
        val idx = monthView.cells.indexOfFirst {
            it.year == selYear && it.month == selMonth && it.day == selDay
        }
        if (idx >= 0) monthView.focusRow = idx / 7

        // 农历卡片（腊月初一那种）
        Lunar.of(selYear, selMonth, selDay)?.let { l ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(20f).toFloat(); setColor(getColor(R.color.card))
                }
                setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(dp(14f), dp(5f), dp(14f), dp(7f)) }
            }
            card.addView(TextView(this).apply {
                text = "${l.monthName}月${l.dayName}"
                textSize = 22f
                setTextColor(getColor(R.color.accent))
            })
            card.addView(TextView(this).apply {
                text = "${l.ganZhiYear}${l.animal}年"
                textSize = 14f
                setTextColor(getColor(R.color.text_secondary))
                setPadding(0, dp(4f), 0, 0)
            })
            listContainer.addView(card)
            enterAnim(card, 0)
        }

        val key = MonthView.dayKey(selYear, selMonth, selDay)
        val list = eventsByDay[key].orEmpty()
        if (list.isEmpty()) {
            val empty = TextView(this).apply {
                text = "这天没有安排"
                textSize = 15f
                setTextColor(getColor(R.color.text_tertiary))
                setPadding(dp(16f), dp(20f), dp(16f), dp(20f))
            }
            listContainer.addView(empty)
            enterAnim(empty, 0)
            return
        }

        val tf = SimpleDateFormat("HH:mm", Locale.CHINA)
        list.forEachIndexed { i, e ->
            val row = rowOf(e, tf)
            listContainer.addView(row)
            enterAnim(row, i)
        }
    }

    /** 卡片浮起 + 淡入，逐条错开 */
    private fun enterAnim(v: View, index: Int) {
        v.alpha = 0f
        v.translationY = dp(14f).toFloat()
        v.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay((index * 50L).coerceAtMost(300L))
            .setDuration(340)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.8f))
            .start()
    }

    private fun rowOf(e: CalEvent, tf: SimpleDateFormat): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            setPadding(dp(18f), dp(16f), dp(18f), dp(16f))
            background = GradientDrawable().apply {
                cornerRadius = dp(20f).toFloat()
                setColor(getColor(R.color.card))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(14f), dp(5f), dp(14f), dp(7f))
            }
        }

        // 左侧小圆点（日历颜色）
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(e.color)
            }
        }
        row.addView(dot, LinearLayout.LayoutParams(dp(9f), dp(9f)).apply {
            topMargin = dp(8f)
            rightMargin = dp(14f)
        })

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val title = TextView(this).apply {
            text = e.title
            textSize = 18f
            setTextColor(getColor(R.color.text_primary))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        col.addView(title)

        val time = TextView(this).apply {
            text = if (e.allDay) "全天" else tf.format(Date(e.begin)) + " - " +
                tf.format(Date(e.end))
            textSize = 14f
            setTextColor(getColor(R.color.text_secondary))
            setPadding(0, dp(4f), 0, 0)
        }
        col.addView(time)

        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        row.isClickable = true
        row.setOnClickListener { showDetail(e) }
        row.setOnLongClickListener {
            showRowMenu(e, row)
            true
        }

        return row
    }

    private fun isNight(): Boolean =
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    /** 长按日程：贴着条目浮出的小气泡（编辑 / 删除） */
    private fun showRowMenu(e: CalEvent, anchor: View) {
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = dp(24f).toFloat()
                setColor(if (isNight()) 0xFF2C2C2E.toInt() else 0xFF3A3A3C.toInt())
            }
            setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
            elevation = dp(10f).toFloat()
        }

        lateinit var popup: android.widget.PopupWindow

        fun item(iconRes: Int, action: () -> Unit) {
            pill.addView(android.widget.ImageView(this).apply {
                setImageResource(iconRes)
                setColorFilter(0xFFFFFFFF.toInt())
                setPadding(dp(13f), dp(12f), dp(13f), dp(12f))
                isClickable = true
                setOnClickListener {
                    popup.dismiss()
                    action()
                }
            }, LinearLayout.LayoutParams(dp(50f), dp(50f)))
        }

        item(R.drawable.ic_edit) { editEvent(e) }
        item(R.drawable.ic_delete) { confirmDelete(e) }

        popup = android.widget.PopupWindow(
            pill,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0x00000000))
        }

        pill.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val pw = pill.measuredWidth
        val ph = pill.measuredHeight
        val xoff = (anchor.width - pw) / 2
        popup.showAsDropDown(anchor, xoff, -(anchor.height + ph + dp(6f)))
    }

    private fun editEvent(e: CalEvent) {
        try {
            val uri = android.content.ContentUris.withAppendedId(
                CalendarContract.Events.CONTENT_URI, e.eventId
            )
            startActivity(Intent(Intent.ACTION_EDIT).setData(uri))
        } catch (ex: Exception) {
            android.widget.Toast.makeText(this, "系统日历不支持编辑", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete(e: CalEvent) {
        android.app.AlertDialog.Builder(this)
            .setTitle("删除「${e.title}」？")
            .setMessage("会同时从系统日历里删掉，不能恢复。")
            .setPositiveButton("删除") { _, _ ->
                try {
                    repo.deleteEvent(e.eventId)
                    reload()
                } catch (ex: Exception) {
                    android.widget.Toast.makeText(this, "删除失败", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** 点一条日程 → 整页详情 */
    private fun showDetail(e: CalEvent) {
        startActivity(
            Intent(this, DetailActivity::class.java)
                .putExtra("eventId", e.eventId)
                .putExtra("title", e.title)
                .putExtra("begin", e.begin)
                .putExtra("end", e.end)
                .putExtra("allDay", e.allDay)
                .putExtra("location", e.location)
                .putExtra("calendarId", e.calendarId)
        )
    }


    private fun weekLabel(y: Int, m: Int, d: Int): String {
        val c = Calendar.getInstance()
        c.set(y, m, d)
        return arrayOf("日", "一", "二", "三", "四", "五", "六")[c.get(Calendar.DAY_OF_WEEK) - 1]
    }
    /** 把节日名 / 休班 写进格子的标签，优先级：休班 > 节日 > 农历 */
    private fun decorate(cells: List<DayCell>): List<DayCell> = cells.map { c ->
        val adj = HolidayStore.adjustOf(this, c.year, c.month, c.day)
        val nm = HolidayStore.nameOf(this, c.year, c.month, c.day)
        when {
            adj != null -> c.copy(lunar = adj)
            nm != null -> c.copy(lunar = nm)
            else -> c
        }
    }
}

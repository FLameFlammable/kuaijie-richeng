package com.kuaijie.richeng

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.util.Calendar

/** 月视图格子里的数据 */
data class DayCell(
    val year: Int,
    val month: Int,
    val day: Int,
    val inMonth: Boolean,
    val isToday: Boolean,
    val dots: List<Int>,
    val lunar: String = ""
)

/**
 * 自绘月视图。左右拖拽时，当前月与相邻月同屏绘制、按位移错开，
 * 所以拖动过程中露出来的是「下个月」，不是空白。
 */
class MonthView(context: Context) : View(context) {

    var cells: List<DayCell> = emptyList()
        set(value) { field = value; invalidate() }

    /** 相邻月的格子，拖动时用来跟上 */
    var prevCells: List<DayCell> = emptyList()
    var nextCells: List<DayCell> = emptyList()

    /** 收起后只显示选中日所在的那一周（同一视图，不是另起一行） */
    var collapsed: Boolean = false
        set(value) { field = value; invalidate() }

    /** 收起时显示第几行（0..5） */
    var focusRow: Int = 0
        set(value) { field = value; invalidate() }

    /** 完全展开时的高度，用来算固定行高 */
    var expandedHeight: Float = 0f

    var onDayShift: ((Int) -> Unit)? = null

    /** 外部手势（列表区）拖出来的选中框位移 */
    var selDragX: Float = 0f
        set(value) { field = value; invalidate() }

    var selectedDay: Int = -1
    var selectedMonth: Int = -1
    var selectedYear: Int = -1
        set(value) { field = value; invalidate() }

    var onDayClick: ((DayCell) -> Unit)? = null
    var onSwipe: ((Int) -> Unit)? = null

    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var offsetX = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val weekLabels = arrayOf("日", "一", "二", "三", "四", "五", "六")

    private val headerHeight = dp(28f)
    private val rows = 6

    private fun dp(v: Float) = v * resources.displayMetrics.density

    init {
        textPaint.textAlign = Paint.Align.CENTER
        dotPaint.style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        drawGrid(canvas, cells, offsetX, true)
        if (!collapsed) {
            if (offsetX < 0f && nextCells.isNotEmpty()) drawGrid(canvas, nextCells, offsetX + width, false)
            if (offsetX > 0f && prevCells.isNotEmpty()) drawGrid(canvas, prevCells, offsetX - width, false)
        }
    }

    private fun drawGrid(canvas: Canvas, list: List<DayCell>, dx0: Float, isCurrent: Boolean) {
        if (list.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        val cellW = w / 7f

        // 收起态：整条不动，只有选中框跟着手指移动
        val collapseMode = collapsed && isCurrent
        val dx = if (collapseMode) 0f else dx0
        val stretch = if (collapseMode) (dx0 + selDragX).coerceIn(-cellW, cellW) else 0f

        // 行高按"完全展开时"算死，高度变小只是少画几行，不压缩；
        // 只显示一行时按可用高度算，避免选中框被裁掉
        val base = if (expandedHeight > 0f) expandedHeight else dp(320f)
        val natural = kotlin.math.max(h, base)
        val fullCellH = (natural - headerHeight) / rows
        val cellH = if (collapseMode) (h - headerHeight).coerceAtLeast(dp(40f)) else fullCellH
        val availH = (h - headerHeight).coerceAtLeast(0f)
        val visibleRows = ((availH / cellH).toInt()).coerceIn(1, rows)
        val anchor = focusRow.coerceIn(0, rows - 1)
        val startRow = (anchor - (visibleRows - 1)).coerceIn(0, rows - visibleRows)

        // 星期头只在当前页显示
        if (isCurrent) {
            textPaint.textSize = dp(13.5f)
            textPaint.color = Color.parseColor("#8A8A8E")
            textPaint.typeface = Typeface.DEFAULT
            for (i in 0..6) {
                val x = dx + cellW * i + cellW / 2f
                val y = headerHeight / 2f + textPaint.textSize / 3f
                canvas.drawText(weekLabels[i], x, y, textPaint)
            }
        }

        textPaint.textSize = dp(19f)
        for (idx in list.indices) {
            val row = idx / 7
            if (row < startRow || row >= startRow + visibleRows) continue
            val col = idx % 7
            val cell = list[idx]
            val cx = dx + cellW * col + cellW / 2f
            val cy = headerHeight + cellH * (row - startRow) + cellH / 2f

            val isSelected = isCurrent &&
                cell.year == selectedYear && cell.month == selectedMonth && cell.day == selectedDay

            if (isSelected) {
                paint.color = context.getColor(R.color.selected_bg)
                var left = dx + cellW * col + dp(4f)
                var right = dx + cellW * (col + 1) - dp(4f)
                if (stretch > 0f) right += stretch
                if (stretch < 0f) left += stretch
                // 选中框固定高度，不随格子拉伸
                val selH = dp(38f)
                val cySel = headerHeight + cellH * (row - startRow) + cellH / 2f
                val r = RectF(left, cySel - selH / 2f, right, cySel + selH / 2f)
                canvas.drawRoundRect(r, dp(10f), dp(10f), paint)
            }

            if (cell.isToday && isCurrent) {
                paint.color = context.getColor(R.color.accent)
                canvas.drawCircle(cx, cy, dp(14f), paint)
                textPaint.color = Color.WHITE
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            } else {
                textPaint.typeface = Typeface.DEFAULT
                textPaint.color = when {
                    !cell.inMonth -> context.getColor(R.color.text_tertiary)
                    isSelected -> context.getColor(R.color.accent)
                    else -> context.getColor(R.color.text_primary)
                }
            }

            canvas.drawText(cell.day.toString(), cx, cy - dp(4f) + textPaint.textSize / 3f, textPaint)

            if (cell.lunar.isNotEmpty()) {
                textPaint.textSize = dp(9f)
                textPaint.typeface = Typeface.DEFAULT
                textPaint.color = if (cell.isToday) context.getColor(R.color.accent)
                else context.getColor(R.color.text_secondary)
                canvas.drawText(cell.lunar, cx, cy + dp(11f), textPaint)
                textPaint.textSize = dp(19f)
            }

            if (cell.dots.isNotEmpty()) {
                val n = cell.dots.size
                val gap = dp(5f)
                val totalW = gap * (n - 1)
                var ddx = cx - totalW / 2f
                for (color in cell.dots) {
                    dotPaint.color = color
                    canvas.drawCircle(ddx, cy + dp(20f), dp(2.2f), dotPaint)
                    ddx += gap
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
                offsetX = 0f
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (!dragging) {
                    if (kotlin.math.abs(dx) > dp(8f) && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (kotlin.math.abs(dy) > dp(8f)) {
                        return false
                    }
                }
                if (dragging) {
                    offsetX = dx
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!dragging) {
                    val cellW = width / 7f
                    val cellH = (height - headerHeight) / rows
                    val col = (event.x / cellW).toInt().coerceIn(0, 6)
                    val row = ((event.y - headerHeight) / cellH).toInt()
                    if (row in 0 until rows) {
                        val idx = row * 7 + col
                        if (idx < cells.size) onDayClick?.invoke(cells[idx])
                    }
                    offsetX = 0f
                    invalidate()
                    return true
                }

                val threshold = width * 0.22f
                val target = when {
                    offsetX < -threshold -> -width.toFloat()
                    offsetX > threshold -> width.toFloat()
                    else -> 0f
                }
                animateOffset(target) {
                    if (target != 0f) {
                        val left = target < 0
                        offsetX = 0f
                        if (collapsed) onDayShift?.invoke(if (left) 7 else -7)
                        else onSwipe?.invoke(if (left) 1 else -1)
                        invalidate()
                    }
                }
                dragging = false
                return true
            }
        }
        return true
    }

    private fun animateOffset(target: Float, end: () -> Unit) {
        val start = offsetX
        val anim = android.animation.ValueAnimator.ofFloat(start, target)
        anim.duration = if (target == 0f) 220 else 190
        anim.interpolator = android.view.animation.DecelerateInterpolator(1.8f)
        anim.addUpdateListener {
            offsetX = it.animatedValue as Float
            invalidate()
        }
        anim.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                offsetX = target
                invalidate()
                end()
            }
        })
        anim.start()
    }

    companion object {
        fun buildCells(
            year: Int,
            month: Int,
            eventsByDay: Map<Long, List<CalEvent>>,
            todayY: Int,
            todayM: Int,
            todayD: Int
        ): List<DayCell> {
            val cal = Calendar.getInstance()
            cal.set(year, month, 1, 0, 0, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val firstDow = cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
            cal.add(Calendar.DAY_OF_MONTH, -firstDow)

            val list = ArrayList<DayCell>(42)
            val tmp = cal.clone() as Calendar
            for (i in 0 until 42) {
                val y = tmp.get(Calendar.YEAR)
                val m = tmp.get(Calendar.MONTH)
                val d = tmp.get(Calendar.DAY_OF_MONTH)
                val evs = eventsByDay[dayKey(y, m, d)].orEmpty()
                list.add(
                    DayCell(
                        year = y, month = m, day = d,
                        inMonth = (m == month),
                        isToday = (y == todayY && m == todayM && d == todayD),
                        dots = evs.take(3).map { it.color },
                        lunar = Holidays.labelOf(y, m, d)
                    )
                )
                tmp.add(Calendar.DAY_OF_MONTH, 1)
            }
            return list
        }

        fun dayKey(y: Int, m: Int, d: Int): Long = y * 10000L + m * 100L + d
    }
}

package com.kuaijie.richeng

/**
 * 农历换算。数据覆盖 2000–2060，超出范围返回 null。
 */
object Lunar {

    // 每年一个 16 进制数：低 4 位＝闰月月份，其余位＝各月大小（标准压位表）
    private val INFO = intArrayOf(
        0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
        0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
        0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
        0x06566, 0x0d4a0, 0x0ea50, 0x06e95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
        0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
        0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
        0x0aea6
    )
    private const val START_YEAR = 2000

    private val MONTH_CN = arrayOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
    private val DAY_CN = arrayOf(
        "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
        "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
        "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"
    )
    private val GAN = arrayOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
    private val ZHI = arrayOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
    private val ANIMAL = arrayOf("鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪")

    private fun info(y: Int): Int {
        val i = y - START_YEAR
        return if (i in INFO.indices) INFO[i] else 0
    }

    private fun leapMonth(y: Int): Int = info(y) and 0xf

    private fun leapDays(y: Int): Int =
        if (leapMonth(y) == 0) 0 else if (info(y) and 0x10000 != 0) 30 else 29

    private fun monthDays(y: Int, m: Int): Int =
        if (info(y) and (0x10000 shr m) != 0) 30 else 29

    private fun yearDays(y: Int): Int {
        var sum = 348
        var i = 0x8000
        while (i > 0x8) {
            if (info(y) and i != 0) sum += 1
            i = i shr 1
        }
        return sum + leapDays(y)
    }

    data class DateInfo(
        val month: Int,
        val day: Int,
        val leap: Boolean,
        val monthName: String,
        val dayName: String,
        val ganZhiYear: String,
        val animal: String
    ) {
        /** 格子里的小标签：初一显示月份，其余显示日 */
        val shortLabel: String get() = if (day == 1) "${monthName}月" else dayName

        /** 完整写法：丙午马年 冬月初三 */
        val full: String get() = "$ganZhiYear${animal}年 ${monthName}月$dayName"
    }

    private fun dayNumber(y: Int, m1: Int, d: Int): Long {
        val c = java.util.Calendar.getInstance()
        c.clear()
        c.set(y, m1 - 1, d)
        return c.timeInMillis / 86400000L
    }

    /** 公历 → 农历 */
    fun of(y: Int, m0: Int, d: Int): DateInfo? {
        if (y < START_YEAR || y > START_YEAR + INFO.size - 1) return null
        val base = dayNumber(2000, 2, 5)          // 2000-02-05 = 正月初一
        var offset = (dayNumber(y, m0 + 1, d) - base).toInt()
        if (offset < 0) return null

        var ly = START_YEAR
        while (offset >= yearDays(ly)) {
            offset -= yearDays(ly)
            ly++
        }

        val leap = leapMonth(ly)
        var month = 1
        var leapDone = false
        var isLeap = false
        var remain = offset

        while (month <= 12) {
            if (leap > 0 && month == leap + 1 && !leapDone) {
                leapDone = true
                val ld = leapDays(ly)
                if (remain < ld) {
                    isLeap = true
                    break
                }
                remain -= ld
            }
            val md = monthDays(ly, month)
            if (remain < md) break
            remain -= md
            month++
        }

        val day = remain + 1
        val mName = MONTH_CN[(month - 1).coerceIn(0, 11)]
        val gz = ((ly - 4) % 60 + 60) % 60
        return DateInfo(
            month = month,
            day = day,
            leap = isLeap,
            monthName = mName,
            dayName = DAY_CN[(day - 1).coerceIn(0, 29)],
            ganZhiYear = GAN[gz % 10] + ZHI[gz % 12],
            animal = ANIMAL[((ly - 4) % 12 + 12) % 12]
        )
    }
}

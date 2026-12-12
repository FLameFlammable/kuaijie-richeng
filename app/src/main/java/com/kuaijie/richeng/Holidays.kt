package com.kuaijie.richeng

/**
 * 节假日：固定公历（元旦/劳动/国庆）+ 农历（春节/端午/中秋）+ 清明（近似 4/5）。
 * 调休的「休/班」需要官方表，这里只留数据结构，等有官方数据再填。
 */
object Holidays {

    /** 公历固定 */
    private val FIXED = mapOf(
        "01-01" to "元旦",
        "05-01" to "劳动节",
        "10-01" to "国庆节",
        "10-02" to "国庆节",
        "10-03" to "国庆节"
    )

    /** 调休：手填，格式 "2026-12-13" to "休" / "班" */
    private val ADJUST = mapOf<String, String>()

    fun nameOf(y: Int, m0: Int, d: Int): String? {
        val key = "%02d-%02d".format(m0 + 1, d)
        FIXED[key]?.let { return it }

        val l = Lunar.of(y, m0, d) ?: return null
        return when {
            l.month == 1 && l.day == 1 -> "春节"
            l.month == 1 && l.day == 2 -> "春节"
            l.month == 1 && l.day == 3 -> "春节"
            l.month == 5 && l.day == 5 -> "端午"
            l.month == 8 && l.day == 15 -> "中秋"
            m0 == 3 && d == 5 -> "清明"
            else -> null
        }
    }

    /** 休 / 班 标记 */
    fun adjustOf(y: Int, m0: Int, d: Int): String? =
        ADJUST["%04d-%02d-%02d".format(y, m0 + 1, d)]

    /** 格子里的标签：节日优先，其次农历 */
    fun labelOf(y: Int, m0: Int, d: Int): String {
        nameOf(y, m0, d)?.let { return it }
        return Lunar.of(y, m0, d)?.shortLabel ?: ""
    }
}

package com.kuaijie.richeng

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.StrikethroughSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.text.style.ForegroundColorSpan

/**
 * 极简 Markdown 排版：只做 AI 回答里真正会出现的几种，
 * 支持 **粗体**、*斜体*、`行内代码`、# 标题、- 列表、1. 有序、``` 代码块、--- 分隔线。
 */
object Markdown {

    fun render(
        src: String,
        textColor: Int,
        codeColor: Int,
        codeBg: Int
    ): CharSequence {
        val sb = SpannableStringBuilder()
        val lines = src.replace("\r\n", "\n").split("\n")
        var inCode = false
        val codeBuf = StringBuilder()

        for (raw in lines) {
            val t = raw.trimStart()
            if (t.startsWith("```")) {
                if (inCode) {
                    appendCodeBlock(sb, codeBuf.toString().trimEnd(), codeColor, codeBg)
                    codeBuf.clear()
                }
                inCode = !inCode
                continue
            }
            if (inCode) {
                codeBuf.append(raw).append("\n")
                continue
            }
            if (raw.isBlank()) {
                sb.append("\n")
                continue
            }
            val heading = when {
                t.startsWith("### ") -> 3
                t.startsWith("## ") -> 2
                t.startsWith("# ") -> 1
                else -> 0
            }
            if (heading > 0) {
                val start = sb.length
                appendInline(sb, t.substring(heading + 1), codeColor, codeBg)
                sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(
                    RelativeSizeSpan(when (heading) { 1 -> 1.28f; 2 -> 1.16f; else -> 1.08f }),
                    start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                sb.append("\n")
                continue
            }
            if (t == "---" || t == "***" || t == "___") {
                sb.append("────────────────\n")
                continue
            }
            if (t.startsWith("> ")) {
                val start = sb.length
                sb.append("▎ ")
                appendInline(sb, t.substring(2), codeColor, codeBg)
                sb.setSpan(
                    StyleSpan(Typeface.ITALIC), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                sb.append("\n")
                continue
            }
            if (t.startsWith("|") && t.endsWith("|")) {
                val cells = t.trim('|').split("|").map { it.trim() }
                if (cells.all { c -> c.matches(Regex("^:?-{2,}:?$")) }) continue
                val start = sb.length
                appendInline(sb, cells.joinToString("    "), codeColor, codeBg)
                sb.setSpan(TypefaceSpan("monospace"), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.append("\n")
                continue
            }
            if (t.startsWith("  - ") || t.startsWith("  * ")) {
                sb.append("      •  ")
                appendInline(sb, t.trimStart().substring(2), codeColor, codeBg)
                sb.append("\n")
                continue
            }
            if (t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ")) {
                sb.append("•  ")
                val start = sb.length
                appendInline(sb, t.substring(2), codeColor, codeBg)
                sb.setSpan(StyleSpan(Typeface.NORMAL), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.append("\n")
                continue
            }
            val ordered = Regex("^(\\d{1,2})\\.\\s+").find(t)
            if (ordered != null) {
                sb.append(ordered.groupValues[1]).append(".  ")
                appendInline(sb, t.substring(ordered.value.length), codeColor, codeBg)
                sb.append("\n")
                continue
            }
            appendInline(sb, t, codeColor, codeBg)
            sb.append("\n")
        }
        if (inCode && codeBuf.isNotEmpty()) {
            appendCodeBlock(sb, codeBuf.toString().trimEnd(), codeColor, codeBg)
        }
        return sb
    }

    /** 把常见 LaTeX 命令降级成可读的 Unicode/文本，不做真正排版 */
    private fun texToText(src: String): String {
        var t = src
        // \frac{a}{b} -> a/b
        val frac = Regex("\\\\frac\\{([^{}]*)\\}\\{([^{}]*)\\}")
        while (frac.containsMatchIn(t)) {
            t = t.replace(frac) { "(${it.groupValues[1]})/(${it.groupValues[2]})" }
        }
        t = t.replace(Regex("\\\\sqrt\\{([^{}]*)\\}")) { "√(${it.groupValues[1]})" }
        val map = mapOf(
            "\\\\times" to "×", "\\\\cdot" to "·", "\\\\div" to "÷", "\\\\pm" to "±",
            "\\\\pi" to "π", "\\\\alpha" to "α", "\\\\beta" to "β", "\\\\gamma" to "γ",
            "\\\\theta" to "θ", "\\\\lambda" to "λ", "\\\\mu" to "μ", "\\\\sigma" to "σ",
            "\\\\omega" to "ω", "\\\\infty" to "∞", "\\\\le" to "≤", "\\\\leq" to "≤",
            "\\\\ge" to "≥", "\\\\geq" to "≥", "\\\\ne" to "≠", "\\\\neq" to "≠",
            "\\\\approx" to "≈", "\\\\int" to "∫", "\\\\sum" to "∑", "\\\\prod" to "∏",
            "\\\\lim" to "lim", "\\\\to" to "→", "\\\\rightarrow" to "→",
            "\\\\in" to "∈", "\\\\angle" to "∠", "\\\\degree" to "°", "\\\\circ" to "°",
            "\\\\left" to "", "\\\\right" to "", "\\\\," to " ", "\\\\;" to " "
        )
        for ((k, v) in map) t = t.replace(Regex(k), v)
        t = t.replace(Regex("\\\\text\\{([^{}]*)\\}")) { it.groupValues[1] }
        t = t.replace(Regex("\\\\[a-zA-Z]+"), "")
        t = t.replace("{", "").replace("}", "")
        t = t.replace("^", "^").replace("_", "_")
        return t.trim()
    }

    private fun appendCodeBlock(sb: SpannableStringBuilder, code: String, codeColor: Int, codeBg: Int) {
        val start = sb.length
        sb.append(code)
        sb.setSpan(TypefaceSpan("monospace"), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(BackgroundColorSpan(codeBg), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.append("\n")
    }

    /** 行内：**粗** / *斜* / `代码` / ~~删除~~ / [文本](链接) */
    private fun appendInline(
        sb: SpannableStringBuilder, s: String, codeColor: Int, codeBg: Int, linkColor: Int = 0xFF4A9EFF.toInt()
    ) {
        var i = 0
        while (i < s.length) {
            if (s.startsWith("~~", i)) {
                val end = s.indexOf("~~", i + 2)
                if (end > i + 1) {
                    val st = sb.length
                    sb.append(s.substring(i + 2, end))
                    sb.setSpan(StrikethroughSpan(), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 2
                    continue
                }
            }
            if (s[i] == '$') {
                val block = s.startsWith("$$", i)
                val open = if (block) 2 else 1
                val close = s.indexOf(if (block) "$$" else "$", i + open)
                if (close > i + open) {
                    val raw = s.substring(i + open, close)
                    val st = sb.length
                    sb.append(texToText(raw))
                    sb.setSpan(
                        TypefaceSpan("serif"), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    sb.setSpan(
                        StyleSpan(Typeface.ITALIC), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    i = close + open
                    continue
                }
            }
            if (s[i] == '[') {
                val rb = s.indexOf(']', i + 1)
                if (rb > i && rb + 1 < s.length && s[rb + 1] == '(') {
                    val rp = s.indexOf(')', rb + 2)
                    if (rp > rb) {
                        val label = s.substring(i + 1, rb)
                        val url = s.substring(rb + 2, rp)
                        val st = sb.length
                        sb.append(label)
                        sb.setSpan(URLSpan(url), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(
                            ForegroundColorSpan(linkColor), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                        i = rp + 1
                        continue
                    }
                }
            }
            if (s.startsWith("**", i)) {
                val end = s.indexOf("**", i + 2)
                if (end > i + 1) {
                    val st = sb.length
                    sb.append(s.substring(i + 2, end))
                    sb.setSpan(StyleSpan(Typeface.BOLD), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 2
                    continue
                }
            }
            if (s[i] == '`') {
                val end = s.indexOf('`', i + 1)
                if (end > i) {
                    val st = sb.length
                    sb.append(s.substring(i + 1, end))
                    sb.setSpan(TypefaceSpan("monospace"), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(BackgroundColorSpan(codeBg), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 1
                    continue
                }
            }
            if (s[i] == '*') {
                val end = s.indexOf('*', i + 1)
                if (end > i + 1) {
                    val st = sb.length
                    sb.append(s.substring(i + 1, end))
                    sb.setSpan(StyleSpan(Typeface.ITALIC), st, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = end + 1
                    continue
                }
            }
            sb.append(s[i])
            i++
        }
    }
}

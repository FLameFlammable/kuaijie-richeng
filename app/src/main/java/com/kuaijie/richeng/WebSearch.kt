package com.kuaijie.richeng

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 本地联网搜索：抓 cn.bing.com 的结果页，取标题+摘要前几条。
 * 不依赖任何厂商的 server tool，换后端也能用。
 */
object WebSearch {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 14; Xiaomi 15 Pro) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/124.0.0.0 Mobile Safari/537.36"

    fun query(q: String): String {
        val body = fetch("https://cn.bing.com/search?q=" + URLEncoder.encode(q, "UTF-8")) ?: return ""
        val items = Regex("<li class=\"b_algo\"[\\s\\S]*?</li>", RegexOption.DOT_MATCHES_ALL)
            .findAll(body).take(6).mapNotNull { m ->
                val block = m.value
                val title = Regex("<h2[^>]*>([\\s\\S]*?)</h2>", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1)?.let { strip(it) }.orEmpty()
                if (title.isEmpty()) return@mapNotNull null
                val snippet = Regex("<p[^>]*>([\\s\\S]*?)</p>", RegexOption.DOT_MATCHES_ALL)
                    .find(block)?.groupValues?.get(1)?.let { strip(it) }.orEmpty()
                "- $title" + if (snippet.isNotEmpty()) "：$snippet" else ""
            }.toList()
        return items.joinToString("\n").take(2400)
    }

    private fun fetch(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 15000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
        val code = c.responseCode
        val s = if (code in 200..299) c.inputStream else c.errorStream
        val body = s?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }
        c.disconnect()
        if (code in 200..299) body else null
    } catch (e: Exception) {
        null
    }

    private fun strip(html: String): String = html
        .replace(Regex("<[^>]+>"), "")
        .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(300)
}

package com.singularity.reader.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 아카라이브 '나무위키 실검 채널'(arca.live/b/namuhotnow) HTML 파서.
 * 아카라이브는 Cloudflare 보호를 쓰므로 HTML 은 WebView([com.singularity.reader.web.WebFetcher])로 받아온다.
 */
object ArcaParser {
    const val CHANNEL = "namuhotnow"
    const val BASE = "https://arca.live"

    fun listUrl(page: Int, best: Boolean): String =
        "$BASE/b/$CHANNEL?" + (if (best) "mode=best&" else "") + "p=$page"

    private val idRe = Regex("/b/$CHANNEL/(\\d+)")

    fun parseList(html: String): List<PostSummary> {
        val doc = Jsoup.parse(html, BASE)
        val rows = doc.select("a.vrow, div.vrow").ifEmpty { doc.select(".list-table a[href*=/b/$CHANNEL/]") }
        return rows.mapNotNull { row ->
            if (row.hasClass("notice") || row.hasClass("head")) return@mapNotNull null
            val linkEl = if (row.tagName() == "a") row else row.selectFirst("a[href*=/b/$CHANNEL/]")
            val href = linkEl?.attr("href").orEmpty()
            val id = idRe.find(href)?.groupValues?.get(1) ?: return@mapNotNull null
            val titleEl = row.selectFirst(".title") ?: row.selectFirst(".col-title")
            val title = titleEl?.ownText()?.trim().orEmpty().ifEmpty { titleEl?.text()?.trim().orEmpty() }
            if (title.isEmpty()) return@mapNotNull null
            val category = row.selectFirst(".badges .badge, .badge")?.text()?.trim().orEmpty()
            val comments = row.selectFirst(".comment-count")?.text()?.trim()?.trim('[', ']').orEmpty()
            val author = row.selectFirst(".col-author .user-info [data-filter]")?.text()?.trim()
                ?: row.selectFirst(".col-author")?.text()?.trim().orEmpty()
            val time = row.selectFirst(".col-time time")?.let { formatTime(it) }
                ?: row.selectFirst(".col-time")?.text()?.trim().orEmpty()
            val views = row.selectFirst(".col-view")?.text()?.trim().orEmpty()
            val likes = row.selectFirst(".col-rate")?.text()?.trim().orEmpty()
            val hasImage = row.selectFirst(".vrow-preview, .media-icon, .ion-ios-photos-outline, .ion-ios-videocam") != null
            PostSummary(
                source = Source.ARCA, id = id, url = "$BASE/b/$CHANNEL/$id",
                title = title, category = category, author = author, time = time,
                views = views, likes = likes, comments = comments, hasImage = hasImage,
            )
        }.distinctBy { it.id }
    }

    /** <time datetime="2026-11-28T09:12:00.000Z"> → 로컬 시각 "11.28 18:12" */
    private fun formatTime(t: Element): String {
        val dt = t.attr("datetime")
        return runCatching {
            val instant = java.time.Instant.parse(dt)
            val z = instant.atZone(java.time.ZoneId.systemDefault())
            val now = java.time.LocalDate.now()
            if (z.toLocalDate() == now) String.format("%02d:%02d", z.hour, z.minute)
            else String.format("%02d.%02d %02d:%02d", z.monthValue, z.dayOfMonth, z.hour, z.minute)
        }.getOrElse { t.text().trim() }
    }

    fun parseDetail(url: String, html: String): PostDetail {
        val doc = Jsoup.parse(html, BASE)
        val head = doc.selectFirst(".article-head")
        val titleEl = head?.selectFirst(".title")
        val category = titleEl?.selectFirst(".badge")?.text()?.trim().orEmpty()
        val title = titleEl?.ownText()?.trim().orEmpty().ifEmpty { titleEl?.text()?.trim().orEmpty() }
            .ifEmpty { doc.title().substringBefore(" - ").trim() }
        val author = head?.selectFirst(".member-info .user-info [data-filter]")?.text()?.trim()
            ?: head?.selectFirst(".member-info")?.text()?.trim().orEmpty()

        // article-info 는 <span class="head">조회수</span><span class="body">123</span> 쌍으로 되어 있다
        val info = mutableMapOf<String, String>()
        head?.select(".article-info .head")?.forEach { h ->
            val body = h.nextElementSibling()
            if (body != null && body.hasClass("body")) info[h.text().trim()] = body.text().trim()
        }
        val time = head?.selectFirst(".article-info time")?.let { formatTime(it) }.orEmpty()

        val content = doc.selectFirst(".article-body .article-content")
            ?: doc.selectFirst(".article-content") ?: doc.selectFirst(".article-body")
        val blocks = HtmlBody.parse(content, BASE)

        val comments = mutableListOf<Comment>()
        doc.select(".article-comment .comment-item").forEach { item ->
            val author2 = item.selectFirst(".user-info [data-filter]")?.text()?.trim()
                ?: item.selectFirst(".user-info")?.text()?.trim().orEmpty()
            val msg = item.selectFirst(".message")
            val text = msg?.selectFirst(".text")?.wholeText()?.trim()
                ?: msg?.text()?.trim().orEmpty()
            val images = msg?.select("img, video")?.mapNotNull { el ->
                if (el.tagName() == "video") el.attr("data-orig").ifBlank { el.attr("src") }.takeIf { it.isNotBlank() }
                    ?.let { HtmlBody.absolute(it, BASE) }
                else HtmlBody.imageUrl(el, BASE)
            }.orEmpty()
            val date = item.selectFirst("time")?.let { formatTime(it) }.orEmpty()
            // 답글은 comment-wrapper 안에 또 comment-wrapper 로 중첩된다
            val depth = item.parents().count { it.hasClass("comment-wrapper") }
            if (author2.isNotEmpty() || text.isNotEmpty() || images.isNotEmpty()) {
                comments += Comment(author2, text, date, isReply = depth > 1, images = images)
            }
        }

        return PostDetail(
            url = url, title = title, category = category, author = author, time = time,
            views = info["조회수"].orEmpty(), likes = info["추천"].orEmpty(),
            blocks = blocks, comments = comments, commentTotal = info["댓글"].orEmpty(),
        )
    }

    fun looksLikeChannelPage(html: String): Boolean =
        html.contains("vrow") || html.contains("article-content") || html.contains("article-head")
}

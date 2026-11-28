package com.singularity.reader.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

/** DC인사이드 모바일 페이지에서 '특이점이 온다' 마이너 갤러리 개념글만 가져온다. */
object DcRepository {
    private const val GALL = "thesingularity"
    private const val BASE = "https://m.dcinside.com"

    fun listUrl(page: Int) = "$BASE/board/$GALL?recommend=1&page=$page"

    suspend fun list(page: Int): List<PostSummary> {
        val html = Http.get(listUrl(page))
        return withContext(Dispatchers.Default) { parseList(html) }
    }

    fun parseList(html: String): List<PostSummary> {
        val doc = Jsoup.parse(html, BASE)
        val idRe = Regex("/board/$GALL/(\\d+)")
        return doc.select("ul.gall-detail-lst > li").mapNotNull { li ->
            val a = li.selectFirst("div.gall-detail-lnktb a.lt") ?: return@mapNotNull null
            val href = a.attr("href")
            val id = idRe.find(href)?.groupValues?.get(1) ?: return@mapNotNull null
            val title = a.selectFirst(".subjectin")?.text()?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            val info = a.select("ul.ginfo > li")
            val nick = a.selectFirst("li.list-nick")?.text()?.trim().orEmpty()
            val rest = info.filterNot { it.hasClass("list-nick") || it.hasClass("up-add") }.map { it.text().trim() }
            val category = rest.getOrNull(0).orEmpty()
            val time = rest.firstOrNull { Regex("^\\d{1,2}[:.]\\d{2}").containsMatchIn(it) || Regex("^\\d{2}\\.\\d{2}").containsMatchIn(it) }.orEmpty()
            val views = rest.firstOrNull { it.startsWith("조회") }?.removePrefix("조회")?.trim().orEmpty()
            val likes = a.selectFirst("li.up-add span")?.text()?.trim().orEmpty()
            val comments = li.selectFirst("a.rt .ct")?.text()?.trim().orEmpty()
            val hasImage = a.selectFirst(".sp-lst-img, .sp-lst-recoimg, .sp-lst-recoplay, .sp-lst-play") != null
            PostSummary(
                source = Source.DC, id = id,
                url = "$BASE/board/$GALL/$id?recommend=1",
                title = title, category = category, author = nick, time = time,
                views = views, likes = likes, comments = comments, hasImage = hasImage,
            )
        }.distinctBy { it.id }
    }

    suspend fun detail(url: String): PostDetail {
        val html = Http.get(url)
        return withContext(Dispatchers.Default) { parseDetail(url, html) }
    }

    fun parseDetail(url: String, html: String): PostDetail {
        val doc = Jsoup.parse(html, BASE)
        val titBox = doc.selectFirst(".gallview-tit-box")
        val rawTitle = titBox?.selectFirst("span.tit")?.text()?.trim().orEmpty()
        val catMatch = Regex("^\\[([^\\]]*)]\\s*").find(rawTitle)
        val category = catMatch?.groupValues?.get(1).orEmpty()
        val title = if (catMatch != null) rawTitle.substring(catMatch.range.last + 1).trim() else rawTitle
        val infos = titBox?.select("ul.ginfo2 > li").orEmpty()
        val author = infos.getOrNull(0)?.selectFirst(".nick")?.text()?.trim().orEmpty()
        val time = infos.getOrNull(1)?.text()?.trim().orEmpty()
        val stat = doc.select(".gall-thum-btm-inner ul.ginfo2 > li")
        val views = stat.firstOrNull { it.text().startsWith("조회") }?.text()?.replace("조회수", "")?.trim().orEmpty()
        val likes = stat.firstOrNull { it.hasClass("up-add") }?.selectFirst("span")?.text().orEmpty()
        val commentTotal = doc.selectFirst("#reple_totalCnt")?.attr("value").orEmpty()

        val body = HtmlBody.parse(doc.selectFirst(".thum-txtin"), BASE)

        val comments = doc.select("ul.all-comment-lst > li").mapNotNull { li ->
            if (!li.hasClass("comment") && !li.hasClass("comment-add")) return@mapNotNull null
            val nick = li.selectFirst(".nick")?.text()?.trim().orEmpty()
            val ip = li.selectFirst(".blockCommentIp, .ip")?.text()?.trim().orEmpty()
            val txtEl = li.selectFirst("p.txt")
            val images = txtEl?.select("img")?.mapNotNull { HtmlBody.imageUrl(it, BASE) }.orEmpty()
            val text = txtEl?.text()?.trim()?.removeSuffix("- dc App")?.trim().orEmpty()
            val date = li.selectFirst(".date")?.text()?.trim().orEmpty()
            if (nick.isEmpty() && text.isEmpty() && images.isEmpty()) return@mapNotNull null
            Comment(
                author = if (ip.isNotEmpty() && !nick.contains(ip)) "$nick$ip" else nick,
                text = text, date = date, isReply = li.hasClass("comment-add"), images = images,
            )
        }

        return PostDetail(url, title, category, author, time, views, likes, body, comments, commentTotal)
    }
}

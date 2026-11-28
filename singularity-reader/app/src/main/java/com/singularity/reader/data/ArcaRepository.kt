package com.singularity.reader.data

import com.singularity.reader.web.WebFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ArcaRepository(private val fetcher: WebFetcher) {
    suspend fun list(page: Int, best: Boolean): List<PostSummary> {
        val html = fetcher.fetch(ArcaParser.listUrl(page, best)) { it.contains("vrow") }
        return withContext(Dispatchers.Default) { ArcaParser.parseList(html) }
    }

    suspend fun detail(url: String): PostDetail {
        val html = fetcher.fetch(url) { it.contains("article-content") || it.contains("article-body") }
        return withContext(Dispatchers.Default) { ArcaParser.parseDetail(url, html) }
    }
}

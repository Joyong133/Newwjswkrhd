package com.singularity.reader.ui

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.singularity.reader.data.ArcaRepository
import com.singularity.reader.data.DcRepository
import com.singularity.reader.data.PostDetail
import com.singularity.reader.data.PostSummary
import com.singularity.reader.data.Source
import com.singularity.reader.web.WebFetcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class FeedState(
    val items: List<PostSummary> = emptyList(),
    val page: Int = 0,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: String? = null,
    val endReached: Boolean = false,
)

data class DetailState(
    val post: PostSummary,
    val loading: Boolean = true,
    val detail: PostDetail? = null,
    val error: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val fetcher = WebFetcher(app)
    private val arca = ArcaRepository(fetcher)
    private val prefs = app.getSharedPreferences("reader", Context.MODE_PRIVATE)

    var tab by mutableStateOf(Source.DC); private set
    var arcaBest by mutableStateOf(prefs.getBoolean("arcaBest", false)); private set
    val feeds = mutableStateMapOf(Source.DC to FeedState(), Source.ARCA to FeedState())
    var detail by mutableStateOf<DetailState?>(null); private set

    private val readIds = mutableStateMapOf<String, Boolean>().apply {
        prefs.getStringSet("read", emptySet())!!.forEach { put(it, true) }
    }
    private val jobs = mutableMapOf<Source, Job>()
    private var detailJob: Job? = null

    init { loadMore(Source.DC) }

    fun isRead(p: PostSummary) = readIds.containsKey(key(p))
    private fun key(p: PostSummary) = "${p.source.name}:${p.id}"

    fun selectTab(s: Source) {
        tab = s
        if (feeds[s]!!.items.isEmpty() && !feeds[s]!!.loading) loadMore(s)
    }

    fun toggleArcaBest(best: Boolean) {
        if (best == arcaBest) return
        arcaBest = best
        prefs.edit().putBoolean("arcaBest", best).apply()
        refresh(Source.ARCA)
    }

    fun refresh(s: Source) {
        jobs[s]?.cancel()
        feeds[s] = feeds[s]!!.copy(refreshing = true, error = null)
        load(s, page = 1, replace = true)
    }

    fun loadMore(s: Source) {
        val f = feeds[s]!!
        if (f.loading || f.endReached) return
        load(s, page = f.page + 1, replace = false)
    }

    private fun load(s: Source, page: Int, replace: Boolean) {
        feeds[s] = feeds[s]!!.copy(loading = true, error = null)
        jobs[s] = viewModelScope.launch {
            try {
                val got = when (s) {
                    Source.DC -> DcRepository.list(page)
                    Source.ARCA -> arca.list(page, arcaBest)
                }
                val cur = feeds[s]!!
                val base = if (replace) emptyList() else cur.items
                val seen = base.map { it.id }.toHashSet()
                val fresh = got.filter { it.id !in seen }
                feeds[s] = cur.copy(
                    items = base + fresh, page = page, loading = false, refreshing = false,
                    endReached = got.isEmpty(),
                    error = if (got.isEmpty() && base.isEmpty()) "글을 찾지 못했어요" else null,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                feeds[s] = feeds[s]!!.copy(loading = false, refreshing = false, error = e.message ?: "불러오기 실패")
            }
        }
    }

    fun open(p: PostSummary) {
        readIds[key(p)] = true
        prefs.edit().putStringSet("read", readIds.keys.toList().takeLast(2000).toSet()).apply()
        detail = DetailState(p)
        loadDetail()
    }

    fun loadDetail() {
        val d = detail ?: return
        detailJob?.cancel()
        detail = d.copy(loading = true, error = null)
        detailJob = viewModelScope.launch {
            try {
                val res = when (d.post.source) {
                    Source.DC -> DcRepository.detail(d.post.url)
                    Source.ARCA -> arca.detail(d.post.url)
                }
                detail = detail?.takeIf { it.post == d.post }?.copy(loading = false, detail = res)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                detail = detail?.takeIf { it.post == d.post }?.copy(loading = false, error = e.message ?: "불러오기 실패")
            }
        }
    }

    fun closeDetail() {
        detailJob?.cancel()
        detail = null
    }

    override fun onCleared() {
        fetcher.webView.destroy()
    }
}

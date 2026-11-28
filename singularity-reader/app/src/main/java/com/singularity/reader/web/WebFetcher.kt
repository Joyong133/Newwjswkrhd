package com.singularity.reader.web

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONTokener
import java.io.IOException
import kotlin.coroutines.resume

/**
 * 실제 브라우저 엔진(WebView)으로 페이지를 열고, 다 그려진 HTML 을 꺼내 오는 도구.
 * Cloudflare 확인 화면이 뜨면 [challengeVisible] 이 true 가 되어 사용자가 직접 확인을 마칠 수 있도록 화면에 보여 준다.
 * 화면 표시는 앱 자체 UI 가 맡고, 이 WebView 는 HTML 을 받아 오는 용도로만 쓴다.
 */
@SuppressLint("SetJavaScriptEnabled")
class WebFetcher(context: Context) {
    val webView: WebView = WebView(context.applicationContext)

    private val _challengeVisible = MutableStateFlow(false)
    val challengeVisible: StateFlow<Boolean> = _challengeVisible

    private val mutex = Mutex()
    @Volatile private var finishedSinceLoad = false
    @Volatile private var cancelled = false

    init {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            blockNetworkImage = true // 숨은 WebView 에서는 이미지가 필요 없다 (데이터 절약)
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                finishedSinceLoad = true
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = false
        }
    }

    private suspend fun eval(js: String): String = suspendCancellableCoroutine { cont ->
        webView.evaluateJavascript(js) { raw ->
            val value = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull() ?: ""
            if (cont.isActive) cont.resume(value)
        }
    }

    private fun isChallenge(html: String, title: String): Boolean =
        title.contains("Just a moment", true) || title.contains("잠시만") ||
            title.contains("Attention Required", true) ||
            html.contains("challenge-platform") && !html.contains("article-") && !html.contains("vrow")

    suspend fun fetch(url: String, isReady: (String) -> Boolean): String = mutex.withLock {
        withContext(Dispatchers.Main) {
            finishedSinceLoad = false
            cancelled = false
            webView.loadUrl(url)
            val start = System.currentTimeMillis()
            try {
                while (true) {
                    delay(500)
                    val elapsed = System.currentTimeMillis() - start
                    if (cancelled) throw IOException("보안 확인이 취소됐어요. 새로고침하면 다시 시도해요")
                    if (finishedSinceLoad && eval("document.readyState") == "complete") {
                        val title = eval("document.title")
                        val html = eval("document.documentElement.outerHTML")
                        if (!isChallenge(html, title) && isReady(html)) return@withContext html
                        if (!isChallenge(html, title) && elapsed > 8_000) return@withContext html
                        if (isChallenge(html, title) && elapsed > 5_000 && !_challengeVisible.value) {
                            webView.settings.blockNetworkImage = false
                            _challengeVisible.value = true
                        }
                    }
                    val limit = if (_challengeVisible.value) 180_000 else 25_000
                    if (elapsed > limit) throw IOException("페이지를 불러오지 못했어요 (시간 초과)")
                }
                @Suppress("UNREACHABLE_CODE") ""
            } finally {
                _challengeVisible.value = false
                webView.settings.blockNetworkImage = true
            }
        }
    }

    /** 확인 화면을 사용자가 닫았을 때 */
    fun cancelChallenge() {
        cancelled = true
        _challengeVisible.value = false
        webView.stopLoading()
    }
}

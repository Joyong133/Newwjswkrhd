package com.singularity.reader.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

object Http {
    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"

    /** 이미지 서버가 Referer 를 확인하므로 호스트별로 붙여 준다. */
    private val refererInterceptor = Interceptor { chain ->
        val req = chain.request()
        val host = req.url.host
        val referer = when {
            host.contains("dcinside") -> "https://m.dcinside.com/"
            host.contains("namu.la") || host.contains("arca.live") -> "https://arca.live/"
            else -> null
        }
        val b = req.newBuilder()
        if (req.header("User-Agent") == null) b.header("User-Agent", MOBILE_UA)
        if (referer != null && req.header("Referer") == null) b.header("Referer", referer)
        chain.proceed(b.build())
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(refererInterceptor)
        .build()

    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url)
            .header("Accept-Language", "ko-KR,ko;q=0.9")
            .build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            res.body?.string() ?: throw IOException("빈 응답")
        }
    }
}

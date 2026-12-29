package com.mytube.copy.data.newpipe

import android.webkit.CookieManager
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as ExtractorRequest
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException

/**
 * Clean OkHttp-backed [Downloader] required by `NewPipe.init(...)`.
 *
 * - Forwards authenticated YouTube session cookies from [CookieManager] (when signed in)
 *   alongside a modern browser `User-Agent` to reduce bot rate-limits on long watch sessions.
 * - Exposes [resetConnectionPool] so recovery paths can evict throttled HTTP/2 sockets before
 *   re-extracting fresh signed stream URLs.
 */
class OkHttpDownloaderImpl(
    private val client: OkHttpClient,
    private val cookieProvider: () -> String? = { defaultCookieLookup() }
) : Downloader() {

    fun resetConnectionPool() {
        runCatching { client.connectionPool.evictAll() }
    }

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: ExtractorRequest): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBody = dataToSend?.toRequestBody(null)
        val hasCookieHeader = headers.keys.any { it.equals("Cookie", ignoreCase = true) }
        val sessionCookie = if (!hasCookieHeader && url.contains("youtube.com", ignoreCase = true)) {
            runCatching { cookieProvider() }.getOrNull()?.takeIf { it.isNotBlank() }
        } else {
            null
        }

        val okRequest = Request.Builder()
            .url(url)
            .method(httpMethod, requestBody)
            .header("User-Agent", USER_AGENT)
            .apply {
                if (sessionCookie != null) {
                    header("Cookie", sessionCookie)
                }
                headers.forEach { (key, values) ->
                    if (values.size > 1) {
                        removeHeader(key)
                        values.forEach { value -> addHeader(key, value) }
                    } else if (values.size == 1) {
                        header(key, values[0])
                    }
                }
            }
            .build()

        client.newCall(okRequest).execute().use { response ->
            if (response.code == 429) {
                resetConnectionPool()
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val bodyString = response.body?.string()
            val latestUrl = response.request.url.toString()
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                bodyString,
                latestUrl
            )
        }
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        private fun defaultCookieLookup(): String? {
            return runCatching {
                val cm = CookieManager.getInstance()
                cm.getCookie("https://www.youtube.com")
                    ?: cm.getCookie("https://m.youtube.com")
            }.getOrNull()
        }
    }
}

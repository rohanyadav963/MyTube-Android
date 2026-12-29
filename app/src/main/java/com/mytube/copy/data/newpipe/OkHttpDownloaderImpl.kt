package com.mytube.copy.data.newpipe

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
 * Uses the app's shared singleton [OkHttpClient] for connection pooling and HTTP/2.
 */
class OkHttpDownloaderImpl(
    private val client: OkHttpClient
) : Downloader() {

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: ExtractorRequest): Response {
        val httpMethod = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val dataToSend = request.dataToSend()

        val requestBody = dataToSend?.toRequestBody(null)
        val okRequest = Request.Builder()
            .url(url)
            .method(httpMethod, requestBody)
            .header("User-Agent", USER_AGENT)
            .apply {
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
                runCatching { client.connectionPool.evictAll() }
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
    }
}

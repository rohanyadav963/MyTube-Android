package com.mytube.copy

import com.mytube.copy.data.newpipe.OkHttpDownloaderImpl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.schabi.newpipe.extractor.downloader.Request as ExtractorRequest

class OkHttpDownloaderTest {

    @Test
    fun execute_forwardsSessionCookieOnYouTubeOnlyAndUsesModernUserAgent() {
        var capturedCookie: String? = null
        var capturedUa: String? = null

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                capturedCookie = req.header("Cookie")
                capturedUa = req.header("User-Agent")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("ok".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val downloader = OkHttpDownloaderImpl(
            client = client,
            cookieProvider = { "SID=test_sid; SAPISID=test_sapisid" }
        )

        downloader.execute(
            ExtractorRequest.newBuilder()
                .httpMethod("GET")
                .url("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
                .build()
        )
        assertEquals("SID=test_sid; SAPISID=test_sapisid", capturedCookie)
        assertEquals(OkHttpDownloaderImpl.USER_AGENT, capturedUa)

        // Non-YouTube origins must NOT receive session cookies
        downloader.execute(
            ExtractorRequest.newBuilder()
                .httpMethod("GET")
                .url("https://example.com/public")
                .build()
        )
        assertNull(capturedCookie)

        // Safe pool eviction call
        downloader.resetConnectionPool()
    }
}

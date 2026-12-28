package com.mytube.copy.data.adblock

import android.graphics.Bitmap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.ui.account.SessionCookieUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

/**
 * Reusable Brave-style WebViewClient ready to plug into Phase 4's headless
 * YouTube engine (or any embedded browsing surface):
 *
 * - Blocks ad/tracker network requests in [shouldInterceptRequest] with an empty response.
 * - Injects dynamic YouTube anti-ad scriptlets on [onPageStarted] and [onPageFinished].
 * - Persists blocked request counts asynchronously to [UserPreferencesManager].
 */
open class ShieldedWebViewClient(
    private val adBlockEngine: AdBlockEngine,
    private val scriptletProvider: YouTubeScriptletProvider,
    private val preferencesManager: UserPreferencesManager,
    private val statsScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : WebViewClient() {

    @Volatile
    private var currentPageUrl: String = ""

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (!url.isNullOrBlank()) {
            currentPageUrl = url
        }
        injectScriptletsIfApplicable(view, url)
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        if (!url.isNullOrBlank()) {
            currentPageUrl = url
        }
        injectScriptletsIfApplicable(view, url)
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val targetUrl = request?.url?.toString() ?: return super.shouldInterceptRequest(view, request)
        val resourceType = inferResourceType(targetUrl, request)
        val decision = adBlockEngine.shouldBlockRequest(
            url = targetUrl,
            pageUrl = currentPageUrl,
            resourceType = resourceType
        )
        if (decision.shouldBlock) {
            statsScope.launch {
                preferencesManager.incrementAdsBlocked(1L)
            }
            return emptyBlockedResponse()
        }
        return super.shouldInterceptRequest(view, request)
    }

    private fun injectScriptletsIfApplicable(view: WebView?, url: String?) {
        if (!adBlockEngine.isEnabled || view == null) return
        if (!SessionCookieUtils.isYouTubeHost(url)) return
        view.evaluateJavascript(scriptletProvider.getScriptletJs(), null)
    }

    private fun emptyBlockedResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream(ByteArray(0))
        )
    }

    private fun inferResourceType(url: String, request: WebResourceRequest): String {
        val accept = request.requestHeaders["Accept"].orEmpty().lowercase()
        return when {
            accept.contains("text/css") || url.endsWith(".css", ignoreCase = true) -> "stylesheet"
            accept.contains("image/") -> "image"
            accept.contains("javascript") || url.endsWith(".js", ignoreCase = true) -> "script"
            request.requestHeaders["X-Requested-With"] != null || url.contains("/youtubei/") -> "xmlhttprequest"
            url.contains("googlevideo.com") || url.endsWith(".mp4", ignoreCase = true) ||
                url.endsWith(".m3u8", ignoreCase = true) -> "media"
            else -> "other"
        }
    }
}

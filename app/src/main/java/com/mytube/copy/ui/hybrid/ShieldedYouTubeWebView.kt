package com.mytube.copy.ui.hybrid

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.annotation.Keep
import com.mytube.copy.data.adblock.AdBlockEngine
import com.mytube.copy.data.adblock.ShieldedWebViewClient
import com.mytube.copy.data.adblock.YouTubeScriptletProvider
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.ui.account.SessionCookieUtils

/**
 * Callback bridge passed from [ShieldedYouTubeWebView] into `HybridMainScreen`.
 */
interface HybridWebViewCallbacks {
    fun onUrlChanged(url: String)
    fun onWatchVideoDetected(videoId: String, titleHint: String?, channelHint: String?)
    fun onWatchMetadata(title: String, channelName: String)
    fun onScrollDelta(scrollY: Int, dy: Int)
    fun onLoadingProgress(progress: Int)
}

/**
 * Creates and configures the single reusable shielded YouTube WebView for MyTube v3.0.0:
 * - Clean Mobile Chrome `User-Agent` (no `; wv` token) so Google Login works natively.
 * - Dark mode cookie (`PREF=f6=400`) + CSS color-scheme dark.
 * - Third-party cookies enabled via `CookieManager`.
 * - Two-layer Brave-style ad-blocker (`ShieldedWebViewClient` + `YouTubeScriptletProvider`).
 * - Redundant web header/bottom bar/upsell suppression CSS injected at page start & finish.
 * - SPA `history.pushState`/`popstate` bridge for instant Native Media3 takeover on `/watch?v=`.
 * - Scroll listener reporting vertical `dy` so Native Top & Bottom bars animate like YouTube.
 */
object ShieldedYouTubeWebViewFactory {

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    fun create(
        context: Context,
        adBlockEngine: AdBlockEngine,
        scriptletProvider: YouTubeScriptletProvider,
        preferencesManager: UserPreferencesManager,
        callbacks: HybridWebViewCallbacks,
        initialUrl: String = HybridUrlUtils.HOME_URL
    ): WebView {
        val mainHandler = Handler(Looper.getMainLooper())
        return WebView(context).apply {
            setBackgroundColor(android.graphics.Color.parseColor("#0F0F0F"))

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                mediaPlaybackRequiresUserGesture = false
                userAgentString = SessionCookieUtils.MOBILE_CHROME_USER_AGENT
            }

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)
            // Ensure YouTube mobile web renders in native dark mode (#0F0F0F)
            val existingPref = cookieManager.getCookie("https://m.youtube.com").orEmpty()
            if (!existingPref.contains("f6=400")) {
                cookieManager.setCookie("https://m.youtube.com", "PREF=f6=400&hl=en; Domain=.youtube.com; Path=/; Secure")
                cookieManager.setCookie("https://youtube.com", "PREF=f6=400&hl=en; Domain=.youtube.com; Path=/; Secure")
            }

            addJavascriptInterface(
                HybridJsBridge(
                    mainHandler = mainHandler,
                    onUrl = { url ->
                        callbacks.onUrlChanged(url)
                        val videoId = HybridUrlUtils.extractWatchVideoId(url)
                        if (videoId != null) {
                            silenceWebPlayer(this)
                            callbacks.onWatchVideoDetected(videoId, null, null)
                        } else {
                            evaluateJavascript(HybridUrlUtils.RESTORE_NON_WATCH_STYLE_JS, null)
                        }
                    },
                    onMeta = { title, channel ->
                        callbacks.onWatchMetadata(title, channel)
                    }
                ),
                "MyTubeBridge"
            )

            setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                callbacks.onScrollDelta(scrollY, scrollY - oldScrollY)
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    callbacks.onLoadingProgress(newProgress)
                }
            }

            webViewClient = object : ShieldedWebViewClient(
                adBlockEngine = adBlockEngine,
                scriptletProvider = scriptletProvider,
                preferencesManager = preferencesManager
            ) {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    view?.evaluateJavascript(HybridUrlUtils.HIDE_WEB_CHROME_CSS_JS, null)
                    view?.evaluateJavascript(HybridUrlUtils.INSTALL_HISTORY_BRIDGE_JS, null)
                    if (!url.isNullOrBlank()) {
                        callbacks.onUrlChanged(url)
                        val vid = HybridUrlUtils.extractWatchVideoId(url)
                        if (vid != null) {
                            silenceWebPlayer(view)
                            callbacks.onWatchVideoDetected(vid, null, null)
                        }
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript(HybridUrlUtils.HIDE_WEB_CHROME_CSS_JS, null)
                    view?.evaluateJavascript(HybridUrlUtils.INSTALL_HISTORY_BRIDGE_JS, null)
                    if (!url.isNullOrBlank()) {
                        callbacks.onUrlChanged(url)
                        val vid = HybridUrlUtils.extractWatchVideoId(url)
                        if (vid != null) {
                            silenceWebPlayer(view)
                            callbacks.onWatchVideoDetected(vid, null, null)
                        } else {
                            view?.evaluateJavascript(HybridUrlUtils.RESTORE_NON_WATCH_STYLE_JS, null)
                        }
                    }
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (!url.isNullOrBlank()) {
                        view?.evaluateJavascript(HybridUrlUtils.HIDE_WEB_CHROME_CSS_JS, null)
                        callbacks.onUrlChanged(url)
                        val vid = HybridUrlUtils.extractWatchVideoId(url)
                        if (vid != null) {
                            silenceWebPlayer(view)
                            callbacks.onWatchVideoDetected(vid, null, null)
                        } else {
                            view?.evaluateJavascript(HybridUrlUtils.RESTORE_NON_WATCH_STYLE_JS, null)
                        }
                    }
                }
            }

            loadUrl(initialUrl)
        }
    }

    fun silenceWebPlayer(webView: WebView?) {
        webView?.evaluateJavascript(HybridUrlUtils.SILENCE_AND_COLLAPSE_WEB_PLAYER_JS, null)
    }

    @Keep
    private class HybridJsBridge(
        private val mainHandler: Handler,
        private val onUrl: (String) -> Unit,
        private val onMeta: (String, String) -> Unit
    ) {
        @JavascriptInterface
        fun onUrlChanged(url: String?) {
            if (!url.isNullOrBlank()) {
                mainHandler.post { onUrl(url) }
            }
        }

        @JavascriptInterface
        fun onWatchMetadata(title: String?, channel: String?) {
            val cleanTitle = title?.trim().orEmpty()
            if (cleanTitle.isNotEmpty()) {
                mainHandler.post { onMeta(cleanTitle, channel?.trim().orEmpty().ifBlank { "YouTube" }) }
            }
        }
    }
}

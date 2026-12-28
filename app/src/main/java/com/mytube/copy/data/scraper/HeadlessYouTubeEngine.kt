package com.mytube.copy.data.scraper

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.FrameLayout
import com.google.gson.Gson
import com.mytube.copy.data.adblock.AdBlockEngine
import com.mytube.copy.data.adblock.ShieldedWebViewClient
import com.mytube.copy.data.adblock.YouTubeScriptletProvider
import com.mytube.copy.data.local.preferences.UserPreferencesManager
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.ui.account.SessionCookieUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

data class ExtractedPageData(
    val initialDataJson: String? = null,
    val domFallbackJson: String? = null
)

/**
 * Thread-safe, coroutine-driven headless shielded WebView engine for live YouTube extraction.
 *
 * - Attaches off-screen (`1x1 dp`, `View.INVISIBLE`) to the active Activity root when present
 *   (falling back safely to ApplicationContext so it never leaks an Activity reference).
 * - Disables network images (`blockNetworkImage = true`) for ~3x faster loads and lower RAM.
 * - Shares `CookieManager` sessions from Phase 2 login and filters every request through
 *   Phase 3's [ShieldedWebViewClient] / [AdBlockEngine] / [YouTubeScriptletProvider].
 * - Serializes requests via a [Mutex] and immediately sleeps (`about:blank` + `onPause()`)
 *   after extraction finishes so idle CPU and battery drain stay near zero.
 */
@Singleton
class HeadlessYouTubeEngine @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val adBlockEngine: AdBlockEngine,
    private val scriptletProvider: YouTubeScriptletProvider,
    private val preferencesManager: UserPreferencesManager
) {
    private val mutex = Mutex()
    private val gson = Gson()
    private var activityRef: WeakReference<Activity>? = null
    private var webView: WebView? = null

    @Volatile
    private var activeSniffer: SniffedStreamAccumulator? = null

    @Volatile
    private var activeSniffDone: CompletableDeferred<StreamData?>? = null

    @Volatile
    private var activePageLoaded: CompletableDeferred<Unit>? = null

    fun attachHost(activity: Activity) {
        activityRef = WeakReference(activity)
        val existing = webView ?: return
        activity.runOnUiThread {
            if (existing.parent == null) {
                attachToActivityRoot(activity, existing)
            }
        }
    }

    fun detachHost(activity: Activity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            val existing = webView ?: return
            activity.runOnUiThread {
                (existing.parent as? ViewGroup)?.removeView(existing)
            }
        }
    }

    suspend fun extractPageData(
        targetUrl: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): ExtractedPageData = mutex.withLock {
        val loaded = CompletableDeferred<Unit>()
        activePageLoaded = loaded

        try {
            wakeAndLoad(targetUrl)
            withTimeoutOrNull(timeoutMs) {
                loaded.await()
                // Allow a brief settle tick for ytInitialData or m.youtube.com SPA cards to populate.
                delay(450)
            }

            val initialDataJson = evaluateJsString(EXTRACT_INITIAL_DATA_JS)
            val domFallbackJson = if (initialDataJson.isNullOrBlank() || initialDataJson == "null") {
                evaluateJsString(EXTRACT_DOM_VIDEOS_JS)
            } else {
                null
            }
            ExtractedPageData(
                initialDataJson = initialDataJson?.takeUnless { it == "null" || it.isBlank() },
                domFallbackJson = domFallbackJson?.takeUnless { it == "null" || it.isBlank() }
            )
        } finally {
            activePageLoaded = null
            sleepWebView()
        }
    }

    suspend fun sniffVideoStream(
        videoId: String,
        timeoutMs: Long = STREAM_TIMEOUT_MS
    ): StreamData? = mutex.withLock {
        val accumulator = SniffedStreamAccumulator(videoId)
        val completed = CompletableDeferred<StreamData?>()
        activeSniffer = accumulator
        activeSniffDone = completed

        val watchUrl = "https://m.youtube.com/watch?v=$videoId"
        try {
            wakeAndLoad(watchUrl)

            // Wait up to timeoutMs for a complete HD video+audio pair, accepting muxed fallback near timeout.
            val stream = withTimeoutOrNull(timeoutMs) {
                // Poll softly while also allowing immediate completion when HD pair arrives.
                var elapsed = 0L
                val step = 150L
                while (elapsed < timeoutMs) {
                    if (accumulator.hasCompleteHdPair()) {
                        return@withTimeoutOrNull accumulator.buildStreamData()
                    }
                    // After 4.5s, return muxed fallback if available for instant start.
                    if (elapsed >= 4_500L && accumulator.hasPlayableFallback()) {
                        return@withTimeoutOrNull accumulator.buildStreamData()
                    }
                    // Gently trigger video play inside hidden WebView so googlevideo requests fire.
                    if (elapsed == 1_200L || elapsed == 2_800L) {
                        withContext(Dispatchers.Main) {
                            webView?.evaluateJavascript(AUTO_TRIGGER_PLAY_JS, null)
                        }
                    }
                    delay(step)
                    elapsed += step
                }
                accumulator.buildStreamData()
            } ?: accumulator.buildStreamData()

            stream
        } finally {
            activeSniffer = null
            activeSniffDone = null
            sleepWebView()
        }
    }

    private suspend fun wakeAndLoad(url: String) = withContext(Dispatchers.Main) {
        val wv = ensureWebView()
        wv.resumeTimers()
        wv.onResume()
        wv.loadUrl(url)
    }

    private suspend fun sleepWebView() = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext
        runCatching {
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.onPause()
            wv.pauseTimers()
        }
    }

    private suspend fun evaluateJsString(script: String): String? = withContext(Dispatchers.Main) {
        val wv = webView ?: return@withContext null
        val result = CompletableDeferred<String?>()
        wv.evaluateJavascript(script) { raw ->
            if (raw.isNullOrBlank() || raw == "null") {
                result.complete(null)
            } else {
                val decoded = runCatching { gson.fromJson(raw, String::class.java) }
                    .getOrDefault(raw)
                result.complete(decoded)
            }
        }
        withTimeoutOrNull(3_000L) { result.await() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView {
        webView?.let { return it }

        val hostActivity = activityRef?.get()
        val creationContext = hostActivity ?: appContext
        val created = WebView(creationContext).apply {
            visibility = View.INVISIBLE
            layoutParams = FrameLayout.LayoutParams(1, 1)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                blockNetworkImage = true
                loadsImagesAutomatically = false
                mediaPlaybackRequiresUserGesture = false
                userAgentString = SessionCookieUtils.MOBILE_CHROME_USER_AGENT
            }

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            webViewClient = object : ShieldedWebViewClient(
                adBlockEngine = adBlockEngine,
                scriptletProvider = scriptletProvider,
                preferencesManager = preferencesManager
            ) {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url != null && url != "about:blank") {
                        activePageLoaded?.complete(Unit)
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val targetUrl = request?.url?.toString()
                    if (targetUrl != null && StreamSniffer.isGooglevideoPlaybackUrl(targetUrl)) {
                        // First let ShieldedWebViewClient block ad-tagged googlevideo requests (e.g. ctier=/oad=).
                        val blocked = super.shouldInterceptRequest(view, request)
                        if (blocked != null) return blocked

                        val sniffer = activeSniffer
                        if (sniffer != null) {
                            val headers = buildMap<String, String> {
                                request.requestHeaders["User-Agent"]?.let { put("User-Agent", it) }
                                    ?: put("User-Agent", SessionCookieUtils.MOBILE_CHROME_USER_AGENT)
                                put("Referer", request.requestHeaders["Referer"] ?: "https://m.youtube.com/")
                                val cookie = runCatching {
                                    CookieManager.getInstance().getCookie("https://m.youtube.com")
                                        ?: CookieManager.getInstance().getCookie("https://youtube.com")
                                }.getOrNull()
                                if (!cookie.isNullOrBlank()) {
                                    put("Cookie", cookie)
                                }
                            }
                            sniffer.onCandidateUrl(targetUrl, headers)
                            if (sniffer.hasCompleteHdPair()) {
                                activeSniffDone?.complete(sniffer.buildStreamData())
                            }
                        }
                        return null
                    }
                    return super.shouldInterceptRequest(view, request)
                }
            }
        }

        if (hostActivity != null) {
            attachToActivityRoot(hostActivity, created)
        }
        webView = created
        return created
    }

    private fun attachToActivityRoot(activity: Activity, view: WebView) {
        val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (view.parent == null) {
            root.addView(view, FrameLayout.LayoutParams(1, 1))
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 10_000L
        const val STREAM_TIMEOUT_MS = 10_000L

        private const val EXTRACT_INITIAL_DATA_JS = """
            (function() {
                try {
                    if (window.ytInitialData) {
                        return JSON.stringify(window.ytInitialData);
                    }
                    const scripts = document.querySelectorAll('script');
                    for (const s of scripts) {
                        const text = s.textContent || '';
                        const marker = 'var ytInitialData = ';
                        const idx = text.indexOf(marker);
                        if (idx >= 0) {
                            const start = idx + marker.length;
                            const end = text.indexOf(';</script>', start);
                            const slice = end >= 0 ? text.substring(start, end) : text.substring(start);
                            const semi = slice.indexOf('};');
                            return semi >= 0 ? slice.substring(0, semi + 1) : slice;
                        }
                    }
                } catch (_) {}
                return null;
            })();
        """

        private const val EXTRACT_DOM_VIDEOS_JS = """
            (function() {
                try {
                    const cards = document.querySelectorAll(
                        'ytm-video-with-context-renderer, ytm-compact-video-renderer, ytd-video-renderer'
                    );
                    const out = [];
                    for (const card of cards) {
                        const link = card.querySelector('a[href*="/watch?v="]');
                        if (!link) continue;
                        const href = link.getAttribute('href') || '';
                        const match = href.match(/[?&]v=([a-zA-Z0-9_-]{8,16})/);
                        if (!match) continue;
                        const id = match[1];
                        const titleEl = card.querySelector('h3, h4, #video-title, .media-item-headline');
                        const channelEl = card.querySelector('.YtmBadgeAndBylineRendererItemByline, ytd-channel-name a');
                        const timeEl = card.querySelector('.thumbnail-overlay-badge-shape, ytd-thumbnail-overlay-time-status-renderer');
                        const title = titleEl ? (titleEl.textContent || '').trim() : '';
                        if (!title) continue;
                        out.push({
                            id: id,
                            title: title,
                            thumbnailUrl: 'https://i.ytimg.com/vi/' + id + '/hq720.jpg',
                            duration: timeEl ? (timeEl.textContent || '').trim() : '',
                            channelName: channelEl ? (channelEl.textContent || '').trim() : 'YouTube Creator'
                        });
                        if (out.length >= 25) break;
                    }
                    return JSON.stringify(out);
                } catch (_) {
                    return null;
                }
            })();
        """

        private const val AUTO_TRIGGER_PLAY_JS = """
            (function() {
                try {
                    const video = document.querySelector('video');
                    if (video) {
                        video.muted = true;
                        video.play().catch(function(){});
                    }
                    const playBtn = document.querySelector('.ytp-large-play-button, button[aria-label*="Play"]');
                    if (playBtn) playBtn.click();
                } catch (_) {}
            })();
        """
    }
}

package com.mytube.copy.ui.hybrid

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

enum class HybridTab(val url: String, val label: String) {
    HOME("https://m.youtube.com/", "Home"),
    SUBSCRIPTIONS("https://m.youtube.com/feed/subscriptions", "Subscriptions"),
    LIBRARY("https://m.youtube.com/feed/library", "You")
}

/**
 * Pure JVM-testable URL classification, scroll-chrome state logic, and JS snippet constants
 * powering MyTube v3.0.0's Hybrid Native Chrome + Shielded Mobile YouTube WebView shell.
 */
object HybridUrlUtils {

    const val HOME_URL = "https://m.youtube.com/"
    const val SUBSCRIPTIONS_URL = "https://m.youtube.com/feed/subscriptions"
    const val LIBRARY_URL = "https://m.youtube.com/feed/library"

    fun buildWatchUrl(videoId: String): String = "https://m.youtube.com/watch?v=${videoId.trim()}"

    fun buildSearchUrl(query: String): String {
        val encoded = runCatching { URLEncoder.encode(query.trim(), "UTF-8") }
            .getOrDefault(query.trim().replace(" ", "+"))
        return "https://m.youtube.com/results?search_query=$encoded"
    }

    fun isYouTubeUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { URI(url).host?.lowercase(Locale.US) }.getOrNull() ?: return false
        return host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be"
    }

    fun extractWatchVideoId(url: String?): String? {
        if (url.isNullOrBlank() || !isYouTubeUrl(url)) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        if (host == "youtu.be") {
            return uri.path?.trim('/')?.takeIf { it.length in 8..16 }
        }
        val path = uri.path.orEmpty()
        if (path.startsWith("/shorts/")) {
            return path.removePrefix("/shorts/").substringBefore('/').substringBefore('?')
                .takeIf { it.length in 8..16 }
        }
        if (!path.startsWith("/watch")) return null
        val query = uri.rawQuery.orEmpty()
        for (pair in query.split('&')) {
            val eq = pair.indexOf('=')
            val key = (if (eq >= 0) pair.substring(0, eq) else pair).lowercase(Locale.US)
            if (key == "v") {
                val rawVal = if (eq >= 0) pair.substring(eq + 1) else ""
                val decoded = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal)
                return decoded.takeIf { it.length in 8..16 }
            }
        }
        return null
    }

    fun classifyTab(url: String?): HybridTab {
        if (url.isNullOrBlank()) return HybridTab.HOME
        val path = runCatching { URI(url).path?.lowercase(Locale.US).orEmpty() }.getOrDefault("")
        return when {
            path.startsWith("/feed/subscriptions") -> HybridTab.SUBSCRIPTIONS
            path.startsWith("/feed/library") ||
                path.startsWith("/feed/you") ||
                path.startsWith("/feed/history") ||
                path.startsWith("/playlist") -> HybridTab.LIBRARY
            else -> HybridTab.HOME
        }
    }

    /**
     * Returns the next bar visibility state given scroll `dy` (scrollY - oldScrollY),
     * current `scrollY`, threshold in px (`12dp`), and current visibility.
     */
    fun computeChromeVisibility(
        scrollY: Int,
        dy: Int,
        thresholdPx: Int,
        currentlyVisible: Boolean
    ): Boolean {
        if (scrollY <= 0) return true
        if (dy > thresholdPx) return false
        if (dy < -thresholdPx) return true
        return currentlyVisible
    }

    /**
     * Hides redundant mobile YouTube web header, bottom pivot bar, and app upsell banners
     * so ONLY MyTube's Native Top & Bottom bars render.
     */
    const val HIDE_WEB_CHROME_CSS_JS = """
        (function() {
            try {
                const STYLE_ID = 'mytube-v3-hide-chrome-style';
                const css = `
                    ytm-mobile-topbar-renderer,
                    #header-bar,
                    ytm-pivot-bar-renderer,
                    ytm-promoted-sparkles-web-renderer,
                    ytm-promoted-video-renderer,
                    ytm-mealbar-promo-renderer,
                    ytm-app-banner-renderer,
                    .upsell-dialog,
                    .smart-app-banner,
                    .open-in-app-button,
                    ytm-companion-ad-renderer,
                    ytm-action-companion-ad-renderer,
                    ytm-in-feed-ad-layout-renderer,
                    ytm-ad-slot-renderer {
                        display: none !important;
                        height: 0 !important;
                        min-height: 0 !important;
                        max-height: 0 !important;
                        overflow: hidden !important;
                        visibility: hidden !important;
                        pointer-events: none !important;
                    }
                    ytm-app {
                        padding-top: 0 !important;
                        padding-bottom: 0 !important;
                    }
                    html, body {
                        background-color: #0F0F0F !important;
                        color-scheme: dark !important;
                    }
                `;
                let style = document.getElementById(STYLE_ID);
                if (!style) {
                    const root = document.head || document.documentElement;
                    if (root) {
                        style = document.createElement('style');
                        style.id = STYLE_ID;
                        style.textContent = css;
                        root.appendChild(style);
                    }
                }
            } catch (_) {}
        })();
    """

    /**
     * Hooks SPA history navigation (`pushState`, `replaceState`, `popstate`) so clicking
     * any video card inside YouTube mobile web immediately triggers Native Media3 takeover.
     */
    const val INSTALL_HISTORY_BRIDGE_JS = """
        (function() {
            try {
                if (window.__mytubeV3BridgeInstalled) return;
                window.__mytubeV3BridgeInstalled = true;
                function notify(url) {
                    try {
                        if (window.MyTubeBridge && typeof window.MyTubeBridge.onUrlChanged === 'function') {
                            window.MyTubeBridge.onUrlChanged(String(url || location.href));
                        }
                    } catch (_) {}
                }
                const origPush = history.pushState;
                history.pushState = function() {
                    const r = origPush.apply(this, arguments);
                    setTimeout(function() { notify(location.href); }, 0);
                    return r;
                };
                const origReplace = history.replaceState;
                history.replaceState = function() {
                    const r = origReplace.apply(this, arguments);
                    setTimeout(function() { notify(location.href); }, 0);
                    return r;
                };
                window.addEventListener('popstate', function() { notify(location.href); });
                window.addEventListener('yt-navigate-finish', function() { notify(location.href); });
            } catch (_) {}
        })();
    """

    /**
     * Mutes, pauses, and collapses any web `<video>` player inside the WebView while keeping
     * Likes, Subscribe, Comments, and infinite Related Videos fully visible underneath.
     */
    const val SILENCE_AND_COLLAPSE_WEB_PLAYER_JS = """
        (function() {
            try {
                document.querySelectorAll('video').forEach(function(v) {
                    try {
                        v.pause();
                        v.muted = true;
                        v.volume = 0;
                    } catch (_) {}
                });
                const STYLE_ID = 'mytube-v3-collapse-player-style';
                if (!document.getElementById(STYLE_ID)) {
                    const root = document.head || document.documentElement;
                    if (root) {
                        const style = document.createElement('style');
                        style.id = STYLE_ID;
                        style.textContent = `
                            #player-container-id,
                            .player-container,
                            ytm-player-container,
                            .html5-video-player,
                            #movie_player,
                            video.video-stream {
                                display: none !important;
                                height: 0 !important;
                                max-height: 0 !important;
                                overflow: hidden !important;
                                visibility: hidden !important;
                            }
                            .page-container,
                            ytm-watch {
                                padding-top: 0 !important;
                                margin-top: 0 !important;
                            }
                        `;
                        root.appendChild(style);
                    }
                }
                const titleEl = document.querySelector('h2.slim-video-information-title, .slim-video-metadata-title, h1');
                const chEl = document.querySelector('.slim-owner-channel-name, ytm-slim-owner-renderer .subhead, .media-channel');
                const title = titleEl ? (titleEl.textContent || '').trim() : (document.title || '').replace(' - YouTube', '').trim();
                const channel = chEl ? (chEl.textContent || '').trim() : 'YouTube';
                if (window.MyTubeBridge && typeof window.MyTubeBridge.onWatchMetadata === 'function' && title) {
                    window.MyTubeBridge.onWatchMetadata(title, channel);
                }
            } catch (_) {}
        })();
    """

    /**
     * Restores layout when exiting watch mode back to feed/search.
     */
    const val RESTORE_NON_WATCH_STYLE_JS = """
        (function() {
            try {
                const s = document.getElementById('mytube-v3-collapse-player-style');
                if (s && s.parentNode) s.parentNode.removeChild(s);
                document.querySelectorAll('video').forEach(function(v) {
                    try { v.pause(); v.muted = true; } catch (_) {}
                });
            } catch (_) {}
        })();
    """
}

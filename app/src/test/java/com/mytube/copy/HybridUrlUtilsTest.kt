package com.mytube.copy

import com.mytube.copy.ui.hybrid.HybridTab
import com.mytube.copy.ui.hybrid.HybridUrlUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridUrlUtilsTest {

    @Test
    fun extractWatchVideoId_handlesMobileDesktopShortAndShortsUrls() {
        assertEquals("dQw4w9WgXcQ", HybridUrlUtils.extractWatchVideoId("https://m.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", HybridUrlUtils.extractWatchVideoId("https://www.youtube.com/watch?list=PL123&v=dQw4w9WgXcQ&t=42"))
        assertEquals("dQw4w9WgXcQ", HybridUrlUtils.extractWatchVideoId("https://youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", HybridUrlUtils.extractWatchVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("AbCdEf12345", HybridUrlUtils.extractWatchVideoId("https://m.youtube.com/shorts/AbCdEf12345?feature=share"))
        assertNull(HybridUrlUtils.extractWatchVideoId("https://m.youtube.com/"))
        assertNull(HybridUrlUtils.extractWatchVideoId("https://m.youtube.com/results?search_query=lofi"))
        assertNull(HybridUrlUtils.extractWatchVideoId("https://example.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun classifyTab_mapsYouTubeFeedsAccurately() {
        assertEquals(HybridTab.HOME, HybridUrlUtils.classifyTab("https://m.youtube.com/"))
        assertEquals(HybridTab.HOME, HybridUrlUtils.classifyTab("https://m.youtube.com/results?search_query=compose"))
        assertEquals(HybridTab.SUBSCRIPTIONS, HybridUrlUtils.classifyTab("https://m.youtube.com/feed/subscriptions"))
        assertEquals(HybridTab.LIBRARY, HybridUrlUtils.classifyTab("https://m.youtube.com/feed/library"))
        assertEquals(HybridTab.LIBRARY, HybridUrlUtils.classifyTab("https://m.youtube.com/feed/you"))
        assertEquals(HybridTab.LIBRARY, HybridUrlUtils.classifyTab("https://m.youtube.com/feed/history"))
        assertEquals(HybridTab.LIBRARY, HybridUrlUtils.classifyTab("https://m.youtube.com/playlist?list=WL"))
    }

    @Test
    fun buildSearchUrl_andWatchUrl_encodeCleanly() {
        assertEquals(
            "https://m.youtube.com/results?search_query=lofi+hip+hop",
            HybridUrlUtils.buildSearchUrl("  lofi hip hop  ")
        )
        assertEquals(
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            HybridUrlUtils.buildWatchUrl(" dQw4w9WgXcQ ")
        )
        assertTrue(HybridUrlUtils.isYouTubeUrl("https://m.youtube.com/"))
        assertTrue(HybridUrlUtils.isYouTubeUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertFalse(HybridUrlUtils.isYouTubeUrl("https://notyoutube.com/"))
    }

    @Test
    fun computeChromeVisibility_followsScrollThresholdAndTopRule() {
        // Always visible at top of feed
        assertTrue(HybridUrlUtils.computeChromeVisibility(scrollY = 0, dy = 120, thresholdPx = 36, currentlyVisible = false))
        // Scroll down past threshold hides bars
        assertFalse(HybridUrlUtils.computeChromeVisibility(scrollY = 400, dy = 48, thresholdPx = 36, currentlyVisible = true))
        // Scroll up past threshold reveals bars
        assertTrue(HybridUrlUtils.computeChromeVisibility(scrollY = 400, dy = -48, thresholdPx = 36, currentlyVisible = false))
        // Small jitter preserves current visibility
        assertTrue(HybridUrlUtils.computeChromeVisibility(scrollY = 400, dy = 12, thresholdPx = 36, currentlyVisible = true))
        assertFalse(HybridUrlUtils.computeChromeVisibility(scrollY = 400, dy = -12, thresholdPx = 36, currentlyVisible = false))
    }

    @Test
    fun injectedScripts_containRequiredSelectorsAndPlayerSilenceGuards() {
        assertTrue(HybridUrlUtils.HIDE_WEB_CHROME_CSS_JS.contains("ytm-mobile-topbar-renderer"))
        assertTrue(HybridUrlUtils.HIDE_WEB_CHROME_CSS_JS.contains("ytm-pivot-bar-renderer"))
        assertTrue(HybridUrlUtils.HIDE_WEB_CHROME_CSS_JS.contains("ytm-mealbar-promo-renderer"))
        assertTrue(HybridUrlUtils.HIDE_WEB_CHROME_CSS_JS.contains("ytm-promoted-sparkles-web-renderer"))
        assertTrue(HybridUrlUtils.INSTALL_HISTORY_BRIDGE_JS.contains("pushState"))
        assertTrue(HybridUrlUtils.INSTALL_HISTORY_BRIDGE_JS.contains("popstate"))
        assertTrue(HybridUrlUtils.SILENCE_AND_COLLAPSE_WEB_PLAYER_JS.contains("v.pause()"))
        assertTrue(HybridUrlUtils.SILENCE_AND_COLLAPSE_WEB_PLAYER_JS.contains("v.muted = true"))
        assertTrue(HybridUrlUtils.RESTORE_NON_WATCH_STYLE_JS.contains("mytube-v3-collapse-player-style"))
    }
}

package com.mytube.copy

import com.mytube.copy.data.adblock.BraveStyleAdBlockEngine
import com.mytube.copy.data.adblock.FilterRepository
import com.mytube.copy.data.adblock.YouTubeScriptletProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BraveStyleAdBlockEngineTest {

    private val baselineRules = """
        ! Comment line should be ignored
        [Adblock Plus 2.0]

        ||doubleclick.net^
        ||googleadservices.com^
        ||googlesyndication.com^
        /pagead/
        /api/stats/ads
        ad_type=
        oad=
        ctier=
        &adformat=
        ptracking
        ||blocked-example.com^${'$'}third-party
        @@||partner.doubleclick.net^
        @@||youtube.com/videoplayback^
        youtube.com##.ytp-ad-module
        youtube.com##+js(json-prune, adPlacements)
        invalid###broken
        /^(raw-regex-skipped)$/
    """.trimIndent()

    @Test
    fun `blocks ad domains, subdomains, and youtube ad endpoints`() {
        val engine = BraveStyleAdBlockEngine()
        val loaded = engine.loadRulesFromText(baselineRules)
        assertTrue("Expected positive compiled rule count", loaded >= 12)

        val doubleClick = engine.shouldBlockRequest(
            url = "https://pubads.g.doubleclick.net/gampad/ads?sz=640x480",
            pageUrl = "https://m.youtube.com/watch?v=abc"
        )
        assertTrue(doubleClick.shouldBlock)
        assertNotNull(doubleClick.matchedRule)

        val syndication = engine.shouldBlockRequest(
            url = "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            pageUrl = "https://www.youtube.com/"
        )
        assertTrue(syndication.shouldBlock)

        val pageAd = engine.shouldBlockRequest(
            url = "https://www.youtube.com/pagead/interaction/?ai=123",
            pageUrl = "https://www.youtube.com/watch?v=xyz"
        )
        assertTrue(pageAd.shouldBlock)

        val statsAds = engine.shouldBlockRequest(
            url = "https://www.youtube.com/api/stats/ads?ns=yt&ver=2",
            pageUrl = "https://www.youtube.com/watch?v=xyz"
        )
        assertTrue(statsAds.shouldBlock)

        val adParam = engine.shouldBlockRequest(
            url = "https://rr1---sn-cvh76nll.googlevideo.com/videoplayback?expire=999&ctier=L&oad=1",
            pageUrl = "https://www.youtube.com/watch?v=xyz"
        )
        assertTrue(adParam.shouldBlock)

        assertEquals(5L, engine.totalBlockedInSession)
    }

    @Test
    fun `allows legitimate googlevideo stream urls without ad params`() {
        val engine = BraveStyleAdBlockEngine()
        engine.loadRulesFromText(baselineRules)

        val streamUrl =
            "https://rr2---sn-4g5e6nzz.googlevideo.com/videoplayback?expire=1767000000&itag=137&mime=video%2Fmp4&ratebypass=yes"
        val decision = engine.shouldBlockRequest(
            url = streamUrl,
            pageUrl = "https://m.youtube.com/watch?v=123",
            resourceType = "media"
        )
        assertFalse("Legitimate video stream must never be blocked", decision.shouldBlock)
        assertEquals(0L, engine.totalBlockedInSession)
    }

    @Test
    fun `whitelist rules override matching block rules`() {
        val engine = BraveStyleAdBlockEngine()
        engine.loadRulesFromText(baselineRules)

        val whitelistedSubdomain = engine.shouldBlockRequest(
            url = "https://partner.doubleclick.net/allowed/resource.js",
            pageUrl = "https://www.youtube.com/"
        )
        assertFalse(whitelistedSubdomain.shouldBlock)
        assertEquals("whitelist", whitelistedSubdomain.reason)

        val whitelistedPlayback = engine.shouldBlockRequest(
            url = "https://www.youtube.com/videoplayback?itag=18&ad_type=none",
            pageUrl = "https://www.youtube.com/watch?v=123"
        )
        assertFalse(whitelistedPlayback.shouldBlock)
        assertEquals("whitelist", whitelistedPlayback.reason)
    }

    @Test
    fun `handles third-party option and disabled toggle cleanly`() {
        val engine = BraveStyleAdBlockEngine()
        engine.loadRulesFromText(baselineRules)

        // First-party request should NOT match $third-party rule
        val firstParty = engine.shouldBlockRequest(
            url = "https://cdn.blocked-example.com/app.js",
            pageUrl = "https://blocked-example.com/home"
        )
        assertFalse(firstParty.shouldBlock)

        // Third-party request SHOULD match $third-party rule
        val thirdParty = engine.shouldBlockRequest(
            url = "https://cdn.blocked-example.com/track.js",
            pageUrl = "https://www.youtube.com/watch?v=abc"
        )
        assertTrue(thirdParty.shouldBlock)

        // Disabled engine lets everything pass
        engine.isEnabled = false
        val disabled = engine.shouldBlockRequest(
            url = "https://doubleclick.net/ad.js",
            pageUrl = "https://www.youtube.com/"
        )
        assertFalse(disabled.shouldBlock)
    }

    @Test
    fun `parser ignores comments, empty lines, cosmetic, and malformed rules safely`() {
        val engine = BraveStyleAdBlockEngine()
        val noisy = """
            ! Header comment
            [Adblock Plus 2.0]
            
               
            example.com##.banner
            example.com#@#.allowed
            youtube.com##+js(set, yt.config_.openPopupConfig, noopFunc)
            @@
            ||
            ||invalid
            *
            ||a^
            ||valid-ad-host.net^
        """.trimIndent()

        val count = engine.loadRulesFromText(noisy)
        assertEquals(1, count)
        assertTrue(engine.shouldBlockRequest("https://sub.valid-ad-host.net/banner.js").shouldBlock)
    }

    @Test
    fun `filter payload validator rejects html pages and accepts valid lists`() {
        assertFalse(FilterRepository.isValidFilterPayload("<!DOCTYPE html><html><body>Error</body></html>", 1))
        assertFalse(FilterRepository.isValidFilterPayload("! only comments\n! nothing else", 1))
        assertFalse(FilterRepository.isValidFilterPayload("||a.com^\n||b.com^", 5))
        assertTrue(FilterRepository.isValidFilterPayload("! valid\n||a.com^\n||b.com^\n||c.com^", 3))
    }

    @Test
    fun `default youtube scriptlet prunes ad json keys and hooks player endpoint`() {
        val js = YouTubeScriptletProvider.DEFAULT_YOUTUBE_ANTI_AD_JS
        assertTrue(js.contains("adPlacements"))
        assertTrue(js.contains("playerAds"))
        assertTrue(js.contains("adSlots"))
        assertTrue(js.contains("instreamVideoAdRenderer"))
        assertTrue(js.contains("/youtubei/v1/player"))
        assertTrue(js.contains("ytInitialPlayerResponse"))
        assertTrue(js.contains("ytp-ad-skip-button"))
    }
}

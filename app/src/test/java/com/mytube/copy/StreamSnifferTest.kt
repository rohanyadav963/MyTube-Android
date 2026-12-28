package com.mytube.copy

import com.mytube.copy.data.scraper.SniffedStreamAccumulator
import com.mytube.copy.data.scraper.StreamKind
import com.mytube.copy.data.scraper.StreamSniffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSnifferTest {

    @Test
    fun `strips range rn and rbuf params while preserving signature params`() {
        val raw =
            "https://rr2---sn-4g5e6nzz.googlevideo.com/videoplayback?expire=1767000000&itag=137&range=0-65535&rn=4&rbuf=0&mime=video%2Fmp4&sig=ABC123"
        val stripped = StreamSniffer.stripRangeParams(raw)

        assertFalse(stripped.contains("range="))
        assertFalse(stripped.contains("rn="))
        assertFalse(stripped.contains("rbuf="))
        assertTrue(stripped.contains("expire=1767000000"))
        assertTrue(stripped.contains("itag=137"))
        assertTrue(stripped.contains("sig=ABC123"))
    }

    @Test
    fun `identifies googlevideo playback urls and stream kinds accurately`() {
        val videoOnly =
            "https://rr1---sn.googlevideo.com/videoplayback?itag=137&mime=video%2Fmp4&range=0-100"
        val audioOnly =
            "https://rr1---sn.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4&range=0-100"
        val muxed =
            "https://rr1---sn.googlevideo.com/videoplayback?itag=18&mime=video%2Fmp4"
        val unrelated = "https://www.youtube.com/watch?v=abc"

        assertTrue(StreamSniffer.isGooglevideoPlaybackUrl(videoOnly))
        assertTrue(StreamSniffer.isGooglevideoPlaybackUrl(audioOnly))
        assertFalse(StreamSniffer.isGooglevideoPlaybackUrl(unrelated))

        assertEquals(StreamKind.VIDEO_ONLY, StreamSniffer.detectStreamKind(videoOnly))
        assertEquals(StreamKind.AUDIO_ONLY, StreamSniffer.detectStreamKind(audioOnly))
        assertEquals(StreamKind.MUXED, StreamSniffer.detectStreamKind(muxed))
    }

    @Test
    fun `accumulator upgrades muxed fallback to separate best HD video and audio pair`() {
        val accumulator = SniffedStreamAccumulator("vid_hd")
        val headers = mapOf(
            "User-Agent" to "Mozilla/5.0",
            "Referer" to "https://m.youtube.com/",
            "Cookie" to "SID=test"
        )

        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=18&mime=video%2Fmp4&range=0-100",
            headers
        )
        assertTrue(accumulator.hasPlayableFallback())
        assertFalse(accumulator.hasCompleteHdPair())

        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=136&mime=video%2Fmp4&range=0-100",
            headers
        )
        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=137&mime=video%2Fmp4&range=0-200",
            headers
        )
        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4&range=0-100",
            headers
        )
        assertTrue(accumulator.hasCompleteHdPair())

        val stream = accumulator.buildStreamData()
        assertNotNull(stream)
        assertTrue(stream!!.videoUrl.contains("itag=137"))
        assertFalse(stream.videoUrl.contains("range="))
        assertTrue(stream.audioUrl!!.contains("itag=140"))
        assertEquals("https://m.youtube.com/", stream.requestHeaders["Referer"])
    }

    @Test
    fun `accumulator returns muxed fallback when only muxed stream arrived`() {
        val accumulator = SniffedStreamAccumulator("vid_mux")
        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=22&mime=video%2Fmp4",
            emptyMap()
        )
        val stream = accumulator.buildStreamData()
        assertNotNull(stream)
        assertNull(stream!!.audioUrl)
        assertTrue(stream.videoUrl.contains("itag=22"))
    }

    @Test
    fun `prefers H264 AVC1 MP4 and AAC MP4 over AV1 VP9 and Opus WebM`() {
        val accumulator = SniffedStreamAccumulator("vid_codec")
        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=399&mime=video%2Fmp4&range=0-100",
            emptyMap()
        )
        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=248&mime=video%2Fwebm&range=0-100",
            emptyMap()
        )
        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=137&mime=video%2Fmp4&range=0-100",
            emptyMap()
        )
        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=251&mime=audio%2Fwebm&range=0-100",
            emptyMap()
        )
        accumulator.onCandidateUrl(
            "https://rr1---sn.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4&range=0-100",
            emptyMap()
        )

        assertTrue(accumulator.hasMp4HdPair())
        val stream = accumulator.buildStreamData()
        assertNotNull(stream)
        assertTrue("Expected AVC1 itag=137, got ${stream!!.videoUrl}", stream.videoUrl.contains("itag=137"))
        assertTrue("Expected AAC itag=140, got ${stream.audioUrl}", stream.audioUrl!!.contains("itag=140"))
    }
}

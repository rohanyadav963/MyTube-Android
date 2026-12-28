package com.mytube.copy

import com.mytube.copy.data.scraper.YouTubeJsonParser
import com.mytube.copy.domain.model.FeedCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeJsonParserTest {

    @Test
    fun `parses desktop videoRenderer and mobile videoWithContextRenderer cleanly`() {
        val sampleJson = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "videoRenderer": {
                        "videoId": "dQw4w9WgXcQ",
                        "title": { "runs": [ { "text": "Android Media3 Deep Dive" } ] },
                        "lengthText": { "simpleText": "12:45" },
                        "viewCountText": { "simpleText": "420K views" },
                        "publishedTimeText": { "simpleText": "2 days ago" },
                        "ownerText": {
                          "runs": [
                            {
                              "text": "Android Lab",
                              "navigationEndpoint": {
                                "browseEndpoint": { "browseId": "UC_ANDROID_LAB" }
                              }
                            }
                          ]
                        }
                      }
                    },
                    {
                      "videoWithContextRenderer": {
                        "videoId": "LIVE9876543",
                        "headline": { "runs": [ { "text": "24/7 Lofi Stream" } ] },
                        "shortViewCountText": { "runs": [ { "text": "18K watching" } ] },
                        "shortBylineText": { "runs": [ { "text": "Chill Radio" } ] },
                        "thumbnailOverlays": [
                          {
                            "thumbnailOverlayTimeStatusRenderer": {
                              "style": "LIVE",
                              "text": { "simpleText": "LIVE" }
                            }
                          }
                        ]
                      }
                    },
                    {
                      "videoRenderer": {
                        "videoId": "dQw4w9WgXcQ",
                        "title": { "runs": [ { "text": "Duplicate Entry Should Dedupe" } ] }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val videos = YouTubeJsonParser.parseVideosFromInitialData(sampleJson, FeedCategory.TECH)
        assertEquals(2, videos.size)

        val first = videos[0]
        assertEquals("dQw4w9WgXcQ", first.id)
        assertEquals("Android Media3 Deep Dive", first.title)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg", first.thumbnailUrl)
        assertEquals("12:45", first.duration)
        assertEquals(765_000L, first.durationMs)
        assertEquals("Android Lab", first.channelName)
        assertEquals("UC_ANDROID_LAB", first.channelId)
        assertFalse(first.isLive)

        val second = videos[1]
        assertEquals("LIVE9876543", second.id)
        assertTrue(second.isLive)
        assertEquals("LIVE", second.duration)
        assertEquals("Chill Radio", second.channelName)
    }

    @Test
    fun `parses simplified DOM fallback json and handles malformed input safely`() {
        val domJson = """
            [
              {
                "id": "abc123def45",
                "title": "Compose Gestures",
                "duration": "1:02:03",
                "channelName": "UI Studio"
              }
            ]
        """.trimIndent()
        val parsed = YouTubeJsonParser.parseVideosFromInitialData(domJson)
        assertEquals(1, parsed.size)
        assertEquals(3_723_000L, parsed.first().durationMs)
        assertEquals("https://i.ytimg.com/vi/abc123def45/hq720.jpg", parsed.first().thumbnailUrl)

        assertTrue(YouTubeJsonParser.parseVideosFromInitialData("{broken json").isEmpty())
        assertTrue(YouTubeJsonParser.parseVideosFromInitialData(null).isEmpty())
        assertTrue(YouTubeJsonParser.parseVideosFromInitialData("   ").isEmpty())
    }

    @Test
    fun `parses comments from watch page json`() {
        val json = """
            {
              "commentRenderer": {
                "commentId": "Ugx123",
                "authorText": { "simpleText": "@viewer" },
                "contentText": { "runs": [ { "text": "Zero ads, super fast!" } ] },
                "publishedTimeText": { "runs": [ { "text": "3 hours ago" } ] },
                "voteCount": { "simpleText": "124" }
              }
            }
        """.trimIndent()

        val comments = YouTubeJsonParser.parseCommentsFromInitialData(json)
        assertEquals(1, comments.size)
        assertEquals("@viewer", comments.first().authorName)
        assertEquals("Zero ads, super fast!", comments.first().text)
        assertEquals(124, comments.first().likeCount)
    }
}

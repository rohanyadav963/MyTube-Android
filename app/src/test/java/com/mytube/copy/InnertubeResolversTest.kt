package com.mytube.copy

import com.mytube.copy.data.adblock.BraveStyleAdBlockEngine
import com.mytube.copy.data.scraper.InnertubeNextResolver
import com.mytube.copy.data.scraper.InnertubeStreamResolver
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnertubeResolversTest {

    private val streamResolver = InnertubeStreamResolver(OkHttpClient())
    private val nextResolver = InnertubeNextResolver(OkHttpClient(), BraveStyleAdBlockEngine())

    @Test
    fun `ANDROID_VR parser strips ads and picks H264 1080p plus AAC 140 with muxed fallback`() {
        val raw = """
            {
              "playabilityStatus": { "status": "OK" },
              "adPlacements": [{ "adPlacementRenderer": {} }],
              "playerAds": [{ "playerLegacyDesktopWatchAdsRenderer": {} }],
              "videoDetails": { "videoId": "dQw4w9WgXcQ", "title": "Test Video" },
              "captions": { "playerCaptionsTracklistRenderer": {} },
              "streamingData": {
                "formats": [
                  { "itag": 18, "url": "https://rr1.googlevideo.com/videoplayback?itag=18", "mimeType": "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"", "height": 360 }
                ],
                "adaptiveFormats": [
                  { "itag": 399, "url": "https://rr1.googlevideo.com/videoplayback?itag=399", "mimeType": "video/mp4; codecs=\"av01.0.08M.08\"", "height": 1080, "bitrate": 1500000 },
                  { "itag": 137, "url": "https://rr1.googlevideo.com/videoplayback?itag=137", "mimeType": "video/mp4; codecs=\"avc1.640028\"", "height": 1080, "bitrate": 2400000 },
                  { "itag": 136, "url": "https://rr1.googlevideo.com/videoplayback?itag=136", "mimeType": "video/mp4; codecs=\"avc1.4D401F\"", "height": 720, "bitrate": 1200000 },
                  { "itag": 251, "url": "https://rr1.googlevideo.com/videoplayback?itag=251", "mimeType": "audio/webm; codecs=\"opus\"", "bitrate": 160000 },
                  { "itag": 140, "url": "https://rr1.googlevideo.com/videoplayback?itag=140", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000 }
                ]
              }
            }
        """.trimIndent()

        val result = streamResolver.parsePlayerResponse(
            "dQw4w9WgXcQ",
            raw,
            InnertubeStreamResolver.ANDROID_VR_CLIENT
        )
        assertNotNull(result)
        assertTrue(result!!.videoUrl.contains("itag=137"))
        assertTrue(result.audioUrl!!.contains("itag=140"))
        assertTrue(result.fallbackMuxedUrl!!.contains("itag=18"))
        assertEquals(
            InnertubeStreamResolver.ANDROID_VR_CLIENT.userAgent,
            result.requestHeaders["User-Agent"]
        )
        assertEquals("ANDROID_VR", result.requestHeaders[InnertubeStreamResolver.HEADER_INNERTUBE_CLIENT])
        assertTrue(result.captionsAvailable)
        assertTrue(result.qualities.contains("1080p"))
    }

    @Test
    fun `IOS parser prefers native HLS manifest URL with matching iOS User-Agent`() {
        val raw = """
            {
              "playabilityStatus": { "status": "OK" },
              "streamingData": {
                "hlsManifestUrl": "https://manifest.googlevideo.com/api/manifest/hls_variant/example.m3u8",
                "adaptiveFormats": [
                  { "itag": 137, "url": "https://rr1.googlevideo.com/videoplayback?itag=137", "mimeType": "video/mp4; codecs=\"avc1.640028\"", "height": 1080, "bitrate": 2400000 }
                ]
              }
            }
        """.trimIndent()

        val result = streamResolver.parsePlayerResponse(
            "dQw4w9WgXcQ",
            raw,
            InnertubeStreamResolver.IOS_CLIENT
        )
        assertNotNull(result)
        assertTrue(result!!.videoUrl.endsWith(".m3u8"))
        assertNull(result.audioUrl)
        assertEquals(InnertubeStreamResolver.IOS_CLIENT.userAgent, result.requestHeaders["User-Agent"])
        assertEquals("IOS", result.requestHeaders[InnertubeStreamResolver.HEADER_INNERTUBE_CLIENT])
    }

    @Test
    fun `parser returns null for LOGIN_REQUIRED or UNPLAYABLE status so fallback chain advances`() {
        val blocked = """
            {
              "playabilityStatus": { "status": "LOGIN_REQUIRED", "reason": "Sign in to confirm you're not a bot" }
            }
        """.trimIndent()
        assertNull(
            streamResolver.parsePlayerResponse("blocked_vid", blocked, InnertubeStreamResolver.ANDROID_VR_CLIENT)
        )
    }

    @Test
    fun `next resolver parses 2026 lockupViewModel items, skips ads, and extracts watch owner avatar`() {
        val raw = """
            {
              "contents": {
                "twoColumnWatchNextResults": {
                  "results": {
                    "results": {
                      "contents": [
                        {
                          "videoSecondaryInfoRenderer": {
                            "owner": {
                              "videoOwnerRenderer": {
                                "thumbnail": { "thumbnails": [{ "url": "//yt3.ggpht.com/owner_176.jpg" }] },
                                "subscriberCountText": { "simpleText": "4.5M subscribers" }
                              }
                            }
                          }
                        }
                      ]
                    }
                  },
                  "secondaryResults": {
                    "secondaryResults": {
                      "results": [
                        { "adSlotRenderer": { "lockupViewModel": { "contentId": "ad_should_skip", "contentType": "LOCKUP_CONTENT_TYPE_VIDEO" } } },
                        {
                          "lockupViewModel": {
                            "contentId": "XfIGAi4iphk",
                            "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                            "contentImage": {
                              "thumbnailViewModel": {
                                "overlays": [
                                  { "thumbnailBottomOverlayViewModel": { "badges": [{ "thumbnailBadgeViewModel": { "text": "4:12" } }] } }
                                ]
                              }
                            },
                            "metadata": {
                              "lockupMetadataViewModel": {
                                "title": { "content": "Best Classic Pop Mix" },
                                "image": {
                                  "decoratedAvatarViewModel": {
                                    "avatar": { "avatarViewModel": { "image": { "sources": [{ "url": "https://yt3.ggpht.com/ch_rel.jpg" }] } } }
                                  }
                                },
                                "metadata": {
                                  "contentMetadataViewModel": {
                                    "metadataRows": [
                                      { "metadataParts": [{ "text": { "content": "Pop Vault" } }] },
                                      { "metadataParts": [{ "text": { "content": "243K" } }, { "text": { "content": "10mo ago" } }] }
                                    ]
                                  }
                                }
                              }
                            }
                          }
                        },
                        {
                          "lockupViewModel": {
                            "contentId": "dQw4w9WgXcQ",
                            "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                            "metadata": { "lockupMetadataViewModel": { "title": { "content": "Self Video Should Filter" } } }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val result = nextResolver.parseNextResponse("dQw4w9WgXcQ", raw)
        assertEquals(1, result.relatedVideos.size)
        val item = result.relatedVideos.first()
        assertEquals("XfIGAi4iphk", item.id)
        assertEquals("Best Classic Pop Mix", item.title)
        assertEquals("4:12", item.duration)
        assertEquals("Pop Vault", item.channelName)
        assertEquals("243K views", item.viewsText)
        assertEquals("10mo ago", item.uploadedAt)
        assertEquals("https://yt3.ggpht.com/ch_rel.jpg", item.channelAvatarUrl)
        assertFalse(result.relatedVideos.any { it.id == "ad_should_skip" })
        assertEquals("https://yt3.ggpht.com/owner_176.jpg", result.channelAvatarUrl)
        assertEquals("4.5M subscribers", result.subscriberCount)
    }

    @Test
    fun `payload builder sets ANDROID_VR and TV_EMBEDDED client contexts properly`() {
        val vrJson = streamResolver.buildPlayerPayload("dQw4w9WgXcQ", InnertubeStreamResolver.ANDROID_VR_CLIENT)
        assertTrue(vrJson.contains("\"clientName\":\"ANDROID_VR\""))
        assertTrue(vrJson.contains("\"clientVersion\":\"1.60.19\""))
        assertTrue(vrJson.contains("\"deviceModel\":\"Quest 3\""))

        val tvJson = streamResolver.buildPlayerPayload("dQw4w9WgXcQ", InnertubeStreamResolver.TV_EMBEDDED_CLIENT)
        assertTrue(tvJson.contains("\"clientName\":\"TVHTML5_SIMPLY_EMBEDDED_PLAYER\""))
        assertTrue(tvJson.contains("\"embedUrl\":\"https://www.youtube.com\""))
    }

    @Test
    fun `DEFAULT_CLIENTS prioritizes un-throttled IOS HLS client first`() {
        assertEquals("IOS", InnertubeStreamResolver.DEFAULT_CLIENTS.first().name)
        assertTrue(InnertubeStreamResolver.DEFAULT_CLIENTS.first().preferHls)
        assertEquals("ANDROID_VR", InnertubeStreamResolver.DEFAULT_CLIENTS[1].name)
        assertEquals("TVHTML5_SIMPLY_EMBEDDED_PLAYER", InnertubeStreamResolver.DEFAULT_CLIENTS.last().name)
    }

    @Test
    fun `extractContinuationToken and extractRelatedContinuationToken skip shorter comments token`() {
        val searchJson = """
            {
              "contents": {
                "twoColumnSearchResultsRenderer": {
                  "primaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "continuationItemRenderer": {
                            "continuationEndpoint": {
                              "continuationCommand": {
                                "token": "SEARCH_NEXT_TOKEN_ABC123"
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()
        assertEquals(
            "SEARCH_NEXT_TOKEN_ABC123",
            com.mytube.copy.data.scraper.YouTubeJsonParser.extractContinuationToken(searchJson)
        )

        val nextJson = """
            {
              "contents": {
                "twoColumnWatchNextResults": {
                  "results": {
                    "results": {
                      "contents": [
                        {
                          "continuationItemRenderer": {
                            "continuationEndpoint": {
                              "continuationCommand": { "token": "SHORT_COMMENTS_TOKEN" }
                            }
                          }
                        }
                      ]
                    }
                  },
                  "secondaryResults": {
                    "secondaryResults": {
                      "results": [
                        {
                          "continuationItemRenderer": {
                            "continuationEndpoint": {
                              "continuationCommand": { "token": "RELATED_UP_NEXT_TOKEN_XYZ_999" }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()
        assertEquals(
            "RELATED_UP_NEXT_TOKEN_XYZ_999",
            com.mytube.copy.data.scraper.YouTubeJsonParser.extractRelatedContinuationToken(nextJson)
        )

        val contPageJson = """
            {
              "onResponseReceivedEndpoints": [
                {
                  "appendContinuationItemsAction": {
                    "continuationItems": [
                      {
                        "continuationItemRenderer": {
                          "continuationEndpoint": {
                            "continuationCommand": { "token": "SHORT_TOKEN" }
                          }
                        }
                      },
                      {
                        "continuationItemRenderer": {
                          "continuationEndpoint": {
                            "continuationCommand": { "token": "MUCH_LONGER_RELATED_CONTINUATION_TOKEN_PAGE_3_0123456789" }
                          }
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        assertEquals(
            "MUCH_LONGER_RELATED_CONTINUATION_TOKEN_PAGE_3_0123456789",
            com.mytube.copy.data.scraper.YouTubeJsonParser.extractRelatedContinuationToken(contPageJson)
        )
    }

    @Test
    fun `InnertubeFeedClient parses paged videos and continuation token`() {
        val feedClient = com.mytube.copy.data.scraper.InnertubeFeedClient(OkHttpClient(), BraveStyleAdBlockEngine())
        val raw = """
            {
              "contents": {
                "sectionListRenderer": {
                  "contents": [
                    {
                      "itemSectionRenderer": {
                        "contents": [
                          {
                            "videoRenderer": {
                              "videoId": "abc12345678",
                              "title": { "runs": [{ "text": "Lofi Chill Mix" }] },
                              "lengthText": { "simpleText": "1:02:00" },
                              "longBylineText": { "runs": [{ "text": "Chill Beats" }] }
                            }
                          }
                        ]
                      }
                    },
                    {
                      "continuationItemRenderer": {
                        "continuationEndpoint": {
                          "continuationCommand": { "token": "FEED_CONT_TOKEN_PAGE_2" }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val paged = feedClient.parsePagedVideosResponse(raw, "All")
        assertEquals(1, paged.videos.size)
        assertEquals("abc12345678", paged.videos.first().id)
        assertEquals("FEED_CONT_TOKEN_PAGE_2", paged.continuationToken)
    }
}

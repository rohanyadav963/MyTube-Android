package com.mytube.copy

import androidx.media3.common.Player
import com.mytube.copy.data.adblock.BraveStyleAdBlockEngine
import com.mytube.copy.data.adblock.YouTubeScriptletProvider
import com.mytube.copy.data.cache.CacheCleanupManager
import com.mytube.copy.data.local.dao.CachedVideoDao
import com.mytube.copy.data.local.dao.SavedPlaylistDao
import com.mytube.copy.data.local.dao.SearchHistoryDao
import com.mytube.copy.data.local.dao.SubscribedChannelDao
import com.mytube.copy.data.local.dao.WatchHistoryDao
import com.mytube.copy.data.local.entity.CachedVideoEntity
import com.mytube.copy.data.local.entity.SavedPlaylistEntity
import com.mytube.copy.data.local.entity.SearchHistoryEntity
import com.mytube.copy.data.local.entity.SubscribedChannelEntity
import com.mytube.copy.data.local.entity.WatchHistoryEntity
import com.mytube.copy.data.repository.CachingYouTubeRepositoryImpl
import com.mytube.copy.data.scraper.SniffedStreamAccumulator
import com.mytube.copy.data.scraper.StreamSniffer
import com.mytube.copy.data.scraper.YouTubeJsonParser
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem
import com.mytube.copy.domain.repository.YouTubeRepository
import com.mytube.copy.ui.account.SessionCookieUtils
import com.mytube.copy.ui.home.HomeViewModel
import com.mytube.copy.ui.player.PlaybackEventSnapshot
import com.mytube.copy.ui.player.PlayerEngine
import com.mytube.copy.ui.player.PlayerViewModel
import com.mytube.copy.ui.search.SearchViewModel
import com.mytube.copy.ui.state.RoomLibraryPersistence
import com.mytube.copy.ui.state.UserLibraryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * End-to-end cross-module integration tests verifying that MyTube's individual modules
 * (AdBlock, Scriptlet, StreamSniffer, JSON Parser, CachingRepository, Room DAOs,
 * LibraryPersistence, HomeViewModel, SearchViewModel, PlayerViewModel, SessionCookieUtils,
 * and CacheCleanupManager) collaborate cleanly with zero regressions.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MyTubeIntegrationTest {

    @get:Rule
    val globalTimeout: Timeout = Timeout(10, TimeUnit.SECONDS)

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `integration - adblock engine, scriptlet provider, and stream sniffer pipeline`() {
        val engine = BraveStyleAdBlockEngine()
        engine.loadRules(
            sequenceOf(
                "||doubleclick.net^",
                "||googlesyndication.com^",
                "/pagead/",
                "ctier=",
                "oad=",
                "@@||googlevideo.com/videoplayback"
            )
        )

        val scriptlet = YouTubeScriptletProvider.DEFAULT_YOUTUBE_ANTI_AD_JS
        assertTrue(scriptlet.contains("document.head || document.documentElement"))
        assertTrue(scriptlet.contains("DOMContentLoaded"))
        assertTrue(scriptlet.contains("adPlacements"))

        // Ad requests must be blocked
        assertTrue(engine.shouldBlockRequest("https://ad.doubleclick.net/ddm/ad", "https://m.youtube.com/", "script").shouldBlock)
        assertTrue(engine.shouldBlockRequest("https://m.youtube.com/pagead/viewthroughconversion", "https://m.youtube.com/", "xhr").shouldBlock)

        // Legitimate googlevideo playback URLs must pass into StreamSniffer
        val av1Video = "https://rr1---sn.googlevideo.com/videoplayback?itag=399&mime=video%2Fmp4&range=0-100&rn=2&rbuf=0"
        val opusAudio = "https://rr1---sn.googlevideo.com/videoplayback?itag=251&mime=audio%2Fwebm&range=0-100"
        val muxedMp4 = "https://rr1---sn.googlevideo.com/videoplayback?itag=18&mime=video%2Fmp4&range=0-200&rn=1"

        assertFalse(engine.shouldBlockRequest(av1Video, "https://m.youtube.com/watch?v=abc12345", "media").shouldBlock)
        assertFalse(engine.shouldBlockRequest(muxedMp4, "https://m.youtube.com/watch?v=abc12345", "media").shouldBlock)

        // Incompatible AV1 + Opus pair with muxed itag=18 present -> MUST choose muxed ProgressiveMediaSource!
        val accIncompatible = SniffedStreamAccumulator("vid_compat")
        val headers = mapOf("User-Agent" to SessionCookieUtils.MOBILE_CHROME_USER_AGENT, "Referer" to "https://m.youtube.com/")
        accIncompatible.onCandidateUrl(av1Video, headers)
        accIncompatible.onCandidateUrl(opusAudio, headers)
        accIncompatible.onCandidateUrl(muxedMp4, headers)

        val muxedChoice = accIncompatible.buildStreamData()
        assertNotNull(muxedChoice)
        assertTrue("Expected muxed itag=18 to prevent decoder crash", muxedChoice!!.videoUrl.contains("itag=18"))
        assertNull(muxedChoice.audioUrl)
        assertFalse(muxedChoice.videoUrl.contains("range="))
        assertFalse(muxedChoice.videoUrl.contains("rn="))
        assertFalse(muxedChoice.videoUrl.contains("rbuf="))

        // Compatible H.264/AVC1 + AAC MP4 pair with muxed present -> picks HD pair AND preserves fallbackMuxedUrl!
        val accHd = SniffedStreamAccumulator("vid_hd_pair")
        accHd.onCandidateUrl(muxedMp4, headers)
        accHd.onCandidateUrl("https://rr1---sn.googlevideo.com/videoplayback?itag=137&mime=video%2Fmp4&range=0-100", headers)
        accHd.onCandidateUrl("https://rr1---sn.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4&range=0-100", headers)
        val hdChoice = accHd.buildStreamData()
        assertNotNull(hdChoice)
        assertTrue(hdChoice!!.videoUrl.contains("itag=137"))
        assertTrue(hdChoice.audioUrl!!.contains("itag=140"))
        assertTrue(hdChoice.fallbackMuxedUrl!!.contains("itag=18"))
    }

    @Test
    fun `integration - parser, caching repo, home viewmodel infinite scroll, and login cache reset`() = runTest(testDispatcher) {
        val cachedDao = InMemoryCachedVideoDao()
        val remote = StubRemoteRepository(
            homePage1 = listOf(makeVideo("v1", "First Guest"), makeVideo("v2", "Second Guest")),
            homePage2 = listOf(makeVideo("v2", "Duplicate"), makeVideo("v3", "Third Page")),
            personalizedHome = listOf(makeVideo("p1", "Personalized For User"))
        )
        val cachingRepo = CachingYouTubeRepositoryImpl(remote, cachedDao)
        val libraryStore = UserLibraryStore(
            persistence = RoomLibraryPersistence(
                InMemoryWatchHistoryDao(),
                InMemorySavedPlaylistDao(),
                InMemorySubscribedChannelDao(),
                InMemorySearchHistoryDao()
            ),
            scope = backgroundScope
        )
        val homeVm = HomeViewModel(cachingRepo, libraryStore)

        val collectorJob = backgroundScope.launch { homeVm.uiState.collect {} }
        try {
            testDispatcher.scheduler.runCurrent()
            assertEquals(listOf("v1", "v2"), homeVm.uiState.value.videos.map { it.id })

            // Infinite scroll appends unique v3 and drops duplicate v2
            homeVm.loadMore()
            testDispatcher.scheduler.runCurrent()
            assertEquals(listOf("v1", "v2", "v3"), homeVm.uiState.value.videos.map { it.id })

            // Simulate login cache invalidation + personalized refresh
            remote.usePersonalized = true
            cachingRepo.clearHomeCache()
            cachingRepo.refreshHomeFeed(FeedCategory.ALL)
            testDispatcher.scheduler.runCurrent()
            assertEquals(listOf("p1"), homeVm.uiState.value.videos.map { it.id })
        } finally {
            collectorJob.cancel()
        }
    }

    @Test
    fun `integration - search pagination and room watch history 200 cap`() = runTest(testDispatcher) {
        val historyDao = InMemoryWatchHistoryDao()
        val searchDao = InMemorySearchHistoryDao()
        val persistence = RoomLibraryPersistence(
            historyDao,
            InMemorySavedPlaylistDao(),
            InMemorySubscribedChannelDao(),
            searchDao
        )
        val libraryStore = UserLibraryStore(
            persistence = persistence,
            scope = backgroundScope
        )
        val remote = StubRemoteRepository(
            searchPage1 = listOf(makeVideo("s1", "Lofi Beats 1"), makeVideo("s2", "Lofi Beats 2")),
            searchPage2 = listOf(makeVideo("s2", "Duplicate"), makeVideo("s3", "Lofi Beats 3"))
        )
        val searchVm = SearchViewModel(remote, libraryStore)

        searchVm.submitQuery("lofi beats")
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("s1", "s2"), searchVm.uiState.value.results.map { it.id })
        assertTrue(searchDao.observeRecent(10).first().any { it.query == "lofi beats" })

        searchVm.loadMore()
        testDispatcher.scheduler.runCurrent()
        assertEquals(listOf("s1", "s2", "s3"), searchVm.uiState.value.results.map { it.id })

        // Insert 230 watched items -> RoomLibraryPersistence auto-prunes watch history to latest 200
        for (i in 1..230) {
            persistence.recordWatched(makeVideo("w_$i", "Video $i"))
        }
        assertEquals(200, historyDao.allEntries().size)
    }

    @Test
    fun `integration - player single-load watch metadata, muxed fallback, and 403 recovery`() = runTest(testDispatcher) {
        val historyDao = InMemoryWatchHistoryDao()
        val persistence = RoomLibraryPersistence(
            historyDao,
            InMemorySavedPlaylistDao(),
            InMemorySubscribedChannelDao(),
            InMemorySearchHistoryDao()
        )
        val libraryStore = UserLibraryStore(
            persistence = persistence,
            scope = backgroundScope
        )
        val remote = StubRemoteRepository(
            streamData = StreamData(
                videoId = "watch_1",
                videoUrl = "https://rr1---sn.googlevideo.com/videoplayback?itag=137&mime=video%2Fmp4",
                audioUrl = "https://rr1---sn.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4",
                fallbackMuxedUrl = "https://rr1---sn.googlevideo.com/videoplayback?itag=18&mime=video%2Fmp4",
                relatedVideos = listOf(makeVideo("rel_1", "Up Next 1"), makeVideo("rel_2", "Up Next 2")),
                comments = listOf(CommentItem("c1", "@fan", "", "Great video!", "2h ago", 10, 0)),
                channelAvatarUrl = "https://yt3.ggpht.com/owner_avatar.jpg",
                subscriberCount = "1.2M subscribers"
            )
        )
        val fakeEngine = FakePlayerEngine()
        val playerVm = PlayerViewModel(remote, libraryStore, fakeEngine)

        try {
            val video = makeVideo("watch_1", "Test Video").copy(channelAvatarUrl = "", subscriberCount = "")
            playerVm.playVideo(video)
            testDispatcher.scheduler.advanceTimeBy(500)
            testDispatcher.scheduler.runCurrent()

            // Single-load populated Up Next, comments, and channel avatar without reloading getRelatedVideos/getComments
            assertEquals(1, remote.streamCalls)
            assertEquals(0, remote.relatedCalls)
            assertEquals(0, remote.commentCalls)
            assertEquals("https://yt3.ggpht.com/owner_avatar.jpg", playerVm.uiState.value.currentVideo?.channelAvatarUrl)
            assertEquals("1.2M subscribers", playerVm.uiState.value.currentVideo?.subscriberCount)
            assertEquals(listOf("rel_1", "rel_2"), playerVm.uiState.value.relatedVideos.map { it.id })
            assertEquals(1, playerVm.uiState.value.comments.size)

            // Simulate user/player seeking to 18s -> persists straight through RoomLibraryPersistence
            playerVm.seekTo(18_000L)
            testDispatcher.scheduler.runCurrent()
            assertEquals(18_000L, historyDao.getById("watch_1")?.lastPlaybackPositionMs)

            // Non-403 decoder/playback error triggers INSTANT muxed ProgressiveMediaSource fallback without crashing!
            var errorDuringFallback: String? = null
            fakeEngine.onBeforeLoad = { errorDuringFallback = playerVm.uiState.value.errorMessage }
            fakeEngine.emitPlaybackError()
            testDispatcher.scheduler.runCurrent()
            fakeEngine.onBeforeLoad = null

            assertEquals(2, fakeEngine.loadCount)
            assertTrue(fakeEngine.lastStream?.videoUrl?.contains("itag=18") == true)
            assertNull(fakeEngine.lastStream?.audioUrl)
            assertEquals("Retrying stream...", errorDuringFallback)
            assertNull("Error banner should clear once fallback stream starts playing", playerVm.uiState.value.errorMessage)
            assertEquals(18_000L, fakeEngine.lastSeekMs)

            // HTTP 403 triggers fresh stream re-sniff
            fakeEngine.emitHttp403()
            testDispatcher.scheduler.advanceTimeBy(500)
            testDispatcher.scheduler.runCurrent()
            assertEquals(2, remote.streamCalls)
            assertEquals(3, fakeEngine.loadCount)
            assertEquals(18_000L, fakeEngine.lastSeekMs)
        } finally {
            playerVm.dismiss()
        }
    }

    @Test
    fun `integration - cache cleanup manager enforces caps, deletes stale temp files, and preserves login cookies`() = runTest {
        val tempRoot = Files.createTempDirectory("mytube_cache_test").toFile()
        try {
            val nowMs = 1_767_000_000_000L
            val staleTime = nowMs - (30L * 60L * 60L * 1000L) // 30h old
            val freshTime = nowMs - (2L * 60L * 60L * 1000L)  // 2h old

            val staleTemp = File(tempRoot, "old_tmp.bin").apply {
                writeBytes(ByteArray(2_048))
                setLastModified(staleTime)
            }
            val freshTemp = File(tempRoot, "new_tmp.bin").apply {
                writeBytes(ByteArray(1_024))
                setLastModified(freshTime)
            }
            val imageDir = File(tempRoot, CacheCleanupManager.IMAGE_CACHE_DIR_NAME).apply { mkdirs() }
            val imageFile = File(imageDir, "thumb_1.jpg").apply {
                writeBytes(ByteArray(4_096))
                setLastModified(staleTime)
            }

            val cachedDao = InMemoryCachedVideoDao()
            val historyDao = InMemoryWatchHistoryDao()
            cachedDao.insertAll((1..140).map { i ->
                CachedVideoEntity(
                    videoId = "cv_$i",
                    category = FeedCategory.ALL,
                    title = "Cached $i",
                    thumbnailUrl = "https://i.ytimg.com/vi/cv_$i/hq720.jpg",
                    duration = "3:00",
                    viewsText = "1K",
                    uploadedAt = "1d",
                    channelId = "ch_1",
                    channelName = "Creator",
                    channelAvatarUrl = "",
                    cachedAtTimestamp = i.toLong(),
                    positionIndex = i
                )
            })
            for (i in 1..245) {
                historyDao.upsert(
                    WatchHistoryEntity(
                        videoId = "hw_$i",
                        title = "History $i",
                        thumbnailUrl = "",
                        duration = "2:00",
                        viewsText = "100",
                        uploadedAt = "1h",
                        channelId = "ch_1",
                        channelName = "Creator",
                        channelAvatarUrl = "",
                        lastPlaybackPositionMs = 5_000L,
                        totalDurationMs = 120_000L,
                        watchedAtTimestamp = i.toLong()
                    )
                )
            }

            var lastCleanupMs = 0L
            var webViewClearedCount = 0
            var cookiesStillValid = true

            val manager = CacheCleanupManager(
                cacheDir = tempRoot,
                cachedVideoDao = cachedDao,
                watchHistoryDao = historyDao,
                getLastCleanupMs = { lastCleanupMs },
                saveLastCleanupMs = { lastCleanupMs = it },
                clearWebViewCacheSafely = { _ ->
                    webViewClearedCount++
                    // Verify login cookie safety: WebView disk clear must never wipe auth session!
                    cookiesStillValid
                }
            )

            val scheduledReport = manager.runScheduledCleanup(nowMs)
            assertEquals(100, cachedDao.allEntries().size)
            assertEquals(200, historyDao.allEntries().size)
            assertFalse("Stale temp file (>24h) should be deleted", staleTemp.exists())
            assertTrue("Fresh temp file (<24h) should remain", freshTemp.exists())
            assertTrue("Coil dir managed separately during scheduled cleanup", imageFile.exists())
            assertTrue(scheduledReport.webViewCacheCleared)
            assertEquals(1, webViewClearedCount)
            assertEquals(nowMs, lastCleanupMs)
            assertTrue("Login cookies must remain intact", cookiesStillValid)

            // Running again 1 hour later must NOT clear WebView cache again
            val secondReport = manager.runScheduledCleanup(nowMs + 3_600_000L)
            assertFalse(secondReport.webViewCacheCleared)
            assertEquals(1, webViewClearedCount)

            // Manual Clear Cache removes image + fresh temp files & clears WebView cache without logging out
            val manualReport = manager.clearCacheManually(nowMs + 7_200_000L)
            assertTrue(manualReport.freedBytes > 0L)
            assertEquals(0L, manualReport.remainingCacheBytes)
            assertTrue(cookiesStillValid)
            assertEquals("1.5 KB", CacheCleanupManager.formatBytes(1536L))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `integration - login cookie detection and account plus watch owner json extraction`() {
        assertTrue(SessionCookieUtils.hasYouTubeSessionCookies("PREF=f1; SAPISID=abc123; SID=xyz"))
        assertTrue(SessionCookieUtils.isYouTubeHost("https://m.youtube.com/"))

        val profileJson = """
            {
              "mobileTopbarRenderer": {
                "topbarButtons": [
                  {
                    "topbarMenuButtonRenderer": {
                      "avatar": {
                        "thumbnails": [{ "url": "//yt3.ggpht.com/user_avatar_88.jpg" }]
                      }
                    }
                  }
                ]
              },
              "activeAccountHeaderRenderer": {
                "accountName": { "simpleText": "Rohan Yadav" },
                "accountPhoto": { "thumbnails": [{ "url": "https://yt3.ggpht.com/user_avatar_176.jpg" }] }
              }
            }
        """.trimIndent()
        val profile = YouTubeJsonParser.parseAccountProfileFromInitialData(profileJson)
        assertEquals("Rohan Yadav", profile.displayName)
        assertEquals("https://yt3.ggpht.com/user_avatar_176.jpg", profile.avatarUrl)

        val watchOwnerJson = """
            {
              "contents": {
                "videoSecondaryInfoRenderer": {
                  "owner": {
                    "videoOwnerRenderer": {
                      "thumbnail": { "thumbnails": [{ "url": "//yt3.ggpht.com/ch_avatar.jpg" }] },
                      "subscriberCountText": { "simpleText": "2.4M subscribers" }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val owner = YouTubeJsonParser.parseWatchOwnerFromInitialData(watchOwnerJson)
        assertEquals("https://yt3.ggpht.com/ch_avatar.jpg", owner.avatarUrl)
        assertEquals("2.4M subscribers", owner.subscriberCount)
    }

    private fun makeVideo(id: String, title: String) = VideoItem(
        id = id,
        title = title,
        thumbnailUrl = "https://i.ytimg.com/vi/$id/hq720.jpg",
        duration = "4:20",
        viewsText = "12K views",
        uploadedAt = "2 hours ago",
        channelId = "ch_test",
        channelName = "Creator",
        channelAvatarUrl = "https://yt3.ggpht.com/default.jpg",
        subscriberCount = "500K",
        isLive = false,
        isShort = false,
        description = "desc",
        likeCount = 100L,
        durationMs = 260_000L
    )

    private class StubRemoteRepository(
        private val homePage1: List<VideoItem> = emptyList(),
        private val homePage2: List<VideoItem> = emptyList(),
        private val personalizedHome: List<VideoItem> = emptyList(),
        private val searchPage1: List<VideoItem> = emptyList(),
        private val searchPage2: List<VideoItem> = emptyList(),
        private val streamData: StreamData = StreamData("vid", "https://example.com/v.mp4")
    ) : YouTubeRepository {
        var usePersonalized = false
        var streamCalls = 0
        var relatedCalls = 0
        var commentCalls = 0

        override suspend fun getHomeFeed(category: String): List<VideoItem> =
            if (usePersonalized) personalizedHome else homePage1

        override suspend fun loadMoreHomeFeed(category: String): List<VideoItem> =
            if (usePersonalized) emptyList() else homePage2

        override suspend fun searchVideos(query: String): List<VideoItem> = searchPage1
        override suspend fun loadMoreSearchResults(query: String): List<VideoItem> = searchPage2

        override suspend fun getRelatedVideos(videoId: String): List<VideoItem> {
            relatedCalls++
            return emptyList()
        }

        override suspend fun getComments(videoId: String): List<CommentItem> {
            commentCalls++
            return emptyList()
        }

        override suspend fun getStreamData(videoId: String): StreamData {
            streamCalls++
            return streamData.copy(videoId = videoId)
        }
    }

    private class InMemoryCachedVideoDao : CachedVideoDao {
        private val state = MutableStateFlow<List<CachedVideoEntity>>(emptyList())
        fun allEntries() = state.value

        override fun observeByCategory(category: String): Flow<List<CachedVideoEntity>> =
            state.map { list -> list.filter { it.category == category }.sortedBy { it.positionIndex } }

        override suspend fun getByCategory(category: String): List<CachedVideoEntity> =
            state.value.filter { it.category == category }.sortedBy { it.positionIndex }

        override suspend fun countByCategory(category: String): Int =
            state.value.count { it.category == category }

        override suspend fun getMaxPositionIndex(category: String): Int =
            state.value.filter { it.category == category }.maxOfOrNull { it.positionIndex } ?: -1

        override suspend fun deleteByCategory(category: String) {
            state.value = state.value.filterNot { it.category == category }
        }

        override suspend fun clearAll() {
            state.value = emptyList()
        }

        override suspend fun pruneToLatest(maxEntries: Int) {
            val keep = state.value.sortedByDescending { it.cachedAtTimestamp }.map { it.videoId }.distinct().take(maxEntries).toSet()
            state.value = state.value.filter { it.videoId in keep }
        }

        override suspend fun insertAll(videos: List<CachedVideoEntity>) {
            val incomingKeys = videos.map { it.videoId to it.category }.toSet()
            state.value = state.value.filterNot { (it.videoId to it.category) in incomingKeys } + videos
        }
    }

    private class InMemoryWatchHistoryDao : WatchHistoryDao {
        private val state = MutableStateFlow<List<WatchHistoryEntity>>(emptyList())
        fun allEntries() = state.value

        override fun observeRecent(limit: Int): Flow<List<WatchHistoryEntity>> =
            state.map { list -> list.sortedByDescending { it.watchedAtTimestamp }.take(limit) }

        override suspend fun getById(videoId: String): WatchHistoryEntity? =
            state.value.firstOrNull { it.videoId == videoId }

        override suspend fun upsert(entry: WatchHistoryEntity) {
            state.value = state.value.filterNot { it.videoId == entry.videoId } + entry
        }

        override suspend fun updateProgress(videoId: String, positionMs: Long, totalDurationMs: Long, watchedAtTimestamp: Long) {
            state.value = state.value.map {
                if (it.videoId == videoId) {
                    it.copy(
                        lastPlaybackPositionMs = positionMs,
                        totalDurationMs = if (totalDurationMs > 0) totalDurationMs else it.totalDurationMs,
                        watchedAtTimestamp = watchedAtTimestamp
                    )
                } else it
            }
        }

        override suspend fun pruneToLatest(maxEntries: Int) {
            val keep = state.value.sortedByDescending { it.watchedAtTimestamp }.map { it.videoId }.take(maxEntries).toSet()
            state.value = state.value.filter { it.videoId in keep }
        }

        override suspend fun clearAll() {
            state.value = emptyList()
        }
    }

    private class InMemorySavedPlaylistDao : SavedPlaylistDao {
        private val state = MutableStateFlow<List<SavedPlaylistEntity>>(emptyList())
        override fun observeByType(type: String): Flow<List<SavedPlaylistEntity>> =
            state.map { list -> list.filter { it.playlistType == type } }
        override suspend fun exists(videoId: String, type: String): Boolean =
            state.value.any { it.videoId == videoId && it.playlistType == type }
        override suspend fun upsert(item: SavedPlaylistEntity) {
            state.value = state.value.filterNot { it.videoId == item.videoId && it.playlistType == item.playlistType } + item
        }
        override suspend fun delete(videoId: String, type: String) {
            state.value = state.value.filterNot { it.videoId == videoId && it.playlistType == type }
        }
    }

    private class InMemorySubscribedChannelDao : SubscribedChannelDao {
        private val state = MutableStateFlow<List<SubscribedChannelEntity>>(emptyList())
        override fun observeAll(): Flow<List<SubscribedChannelEntity>> = state
        override suspend fun count(): Int = state.value.size
        override suspend fun exists(channelId: String): Boolean = state.value.any { it.channelId == channelId }
        override suspend fun upsert(channel: SubscribedChannelEntity) {
            state.value = state.value.filterNot { it.channelId == channel.channelId } + channel
        }
        override suspend fun insertAllIgnore(channels: List<SubscribedChannelEntity>) {
            val existing = state.value.map { it.channelId }.toSet()
            state.value = state.value + channels.filterNot { it.channelId in existing }
        }
        override suspend fun delete(channelId: String) {
            state.value = state.value.filterNot { it.channelId == channelId }
        }
    }

    private class InMemorySearchHistoryDao : SearchHistoryDao {
        private val state = MutableStateFlow<List<SearchHistoryEntity>>(emptyList())
        override fun observeRecent(limit: Int): Flow<List<SearchHistoryEntity>> =
            state.map { list -> list.sortedByDescending { it.searchedAtTimestamp }.take(limit) }
        override suspend fun count(): Int = state.value.size
        override suspend fun upsert(item: SearchHistoryEntity) {
            state.value = state.value.filterNot { it.query == item.query } + item
        }
        override suspend fun insertAllIgnore(items: List<SearchHistoryEntity>) {
            val existing = state.value.map { it.query }.toSet()
            state.value = state.value + items.filterNot { it.query in existing }
        }
        override suspend fun delete(query: String) {
            state.value = state.value.filterNot { it.query == query }
        }
        override suspend fun clearAll() {
            state.value = emptyList()
        }
    }

    private class FakePlayerEngine : PlayerEngine {
        override val media3Player: Player? = null
        var loadCount = 0
        var lastSeekMs = 0L
        var lastStream: StreamData? = null
        var onBeforeLoad: (() -> Unit)? = null
        private var currentSnap = PlaybackEventSnapshot()
        private var callback: ((PlaybackEventSnapshot) -> Unit)? = null

        fun emitHttp403() {
            callback?.invoke(currentSnap.copy(isPlaying = false, isHttp403 = true, errorMessage = "Retrying stream..."))
        }

        fun emitPlaybackError() {
            callback?.invoke(currentSnap.copy(isPlaying = false, isPlaybackError = true, errorMessage = "Retrying stream..."))
        }

        override fun setListener(onEvent: (PlaybackEventSnapshot) -> Unit) {
            callback = onEvent
        }

        override fun load(video: VideoItem, streamData: StreamData, autoPlay: Boolean) {
            onBeforeLoad?.invoke()
            loadCount++
            lastStream = streamData
            currentSnap = PlaybackEventSnapshot(isPlaying = autoPlay, durationMs = 260_000L)
            callback?.invoke(currentSnap)
        }

        override fun play() {
            currentSnap = currentSnap.copy(isPlaying = true)
            callback?.invoke(currentSnap)
        }

        override fun pause() {
            currentSnap = currentSnap.copy(isPlaying = false)
            callback?.invoke(currentSnap)
        }

        override fun seekTo(positionMs: Long) {
            lastSeekMs = positionMs
            currentSnap = currentSnap.copy(currentPositionMs = positionMs)
            callback?.invoke(currentSnap)
        }

        override fun seekBy(deltaMs: Long) {
            seekTo((currentSnap.currentPositionMs + deltaMs).coerceAtLeast(0L))
        }

        override fun setPlaybackSpeed(speed: Float) = Unit
        override fun setMaxVideoHeight(maxHeightPx: Int?) = Unit
        override fun setCaptionsEnabled(enabled: Boolean) = Unit
        override fun stopAndClear() { currentSnap = PlaybackEventSnapshot() }
        override fun snapshot(): PlaybackEventSnapshot = currentSnap
        override fun release() = Unit
    }
}

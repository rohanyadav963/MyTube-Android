package com.mytube.copy.data.local

import com.mytube.copy.domain.model.ChannelItem
import com.mytube.copy.domain.model.CommentItem
import com.mytube.copy.domain.model.FeedCategory
import com.mytube.copy.domain.model.StreamData
import com.mytube.copy.domain.model.VideoItem

/**
 * Curated Phase 1 mock catalog backed by verified public HLS, DASH, and MP4 streams.
 * Every video URL was chosen for reliable Media3 playback across emulators and devices.
 */
object MockCatalogData {

    private object Streams {
        const val MUX_BBB_HLS = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
        const val APPLE_BIPBOP_FMP4 =
            "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"
        const val APPLE_BIPBOP_16X9 =
            "https://devstreaming-cdn.apple.com/videos/streaming/examples/bipbop_16x9/bipbop_16x9_variant.m3u8"
        const val TEARS_OF_STEEL_HLS =
            "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8"
        const val SHAKA_BBB_HLS =
            "https://storage.googleapis.com/shaka-demo-assets/bbb-dark-truths-hls/hls.m3u8"
        const val SHAKA_ANGEL_DASH =
            "https://storage.googleapis.com/shaka-demo-assets/angel-one/dash.mpd"
        const val SHAKA_SINTEL_DASH =
            "https://storage.googleapis.com/shaka-demo-assets/sintel/dash.mpd"
        const val WVMEDIA_TEARS_DASH =
            "https://storage.googleapis.com/wvmedia/clear/h264/tears/tears.mpd"
        const val SINTEL_TRAILER_MP4 = "https://media.w3.org/2010/05/sintel/trailer.mp4"
        const val BUNNY_TRAILER_MP4 = "https://media.w3.org/2010/05/bunny/trailer.mp4"
        const val OCEANS_MP4 = "https://vjs.zencdn.net/v/oceans.mp4"
        const val FLOWER_MP4 = "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4"
        const val DIZZY_TX3G_MP4 =
            "https://storage.googleapis.com/exoplayer-test-media-1/mp4/dizzy-with-tx3g.mp4"
        const val BBB_320_MP4 =
            "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
    }

    val channels: List<ChannelItem> = listOf(
        ChannelItem(
            id = "ch_android_lab",
            name = "Android Dev Lab",
            handle = "@androiddevlab",
            avatarUrl = "https://picsum.photos/seed/avatar_android/200/200",
            subscriberCount = "1.42M subscribers",
            hasNewUploads = true
        ),
        ChannelItem(
            id = "ch_silicon_daily",
            name = "Silicon Daily",
            handle = "@silicondaily",
            avatarUrl = "https://picsum.photos/seed/avatar_silicon/200/200",
            subscriberCount = "2.8M subscribers",
            hasNewUploads = true
        ),
        ChannelItem(
            id = "ch_pixel_quest",
            name = "Pixel Quest",
            handle = "@pixelquest",
            avatarUrl = "https://picsum.photos/seed/avatar_pixel/200/200",
            subscriberCount = "980K subscribers",
            hasNewUploads = true
        ),
        ChannelItem(
            id = "ch_frame_rate",
            name = "FrameRate Studio",
            handle = "@frameratestudio",
            avatarUrl = "https://picsum.photos/seed/avatar_frame/200/200",
            subscriberCount = "640K subscribers",
            hasNewUploads = false
        ),
        ChannelItem(
            id = "ch_midnight_vinyl",
            name = "Midnight Vinyl",
            handle = "@midnightvinyl",
            avatarUrl = "https://picsum.photos/seed/avatar_vinyl/200/200",
            subscriberCount = "3.1M subscribers",
            hasNewUploads = true
        ),
        ChannelItem(
            id = "ch_deep_stack",
            name = "Deep Stack Podcast",
            handle = "@deepstackpod",
            avatarUrl = "https://picsum.photos/seed/avatar_deepstack/200/200",
            subscriberCount = "512K subscribers",
            hasNewUploads = true
        ),
        ChannelItem(
            id = "ch_synth_sessions",
            name = "Synthwave Sessions",
            handle = "@synthwavesessions",
            avatarUrl = "https://picsum.photos/seed/avatar_synth/200/200",
            subscriberCount = "1.15M subscribers",
            hasNewUploads = false
        ),
        ChannelItem(
            id = "ch_orbit_live",
            name = "Orbit Live TV",
            handle = "@orbitlivetv",
            avatarUrl = "https://picsum.photos/seed/avatar_orbit/200/200",
            subscriberCount = "4.6M subscribers",
            hasNewUploads = true
        )
    )

    private val channelById = channels.associateBy { it.id }

    private fun ch(id: String) = channelById.getValue(id)

    private const val NOW = 1_766_930_000_000L
    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L

    val videos: List<VideoItem> = listOf(
        VideoItem(
            id = "vid_01",
            title = "Building a 120fps Jetpack Compose Video Player with Media3 ExoPlayer",
            thumbnailUrl = "https://picsum.photos/seed/mytube_compose_player/1280/720",
            duration = "18:42",
            viewsText = "284K views",
            uploadedAt = "3 hours ago",
            channelId = "ch_android_lab",
            channelName = ch("ch_android_lab").name,
            channelAvatarUrl = ch("ch_android_lab").avatarUrl,
            subscriberCount = ch("ch_android_lab").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Deep dive into architecting a zero-jank Android video player using Jetpack Compose, Material 3, and AndroidX Media3.\n\nWe cover:\n• Single-surface transitions from expanded watch page to draggable mini-player\n• Double-tap seek ripples, vertical brightness/volume HUDs, and 2x hold speed\n• Picture-in-Picture RemoteActions with BroadcastReceiver cleanup\n• Proper ExoPlayer lifecycle management and zero-leak surface detachment",
            likeCount = 19_400L,
            category = FeedCategory.TECH,
            watchProgress = 0.62f,
            publishedTimestamp = NOW - 3 * HOUR,
            durationMs = 1_122_000L
        ),
        VideoItem(
            id = "vid_02",
            title = "Snapdragon 8 Elite vs Apple A18 Pro — Thermal & Sustained FPS Test!",
            thumbnailUrl = "https://picsum.photos/seed/mytube_silicon_chip/1280/720",
            duration = "14:26",
            viewsText = "1.2M views",
            uploadedAt = "1 day ago",
            channelId = "ch_silicon_daily",
            channelName = ch("ch_silicon_daily").name,
            channelAvatarUrl = ch("ch_silicon_daily").avatarUrl,
            subscriberCount = ch("ch_silicon_daily").subscriberCount,
            isLive = false,
            isShort = false,
            description = "We ran 45-minute sustained gaming, 4K video export, and Geekbench loops side by side with a thermal camera and frame-time analyzer.\n\nChapters:\n00:00 Intro & Methodology\n02:15 Peak Benchmarks\n05:40 45-Min Gaming Stress Test\n10:12 Power Efficiency Curves\n12:50 Final Verdict",
            likeCount = 64_200L,
            category = FeedCategory.TECH,
            watchProgress = 0.25f,
            publishedTimestamp = NOW - 1 * DAY,
            durationMs = 866_000L
        ),
        VideoItem(
            id = "vid_03",
            title = "lofi hip hop radio — beats to code/debug/ship to",
            thumbnailUrl = "https://picsum.photos/seed/mytube_lofi_radio/1280/720",
            duration = "LIVE",
            viewsText = "38K watching",
            uploadedAt = "Streaming now",
            channelId = "ch_midnight_vinyl",
            channelName = ch("ch_midnight_vinyl").name,
            channelAvatarUrl = ch("ch_midnight_vinyl").avatarUrl,
            subscriberCount = ch("ch_midnight_vinyl").subscriberCount,
            isLive = true,
            isShort = false,
            description = "24/7 mellow instrumental beats curated for late-night coding, deep focus, and relaxing evenings.\n\nGrab a warm mug, switch into dark mode, and stay awhile.",
            likeCount = 412_000L,
            category = FeedCategory.LIVE,
            watchProgress = 0f,
            publishedTimestamp = NOW - 1 * HOUR,
            durationMs = 0L
        ),
        VideoItem(
            id = "vid_04",
            title = "Elden Ring Shadow of the Erdtree — No-Hit Boss Rush at Level 1",
            thumbnailUrl = "https://picsum.photos/seed/mytube_elden_boss/1280/720",
            duration = "42:18",
            viewsText = "892K views",
            uploadedAt = "2 days ago",
            channelId = "ch_pixel_quest",
            channelName = ch("ch_pixel_quest").name,
            channelAvatarUrl = ch("ch_pixel_quest").avatarUrl,
            subscriberCount = ch("ch_pixel_quest").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Every major remembrance boss defeated at Rune Level 1 with zero hits taken. Full dodge timings, talisman loadouts, and stamina management commentary included.",
            likeCount = 58_300L,
            category = FeedCategory.GAMING,
            watchProgress = 0.0f,
            publishedTimestamp = NOW - 2 * DAY,
            durationMs = 2_538_000L
        ),
        VideoItem(
            id = "vid_05",
            title = "Deep Stack #148: Why Local-First Apps Feel Instant & How Sync Really Works",
            thumbnailUrl = "https://picsum.photos/seed/mytube_podcast_mic/1280/720",
            duration = "1:24:09",
            viewsText = "164K views",
            uploadedAt = "18 hours ago",
            channelId = "ch_deep_stack",
            channelName = ch("ch_deep_stack").name,
            channelAvatarUrl = ch("ch_deep_stack").avatarUrl,
            subscriberCount = ch("ch_deep_stack").subscriberCount,
            isLive = false,
            isShort = false,
            description = "This week we sit down with distributed systems engineers to unpack CRDTs, optimistic UI updates, SQLite WAL tuning, and why perceived latency matters more than raw server speed.",
            likeCount = 9_150L,
            category = FeedCategory.PODCASTS,
            watchProgress = 0.41f,
            publishedTimestamp = NOW - 18 * HOUR,
            durationMs = 5_049_000L
        ),
        VideoItem(
            id = "vid_06",
            title = "Neon Horizon — Analog Synthwave Live Jam (4K Studio Session)",
            thumbnailUrl = "https://picsum.photos/seed/mytube_synth_jam/1280/720",
            duration = "09:54",
            viewsText = "512K views",
            uploadedAt = "4 days ago",
            channelId = "ch_synth_sessions",
            channelName = ch("ch_synth_sessions").name,
            channelAvatarUrl = ch("ch_synth_sessions").avatarUrl,
            subscriberCount = ch("ch_synth_sessions").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Performed live in one continuous take using a Prophet-6, Juno-106, Roland TR-8S, and stereo tape delay. Mixed for headphones and studio monitors.",
            likeCount = 41_800L,
            category = FeedCategory.MUSIC,
            watchProgress = 0.85f,
            publishedTimestamp = NOW - 4 * DAY,
            durationMs = 594_000L
        ),
        VideoItem(
            id = "vid_07",
            title = "LIVE: Low Earth Orbit 4K Camera Feed — Earth Horizon & ISS Telemetry",
            thumbnailUrl = "https://picsum.photos/seed/mytube_earth_orbit/1280/720",
            duration = "LIVE",
            viewsText = "19K watching",
            uploadedAt = "Streaming now",
            channelId = "ch_orbit_live",
            channelName = ch("ch_orbit_live").name,
            channelAvatarUrl = ch("ch_orbit_live").avatarUrl,
            subscriberCount = ch("ch_orbit_live").subscriberCount,
            isLive = true,
            isShort = false,
            description = "Continuous live Earth observation feed with altitude, orbital velocity, and ground-track telemetry overlays.",
            likeCount = 128_000L,
            category = FeedCategory.LIVE,
            watchProgress = 0f,
            publishedTimestamp = NOW - 2 * HOUR,
            durationMs = 0L
        ),
        VideoItem(
            id = "vid_08",
            title = "Designing Motion Systems That Feel Physical — Material 3 Case Study",
            thumbnailUrl = "https://picsum.photos/seed/mytube_motion_ui/1280/720",
            duration = "16:07",
            viewsText = "342K views",
            uploadedAt = "5 days ago",
            channelId = "ch_frame_rate",
            channelName = ch("ch_frame_rate").name,
            channelAvatarUrl = ch("ch_frame_rate").avatarUrl,
            subscriberCount = ch("ch_frame_rate").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Breaking down spring physics, damping ratios, shared element transitions, and gesture-driven bottom sheets in modern mobile design.",
            likeCount = 27_900L,
            category = FeedCategory.TECH,
            watchProgress = 0f,
            publishedTimestamp = NOW - 5 * DAY,
            durationMs = 967_000L
        ),
        VideoItem(
            id = "vid_09",
            title = "Cyberpunk 2077 Path Tracing Overdrive — OLED 4K 120Hz Showcase",
            thumbnailUrl = "https://picsum.photos/seed/mytube_cyber_oled/1280/720",
            duration = "11:35",
            viewsText = "745K views",
            uploadedAt = "3 days ago",
            channelId = "ch_pixel_quest",
            channelName = ch("ch_pixel_quest").name,
            channelAvatarUrl = ch("ch_pixel_quest").avatarUrl,
            subscriberCount = ch("ch_pixel_quest").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Exploring Night City in pouring rain with full path tracing, DLSS Ray Reconstruction, and calibrated HDR tone mapping.",
            likeCount = 38_400L,
            category = FeedCategory.GAMING,
            watchProgress = 0.14f,
            publishedTimestamp = NOW - 3 * DAY,
            durationMs = 695_000L
        ),
        VideoItem(
            id = "vid_10",
            title = "Midnight Jazz Piano Trio — Rainy Tokyo Rooftop Session",
            thumbnailUrl = "https://picsum.photos/seed/mytube_jazz_rain/1280/720",
            duration = "54:12",
            viewsText = "1.9M views",
            uploadedAt = "2 weeks ago",
            channelId = "ch_midnight_vinyl",
            channelName = ch("ch_midnight_vinyl").name,
            channelAvatarUrl = ch("ch_midnight_vinyl").avatarUrl,
            subscriberCount = ch("ch_midnight_vinyl").subscriberCount,
            isLive = false,
            isShort = false,
            description = "An intimate acoustic trio recording captured on ribbon mics above Shibuya as midnight rain taps against the glass.",
            likeCount = 112_000L,
            category = FeedCategory.MUSIC,
            watchProgress = 0f,
            publishedTimestamp = NOW - 14 * DAY,
            durationMs = 3_252_000L
        ),
        VideoItem(
            id = "vid_11",
            title = "Kotlin Coroutines & Flow Mistakes Every Senior Android Engineer Fixes",
            thumbnailUrl = "https://picsum.photos/seed/mytube_kotlin_flow/1280/720",
            duration = "21:14",
            viewsText = "198K views",
            uploadedAt = "8 hours ago",
            channelId = "ch_android_lab",
            channelName = ch("ch_android_lab").name,
            channelAvatarUrl = ch("ch_android_lab").avatarUrl,
            subscriberCount = ch("ch_android_lab").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Practical patterns for structured concurrency, `stateIn(WhileSubscribed(5_000))`, avoiding `CancellationException` swallowing, and leak-free lifecycle collection in Compose.",
            likeCount = 15_600L,
            category = FeedCategory.TECH,
            watchProgress = 0f,
            publishedTimestamp = NOW - 8 * HOUR,
            durationMs = 1_274_000L
        ),
        VideoItem(
            id = "vid_12",
            title = "Deep Stack #147: The Future of Mobile GPUs, Ray Tracing & Battery Life",
            thumbnailUrl = "https://picsum.photos/seed/mytube_gpu_pod/1280/720",
            duration = "1:08:44",
            viewsText = "92K views",
            uploadedAt = "6 days ago",
            channelId = "ch_deep_stack",
            channelName = ch("ch_deep_stack").name,
            channelAvatarUrl = ch("ch_deep_stack").avatarUrl,
            subscriberCount = ch("ch_deep_stack").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Tile-based deferred rendering, Vulkan 1.4 pipelines, and why memory bandwidth dominates smartphone thermal budgets.",
            likeCount = 5_400L,
            category = FeedCategory.PODCASTS,
            watchProgress = 0f,
            publishedTimestamp = NOW - 6 * DAY,
            durationMs = 4_124_000L
        ),
        VideoItem(
            id = "vid_13",
            title = "LIVE: World Esports Championship — Grand Finals Stage Feed",
            thumbnailUrl = "https://picsum.photos/seed/mytube_esports_live/1280/720",
            duration = "LIVE",
            viewsText = "124K watching",
            uploadedAt = "Streaming now",
            channelId = "ch_pixel_quest",
            channelName = ch("ch_pixel_quest").name,
            channelAvatarUrl = ch("ch_pixel_quest").avatarUrl,
            subscriberCount = ch("ch_pixel_quest").subscriberCount,
            isLive = true,
            isShort = false,
            description = "Live broadcast of the Grand Finals best-of-five series with instant replays, player cams, and tactical breakdown between maps.",
            likeCount = 87_200L,
            category = FeedCategory.LIVE,
            watchProgress = 0f,
            publishedTimestamp = NOW - 45 * 60_000L,
            durationMs = 0L
        ),
        VideoItem(
            id = "vid_14",
            title = "Acoustic Guitar Fingerpicking — Sunset Canyon Sessions",
            thumbnailUrl = "https://picsum.photos/seed/mytube_acoustic_canyon/1280/720",
            duration = "06:48",
            viewsText = "430K views",
            uploadedAt = "9 days ago",
            channelId = "ch_synth_sessions",
            channelName = ch("ch_synth_sessions").name,
            channelAvatarUrl = ch("ch_synth_sessions").avatarUrl,
            subscriberCount = ch("ch_synth_sessions").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Recorded outdoors at golden hour with stereo condenser microphones and zero overdubs. Standard tuning, capo on 3rd fret.",
            likeCount = 31_700L,
            category = FeedCategory.MUSIC,
            watchProgress = 0f,
            publishedTimestamp = NOW - 9 * DAY,
            durationMs = 408_000L
        ),
        VideoItem(
            id = "vid_15",
            title = "Inside Modern Display Calibration: OLED, Mini-LED & True Black #0F0F0F",
            thumbnailUrl = "https://picsum.photos/seed/mytube_oled_panel/1280/720",
            duration = "17:29",
            viewsText = "618K views",
            uploadedAt = "1 week ago",
            channelId = "ch_silicon_daily",
            channelName = ch("ch_silicon_daily").name,
            channelAvatarUrl = ch("ch_silicon_daily").avatarUrl,
            subscriberCount = ch("ch_silicon_daily").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Why `#0F0F0F` dark mode looks cleaner than pure `#000000` on OLED displays, avoiding purple smear while preserving contrast ratio and battery savings.",
            likeCount = 44_900L,
            category = FeedCategory.TECH,
            watchProgress = 0.78f,
            publishedTimestamp = NOW - 7 * DAY,
            durationMs = 1_049_000L
        ),
        VideoItem(
            id = "vid_16",
            title = "Hollow Knight Silksong Combat Analysis — Every Frame Breakdown",
            thumbnailUrl = "https://picsum.photos/seed/mytube_indie_game/1280/720",
            duration = "19:52",
            viewsText = "1.05M views",
            uploadedAt = "11 days ago",
            channelId = "ch_pixel_quest",
            channelName = ch("ch_pixel_quest").name,
            channelAvatarUrl = ch("ch_pixel_quest").avatarUrl,
            subscriberCount = ch("ch_pixel_quest").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Frame-by-frame animation timing, healing risk-reward curves, and vertical level design breakdowns.",
            likeCount = 72_100L,
            category = FeedCategory.GAMING,
            watchProgress = 0f,
            publishedTimestamp = NOW - 11 * DAY,
            durationMs = 1_192_000L
        ),
        VideoItem(
            id = "vid_17",
            title = "Deep Stack #146: Audio Engineering for Streaming Codecs (Opus vs AAC)",
            thumbnailUrl = "https://picsum.photos/seed/mytube_audio_wave/1280/720",
            duration = "58:31",
            viewsText = "74K views",
            uploadedAt = "12 days ago",
            channelId = "ch_deep_stack",
            channelName = ch("ch_deep_stack").name,
            channelAvatarUrl = ch("ch_deep_stack").avatarUrl,
            subscriberCount = ch("ch_deep_stack").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Psychoacoustic masking, bitrate ladders, and why Opus dominates adaptive streaming at low bitrates.",
            likeCount = 4_820L,
            category = FeedCategory.PODCASTS,
            watchProgress = 0f,
            publishedTimestamp = NOW - 12 * DAY,
            durationMs = 3_511_000L
        ),
        VideoItem(
            id = "vid_18",
            title = "Clean Architecture Without Over-Engineering — Practical Android Guide",
            thumbnailUrl = "https://picsum.photos/seed/mytube_clean_arch/1280/720",
            duration = "15:08",
            viewsText = "265K views",
            uploadedAt = "2 days ago",
            channelId = "ch_android_lab",
            channelName = ch("ch_android_lab").name,
            channelAvatarUrl = ch("ch_android_lab").avatarUrl,
            subscriberCount = ch("ch_android_lab").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Keep your domain layer pure, your repositories swappable, and avoid pointless boilerplate mappers when a feature doesn't need them.",
            likeCount = 22_300L,
            category = FeedCategory.TECH,
            watchProgress = 0f,
            publishedTimestamp = NOW - 2 * DAY + 3 * HOUR,
            durationMs = 908_000L
        ),
        VideoItem(
            id = "vid_19",
            title = "Atmospheric Drum & Bass Mix — Late Night Highway Drive",
            thumbnailUrl = "https://picsum.photos/seed/mytube_night_drive/1280/720",
            duration = "38:45",
            viewsText = "910K views",
            uploadedAt = "3 weeks ago",
            channelId = "ch_midnight_vinyl",
            channelName = ch("ch_midnight_vinyl").name,
            channelAvatarUrl = ch("ch_midnight_vinyl").avatarUrl,
            subscriberCount = ch("ch_midnight_vinyl").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Smooth rolling breaks, warm sub bass, and nostalgic liquid pads mixed live on vinyl and digital decks.",
            likeCount = 67_500L,
            category = FeedCategory.MUSIC,
            watchProgress = 0.32f,
            publishedTimestamp = NOW - 21 * DAY,
            durationMs = 2_325_000L
        ),
        VideoItem(
            id = "vid_20",
            title = "LIVE: Tech News Desk — Live Q&A, Benchmarks & Android Releases",
            thumbnailUrl = "https://picsum.photos/seed/mytube_tech_desk/1280/720",
            duration = "LIVE",
            viewsText = "11.4K watching",
            uploadedAt = "Streaming now",
            channelId = "ch_silicon_daily",
            channelName = ch("ch_silicon_daily").name,
            channelAvatarUrl = ch("ch_silicon_daily").avatarUrl,
            subscriberCount = ch("ch_silicon_daily").subscriberCount,
            isLive = true,
            isShort = false,
            description = "Weekly live stream answering viewer questions on flagship silicon, Android tooling, camera sensors, and custom app setups.",
            likeCount = 16_900L,
            category = FeedCategory.LIVE,
            watchProgress = 0f,
            publishedTimestamp = NOW - 90 * 60_000L,
            durationMs = 0L
        ),
        VideoItem(
            id = "vid_21",
            title = "Mastering Retro Shaders & CRT Scanlines in Modern Game Engines",
            thumbnailUrl = "https://picsum.photos/seed/mytube_crt_shader/1280/720",
            duration = "23:16",
            viewsText = "304K views",
            uploadedAt = "6 hours ago",
            channelId = "ch_frame_rate",
            channelName = ch("ch_frame_rate").name,
            channelAvatarUrl = ch("ch_frame_rate").avatarUrl,
            subscriberCount = ch("ch_frame_rate").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Writing GLSL phosphor masks, chromatic aberration, and barrel distortion shaders that run smoothly at 120fps on mobile GPUs.",
            likeCount = 24_100L,
            category = FeedCategory.GAMING,
            watchProgress = 0f,
            publishedTimestamp = NOW - 6 * HOUR,
            durationMs = 1_396_000L
        ),
        VideoItem(
            id = "vid_22",
            title = "Deep Stack #149: Building Calm, Fast Personal Software in 2026",
            thumbnailUrl = "https://picsum.photos/seed/mytube_calm_soft/1280/720",
            duration = "51:20",
            viewsText = "48K views",
            uploadedAt = "12 hours ago",
            channelId = "ch_deep_stack",
            channelName = ch("ch_deep_stack").name,
            channelAvatarUrl = ch("ch_deep_stack").avatarUrl,
            subscriberCount = ch("ch_deep_stack").subscriberCount,
            isLive = false,
            isShort = false,
            description = "A candid conversation on craftsmanship, personal utilities, minimalist interfaces, and building apps you genuinely enjoy using every day.",
            likeCount = 3_950L,
            category = FeedCategory.PODCASTS,
            watchProgress = 0f,
            publishedTimestamp = NOW - 12 * HOUR,
            durationMs = 3_080_000L
        ),
        VideoItem(
            id = "vid_23",
            title = "Modular Synth Ambient Patch — Morning Fog Over Kyoto",
            thumbnailUrl = "https://picsum.photos/seed/mytube_modular_synth/1280/720",
            duration = "12:04",
            viewsText = "185K views",
            uploadedAt = "16 hours ago",
            channelId = "ch_synth_sessions",
            channelName = ch("ch_synth_sessions").name,
            channelAvatarUrl = ch("ch_synth_sessions").avatarUrl,
            subscriberCount = ch("ch_synth_sessions").subscriberCount,
            isLive = false,
            isShort = false,
            description = "Generative Eurorack textures built around dual granular processors and tape-emulated reverb.",
            likeCount = 14_300L,
            category = FeedCategory.MUSIC,
            watchProgress = 0f,
            publishedTimestamp = NOW - 16 * HOUR,
            durationMs = 724_000L
        ),
        VideoItem(
            id = "vid_24",
            title = "Orbital Camera Tour: Nighttime City Lights Seen from Space (4K)",
            thumbnailUrl = "https://picsum.photos/seed/mytube_night_earth/1280/720",
            duration = "08:50",
            viewsText = "2.4M views",
            uploadedAt = "5 days ago",
            channelId = "ch_orbit_live",
            channelName = ch("ch_orbit_live").name,
            channelAvatarUrl = ch("ch_orbit_live").avatarUrl,
            subscriberCount = ch("ch_orbit_live").subscriberCount,
            isLive = false,
            isShort = false,
            description = "A breathtaking timelapse crossing Europe, the Nile Delta, India, and East Asia beneath aurora ribbons and thin atmospheric airglow.",
            likeCount = 196_000L,
            category = FeedCategory.TECH,
            watchProgress = 0f,
            publishedTimestamp = NOW - 5 * DAY + 5 * HOUR,
            durationMs = 530_000L
        )
    )

    private val streamPool: List<StreamData> = listOf(
        StreamData(
            videoId = "pool_hls_mux",
            videoUrl = Streams.MUX_BBB_HLS,
            audioUrl = null,
            qualities = listOf("Auto", "1080p", "720p", "480p"),
            captionsAvailable = true
        ),
        StreamData(
            videoId = "pool_hls_apple",
            videoUrl = Streams.APPLE_BIPBOP_FMP4,
            audioUrl = null,
            qualities = listOf("Auto", "1080p", "720p", "480p"),
            captionsAvailable = true
        ),
        StreamData(
            videoId = "pool_hls_tears",
            videoUrl = Streams.TEARS_OF_STEEL_HLS,
            audioUrl = null,
            qualities = listOf("Auto", "1080p", "720p", "480p"),
            captionsAvailable = true
        ),
        StreamData(
            videoId = "pool_dash_angel",
            videoUrl = Streams.SHAKA_ANGEL_DASH,
            audioUrl = null,
            qualities = listOf("Auto", "1080p", "720p", "480p"),
            captionsAvailable = true
        ),
        StreamData(
            videoId = "pool_dash_sintel",
            videoUrl = Streams.SHAKA_SINTEL_DASH,
            audioUrl = null,
            qualities = listOf("Auto", "1080p", "720p", "480p"),
            captionsAvailable = true
        ),
        StreamData(
            videoId = "pool_mp4_sintel",
            videoUrl = Streams.SINTEL_TRAILER_MP4,
            audioUrl = null,
            qualities = listOf("Auto", "720p", "480p"),
            captionsAvailable = false
        ),
        StreamData(
            videoId = "pool_hls_shaka_bbb",
            videoUrl = Streams.SHAKA_BBB_HLS,
            audioUrl = null,
            qualities = listOf("Auto", "1080p", "720p", "480p"),
            captionsAvailable = true
        ),
        StreamData(
            videoId = "pool_mp4_oceans",
            videoUrl = Streams.OCEANS_MP4,
            audioUrl = null,
            qualities = listOf("Auto", "720p", "480p"),
            captionsAvailable = false
        ),
        StreamData(
            videoId = "pool_dash_tears",
            videoUrl = Streams.WVMEDIA_TEARS_DASH,
            audioUrl = null,
            qualities = listOf("Auto", "1080p", "720p", "480p"),
            captionsAvailable = false
        ),
        StreamData(
            videoId = "pool_mp4_bunny",
            videoUrl = Streams.BUNNY_TRAILER_MP4,
            audioUrl = null,
            qualities = listOf("Auto", "720p", "480p"),
            captionsAvailable = false
        ),
        StreamData(
            videoId = "pool_hls_bipbop16x9",
            videoUrl = Streams.APPLE_BIPBOP_16X9,
            audioUrl = null,
            qualities = listOf("Auto", "1080p", "720p", "480p"),
            captionsAvailable = true
        ),
        StreamData(
            videoId = "pool_mp4_dizzy",
            videoUrl = Streams.DIZZY_TX3G_MP4,
            audioUrl = null,
            qualities = listOf("Auto", "720p", "480p"),
            captionsAvailable = true
        ),
        StreamData(
            videoId = "pool_mp4_flower",
            videoUrl = Streams.FLOWER_MP4,
            audioUrl = null,
            qualities = listOf("Auto", "720p", "480p"),
            captionsAvailable = false
        ),
        StreamData(
            videoId = "pool_mp4_bbb320",
            videoUrl = Streams.BBB_320_MP4,
            audioUrl = null,
            qualities = listOf("Auto", "480p"),
            captionsAvailable = false
        )
    )

    fun streamFor(videoId: String): StreamData {
        val index = videos.indexOfFirst { it.id == videoId }.takeIf { it >= 0 } ?: 0
        return streamPool[index % streamPool.size].copy(videoId = videoId)
    }

    private val baseComments: List<CommentItem> = listOf(
        CommentItem(
            id = "c_01",
            authorName = "@kiran_dev",
            authorAvatarUrl = "https://picsum.photos/seed/cmt_kiran/120/120",
            text = "That single-surface transition into the mini-player feels legitimately smoother than half the native apps on my phone. Clean architecture paying off!",
            timeAgo = "2 hours ago",
            likeCount = 428,
            replyCount = 19
        ),
        CommentItem(
            id = "c_02",
            authorName = "@maya_creates",
            authorAvatarUrl = "https://picsum.photos/seed/cmt_maya/120/120",
            text = "The subtle #0F0F0F contrast on OLED is such a massive difference. No harsh glare when watching late at night.",
            timeAgo = "5 hours ago",
            likeCount = 214,
            replyCount = 8
        ),
        CommentItem(
            id = "c_03",
            authorName = "@arjun_pixel",
            authorAvatarUrl = "https://picsum.photos/seed/cmt_arjun/120/120",
            text = "Pressing and holding for 2x speed is the single best gesture added to video players in the last five years. Instant muscle memory.",
            timeAgo = "1 day ago",
            likeCount = 612,
            replyCount = 31
        ),
        CommentItem(
            id = "c_04",
            authorName = "@elena_synth",
            authorAvatarUrl = "https://picsum.photos/seed/cmt_elena/120/120",
            text = "Timestamps in the description are appreciated! Watched the whole thing straight through while commuting.",
            timeAgo = "1 day ago",
            likeCount = 97,
            replyCount = 4
        ),
        CommentItem(
            id = "c_05",
            authorName = "@dev_rohan",
            authorAvatarUrl = "https://picsum.photos/seed/cmt_rohan/120/120",
            text = "Can't wait for Phase 2 backend integration on top of this UI shell. Solid Media3 foundation!",
            timeAgo = "2 days ago",
            likeCount = 305,
            replyCount = 12
        ),
        CommentItem(
            id = "c_06",
            authorName = "@noah_builds",
            authorAvatarUrl = "https://picsum.photos/seed/cmt_noah/120/120",
            text = "Subtle haptic feedback on the Subscribe button and the vertical brightness/volume bars in fullscreen really nail the details.",
            timeAgo = "3 days ago",
            likeCount = 156,
            replyCount = 6
        ),
        CommentItem(
            id = "c_07",
            authorName = "@sora_ui",
            authorAvatarUrl = "https://picsum.photos/seed/cmt_sora/120/120",
            text = "That shimmer skeleton while refreshing makes the perceived speed feel instant. Great polish.",
            timeAgo = "4 days ago",
            likeCount = 89,
            replyCount = 2
        )
    )

    fun commentsFor(videoId: String): List<CommentItem> {
        val offset = kotlin.math.abs(videoId.hashCode()) % baseComments.size
        return (baseComments.indices).map { i ->
            val comment = baseComments[(i + offset) % baseComments.size]
            comment.copy(id = "${videoId}_${comment.id}")
        }
    }
}

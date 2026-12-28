# MyTube (Android) — Phase 1

A high-performance personal Android video streaming app built with **Kotlin**, **Jetpack Compose (Material 3)**, **Clean Architecture (MVVM)**, **Hilt**, **Coil 3**, and **AndroidX Media3 (ExoPlayer)**.

## App Identity
- **`applicationId` / `namespace`:** `com.mytube.copy` *(installs independently alongside `com.mytube.player` — keep this for all future builds)*
- **Visible App Name (`app_name`):** `MyTube`

## Phase 1 Highlights
- **True YouTube Dark Mode UI** (`#0F0F0F` background, `#272727` elevated surfaces/chips, `#FF0033` accent)
- **Clean Architecture + Hilt DI**
  - `domain/model/`: `VideoItem`, `CommentItem`, `StreamData`, `ChannelItem`, `PlayerState`, `FeedCategory`
  - `domain/repository/`: `YouTubeRepository`
  - `data/repository/`: `MockYouTubeRepositoryImpl` with 24 rich mock videos across Tech, Gaming, Music, Podcasts, and Live backed by public HLS/DASH/MP4 sample streams
- **Core Navigation & Screens**
  - **Home**: Collapsing top bar, sticky category filter chips with `animateItem()`, pull-to-refresh, shimmer skeletons, 16:9 Coil thumbnails with duration/`LIVE` badge & watch progress bar, 3-dot overflow menu
  - **Subscriptions**: Horizontal channel avatar strip with unread dots & filtered feed
  - **You / Library**: Reactive Watch History, Watch Later, and Liked Videos playlists
  - **Search**: Auto-focused search bar, recent history management, matching channel cards + video results
  - **Watch Page**: Expandable Description bottom sheet, Subscribe toggle with haptics, Like/Dislike pill, Share/Save/Speed actions, Comments preview + interactive Comments bottom sheet with composer, Up Next feed
- **Media3 ExoPlayer Overlay & Gestures**
  - Single reusable `TextureView` `PlayerView` morphed seamlessly between Expanded, Fullscreen, Draggable Mini-Player, and Picture-in-Picture (PiP)
  - Double-tap left/right seek (`-10s` / `+10s`) with ripple indicator
  - Vertical swipe left/right in fullscreen for brightness & volume HUD bars
  - Long-press anywhere for temporary `2.0x` playback speed pill
  - Single-tap controls with Autoplay, Captions, Quality (`Auto`/`1080p`/`720p`/`480p`), Speed (`0.5x`–`2.0x`), PiP, and Fullscreen rotation
  - System PiP with `Play/Pause` and `Next` `RemoteAction` controls + `MediaSession`

## Phase 2 Highlights (Local-First & Auth Sync)
- **Room Database (`MyTubeDatabase`)**: Persistent tables for `cached_videos`, `watch_history` (with `lastPlaybackPositionMs` / `totalDurationMs`), `saved_playlists` (`WATCH_LATER`, `LIKED`), `subscribed_channels`, and `search_history`
- **Stale-While-Revalidate (`CachingYouTubeRepositoryImpl`)**: Instant 0ms cold-start feed emissions from Room `Flow` while refreshing quietly in the background without flicker
- **Jetpack DataStore (`UserPreferencesManager`)**: Persists `isLoggedIn`, account display metadata, `defaultPlaybackQuality`, `autoplayEnabled`, and `defaultPlaybackSpeed`
- **Google Account Login (`AccountBottomSheet` & `GoogleLoginScreen`)**: Interactive `WebView` with Mobile Chrome `User-Agent`, JS/DOM Storage, automatic YouTube session cookie detection (`SID`, `HSID`, `SSID`, `SAPISID`), `CookieManager.flush()`, refresh check, and clean sign-out

## Phase 3 Highlights (Brave-Style Ad-Blocking & Shields)
- **Modular Engine (`AdBlockEngine` / `BraveStyleAdBlockEngine`)**: High-speed, lock-free domain suffix `HashSet` lookup (`||doubleclick.net^`), URL path/query matching (`/pagead/`, `/api/stats/ads`, `ad_type=`, `oad=`, `ctier=`, `&adformat=`, `ptracking`), and `@@` whitelist overrides protecting legitimate `googlevideo.com` streams
- **YouTube Anti-Ad Scriptlet (`YouTubeScriptletProvider`)**: Dynamic JS injector pruning `adPlacements`, `playerAds`, `adSlots`, and `instreamVideoAdRenderer` from `/youtubei/v1/player` (`fetch`/`XHR`) and `ytInitialPlayerResponse`, plus cosmetic CSS & residual ad skip observer
- **Reusable `ShieldedWebViewClient`**: Intercepts requests returning empty responses, injects YouTube scriptlets, and persists blocked counts to DataStore
- **Auto-Updating Filter Lists (`FilterRepository` + `FilterListUpdateWorker`)**: Offline baseline (`assets/default_filters.txt`), validated OkHttp syncs (EasyList, uBlock Origin, Peter Lowe's list, plus custom remote URL), atomic replacement, and 12-hour `WorkManager` periodic updates
- **MyTube Shields UI**: Toggle switch, live blocked counter, active rule count, last-updated timestamp, and **Update Filters Now** button inside `AccountBottomSheet`

## Build & Test
```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

### Requirements
- Android Studio Ladybug / newer (or JDK 17+)
- Android SDK 35 (`compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`)

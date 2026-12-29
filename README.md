# MyTube (`v3.1.0`)

A lightweight, clean-architecture Android video streaming client built with **Kotlin**, **Jetpack Compose (Material 3)**, **Media3 ExoPlayer**, **`NewPipeExtractor`**, **`android-youtube-player`**, **Room**, **DataStore**, and **Hilt**.

> **Package ID:** `com.mytube.copy` (installs independently alongside other MyTube builds)  
> **App Name:** `MyTube`  
> **Min SDK:** 26 (Android 8.0+) • **Target SDK:** 35 (Android 15)

---

## Key Features in `v3.1.0`

- **Clean `NewPipeExtractor` Backend** — Zero hidden WebViews, zero fragile custom JSON scrapers, and zero ad-blocking filter lists. Uses `ServiceList.YouTube` (`Trending` kiosk + `SearchExtractor` with `Page` continuation tokens) for fast native feeds and infinite scroll.
- **Hybrid Playback (Media3 + IFrame Fallback)** — Plays high-quality MP4 video-only + `m4a`/`mp4a` audio streams via Media3 `MergingMediaSource` (on a `TextureView` surface for smooth Compose gestures/mini-player/PiP). If a video is restricted or ExoPlayer doesn't start within **4 seconds**, it automatically switches to PierfrancescoSoffritti's **`android-youtube-player`** (`YouTubePlayerView`).
- **One-Click In-App GitHub Auto-Updater** — Checks `rohanyadav963/MyTube-Android` GitHub Releases silently every 12 hours (or manually via **Account & Settings → Check Updates**), downloads the APK with live progress (`0% → 100%`), and launches Android's installer safely via `FileProvider`.
- **Offline-First Persistence** — Instant cold start with Room caching (`cached_videos`), persistent Watch History with thumbnail progress bars, Liked Videos, Watch Later, Subscribed Channels, Search History, and Jetpack DataStore preferences.
- **Automatic Storage Hygiene** — Caps Coil image cache at **80 MB**, media temp cache at **100 MB**, Room history at **200** rows, and cached home feed at **100** rows. Includes a manual **Clear Cache** button that keeps you signed in.
- **Google Account Login Sync** — Optional `CookieManager`-backed Google sign-in sheet (`Account & Settings → Sign in with Google`).

---

## Project Structure

```text
app/src/main/java/com/mytube/copy/
├── MainActivity.kt               # Edge-to-edge host, Navigation, PiP, UpdateDialog & AccountSheet
├── MyTubeApplication.kt          # Hilt app, NewPipe.init(), Coil 80 MB cache & daily cleanup worker
├── data/
│   ├── cache/                    # Automatic storage caps & WorkManager daily cleanup
│   ├── local/                    # Room database, DAOs, entities, mappers & DataStore preferences
│   ├── newpipe/                  # OkHttpDownloaderImpl adapter for NewPipeExtractor
│   ├── repository/               # CachingYouTubeRepositoryImpl + NewPipeYouTubeRepositoryImpl
│   └── updater/                  # GitHubAppUpdater (check, download APK, FileProvider install)
├── di/                           # Hilt modules (Database, Network, Player, Repository)
├── domain/
│   ├── model/                    # VideoItem, ChannelItem, CommentItem, StreamData, FeedCategory
│   └── repository/               # YouTubeRepository interface
└── ui/
    ├── account/                  # AccountBottomSheet, AccountViewModel, GoogleLoginScreen
    ├── components/               # VideoCard, CompactVideoCard, ShimmerVideoCard, Logo, Chips
    ├── home/                     # HomeScreen, HomeUiState, HomeViewModel
    ├── library/                  # LibraryScreen (History, Liked, Watch Later) & ViewModel
    ├── navigation/               # AppRoutes, TopLevelDestination, MyTubeBottomBar
    ├── player/                   # PlayerOverlay, VideoSurface, YouTubeIFrameSurface, Media3PlayerEngine
    ├── search/                   # SearchScreen, history chips & infinite pagination
    ├── state/                    # UserLibraryStore backed by Room persistence
    ├── subscriptions/            # SubscriptionsScreen & ViewModel
    ├── theme/                    # Material 3 YouTube Dark theme colors & typography
    ├── updater/                  # UpdateDialog (release notes + live download progress)
    ├── util/                     # Shared formatting helpers
    └── watch/                    # WatchScreen, CommentsBottomSheet, DescriptionBottomSheet
```

---

## Where to Make Common Changes

| What you want to change | File to edit |
|---|---|
| App colors, dark theme, or red accent | [`ui/theme/Color.kt`](app/src/main/java/com/mytube/copy/ui/theme/Color.kt), [`Theme.kt`](app/src/main/java/com/mytube/copy/ui/theme/Theme.kt) |
| Category chips or default queries | [`domain/model/FeedCategory.kt`](app/src/main/java/com/mytube/copy/domain/model/FeedCategory.kt), [`NewPipeYouTubeRepositoryImpl.kt`](app/src/main/java/com/mytube/copy/data/repository/NewPipeYouTubeRepositoryImpl.kt) |
| ExoPlayer buffering, quality, or fallback timeout | [`Media3PlayerEngine.kt`](app/src/main/java/com/mytube/copy/ui/player/Media3PlayerEngine.kt), [`PlayerViewModel.kt`](app/src/main/java/com/mytube/copy/ui/player/PlayerViewModel.kt) (`IFRAME_WATCHDOG_TIMEOUT_MS`) |
| GitHub repo target for auto-updater | [`data/updater/GitHubAppUpdater.kt`](app/src/main/java/com/mytube/copy/data/updater/GitHubAppUpdater.kt) (`REPO_OWNER` / `REPO_NAME`) |
| Cache size limits (Coil / Media / Room) | [`data/cache/CacheCleanupManager.kt`](app/src/main/java/com/mytube/copy/data/cache/CacheCleanupManager.kt) |
| App version (`versionCode` / `versionName`) | [`app/build.gradle.kts`](app/build.gradle.kts) |

---

## Build & Test Commands

```bash
# Run all JVM unit tests
./gradlew testDebugUnitTest --no-daemon

# Build signed release APK (minified with R8)
./gradlew assembleRelease --no-daemon

# Release output path
# app/build/outputs/apk/release/app-release.apk
```

### Publishing a Release
Tagging and pushing `vX.Y.Z` triggers `.github/workflows/android-release.yml`, which runs all unit tests, builds the signed release APK, and publishes it to **GitHub Releases** (picked up automatically by the in-app updater).

```bash
git tag -a v3.1.0 -m "MyTube v3.1.0"
git push origin main --tags
```

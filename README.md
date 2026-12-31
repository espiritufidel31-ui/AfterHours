# AfterHours 0.2.10 Syllable-Segment Preview

This revision extends the existing 0.2.9 karaoke implementation without creating
parallel lyric models or duplicating screen components. Enhanced LRC timed chunks
are parsed with their exact spacing; the UI groups them into natural visual words
and progressively reveals each timestamped chunk. A chunk may represent a whole
word **or** a syllable; real syllable syncing requires syllable-granular timing.

**Verified:** isolated Kotlin parser and word-grouping smoke checks passed.
**Not verified:** full Android Gradle build, device playback, and lyric-provider
availability. This ZIP intentionally omits the 35 MB third-party extractor source
archive and the development debug keystore because the former is build-unneeded
and publishing the latter is unsafe. Gradle uses its generated debug key.
That means an APK built on GitHub may not install over an older differently
signed preview APK. Back up app-private data before considering uninstall.

To upload to GitHub: unzip and commit all files **inside** this AfterHours folder
at the repository root so that settings.gradle.kts and app/ are root-level.
GitHub Actions workflow: .github/workflows/android-preview.yml.

---

# AfterHours v0.2.9 preview source

## Riff-inspired refresh: immersive lyrics and cleaner navigation

This update extends the existing AfterHours Kotlin/Jetpack Compose application. It is an original native Android implementation inspired by Riff's restrained layout and dynamic album atmosphere; **no Riff source code or assets were copied**. Lyricsfile 1.0 format documentation is CC0 and still a draft.

- The previous bordered inline Lyrics panel is replaced by a dedicated dark immersive lyric view, opened with **Lyrics** in Now Playing. Previous and upcoming lines fade into the background. If timestamps support it, a sung word fills progressively; without word timings it falls back to line-synced/unsynced text. Actual syllable-level accuracy requires syllable-level timestamps and is not claimed.
- Import lyric files and shift lyric timing (±100 ms/reset) via the lyric view's **•••** menu. New **Retry lyrics lookup** refreshes automatic metadata while preserving imported lyrics.
- New Lyricsfile parser can read `lyricsfile` YAML fields (`lines[].words`, `start_ms`, `end_ms`) returned by newer LRCLIB APIs, in addition to the existing AMLL TTML and LRC fallback. The old cache can upgrade to richer timing on a bounded schedule.
- Search now defaults to an uncomplicated field with **local songs first**, relevance-based ranking and search provider options behind the sliders icon. YouTube remains the original default; provider access and terms are unchanged.
- Bottom navigation has **Home / Search / Library / More**. More retains Downloads, Music Party, Settings and Skater Mode. Visualizer and SmartPlay remain available.
- Preserves the preview application ID `app.afterhours.music.v2`, preview signing configuration, Room database schema, settings, audio cache and other library state. Debug version code is now **11** and version name **0.2.9-preview**.

### Build and test

This source ZIP is **not a compiled APK**. The actual Android Gradle build and a physical-phone test **have not been run in the current environment** because the Android SDK is not installed. The Lyricsfile parser and search ranker passed isolated Kotlin smoke checks, but full Compose compilation, playback, online lyrics availability and UX still require verification.

Open the project folder in Android Studio with Android SDK Platform 35 and JDK 17, then run:

```bash
bash gradlew :app:assembleDebug :app:testDebugUnitTest --no-daemon
```

To build through GitHub from a phone, extract and commit the **contents** of the project to a private or explicitly approved repository (not the ZIP itself), then use **Actions > AfterHours Android preview > Run workflow**. Find the compiled debug APK in the workflow artifact. This repository includes a development preview signing key and a large vendored component, so inspect it before sharing publicly.

**Recommended QA:** compare word-timed/line-timed/unsynced songs, check background playback and queue, retry/import menu, search provider filtering, offline search, landscape/small displays, then install over your existing v2 preview (same signing key) without uninstalling. Avoid claiming word or syllable sync for tracks without real timing data.

---

# AfterHours v0.2.8 preview source

## v0.2.8 changes — artwork and visual refresh

- Reworked **Now Playing** with artwork-derived ambient color, a more spacious cover-first layout, soft cover shadow, a quieter title hierarchy, and a clear **Cover / Lyrics / Visualizer** selector. The existing karaoke synchronization, NextGenVisualizer, player actions, and queue are intact.
- Refreshed **Home** with a personalized greeting, a prominent recently playing card, functional discovery/import/skater shortcuts, and music recommendations above listening statistics. The floating mini-player is more compact and polished.
- Added source-aware artwork resolution: YouTube thumbnails try real max-resolution and standard-definition image URLs, detect tiny fallback images, and retreat to the original URL if necessary. Audius/local/Party artwork URLs are not altered. The previous 1200px decode request alone could not sharpen an already tiny source.
- Added artwork-source unit tests. This is an original Compose UI update inspired by broad design patterns in ArchiveTune and contemporary music apps; no ArchiveTune GPL source code or branded assets were copied.
- Preserved application ID, development signing key, themes, Room database schema, offline playback, SmartPlay, Party Mode, lyrics, and the visualizer. Preview version code **10**; requires building and phone testing.
- Bundled a manually triggered GitHub Actions debug-APK workflow for users building from a phone or browser.

## v0.2.7 changes

- Added **Minimalist Ivory**, a fourth bright theme inspired by the white/charcoal music-player reference.
- Added **NextGenVisualizer**'s original FFT circle, RGB, waveform, and bar painters as a vendored Apache-2.0 module. On Now Playing, choose **Visualizer**; select Circle RGB, Aurora, Bars, or Wave in Settings. Android requests `RECORD_AUDIO` only after the user selects Enable visualizer. Captures the app's own Media3 audio session, not a microphone recording; stops when the visualizer pauses or leaves the screen.
- Added **AMLL TTML word-synchronized lyrics** lookup before the LRCLIB fallback, with strict title/artist matching and a seven-day negative check cache. Enhanced LRC and imported TTML files now preserve genuine word timestamps. Words progressively illuminate as playback advances; line-only sources remain line-synchronized.
- Now Playing artwork requests a larger decode (up to 1200px, source permitting) while list thumbnails stay small. Audius prefers its 1000px artwork when available; cover disk cache increased to 96 MB. These improvements cannot create detail absent from low-resolution originals.
- Preserved app ID, preview signing key, settings, Room schema, Party Mode, offline playback, and SmartPlay behavior. Version code 9, version name 0.2.7. There is no new APK until a successful Android SDK build.

**Build:** Android SDK Platform 35, Gradle 8.9, full JDK 17+, and internet for dependency sync. Run `bash gradlew :app:assembleDebug :app:testDebugUnitTest`. Output: `app/build/outputs/apk/debug/app-debug.apk`. The included `dev-signing/preview.keystore` maintains preview update compatibility.

**Permissions:** Optional Android `RECORD_AUDIO` access is required for the visualizer's low-resolution playback FFT data. The app never opens the microphone or saves audio samples for visualization. Denying the request leaves other features unchanged.

---

An Android 8.0+ music player built on the original AfterHours project: Kotlin, Compose, MVVM/repositories, Media3, Room and DataStore. This update keeps the existing app identity, signing key, Room database, DataStore preferences, library, playback service, themes, achievements and integrations.

Version 0.2.5 is a reliability follow-up to the 0.2.4 feature update. It waits for the host to confirm Party pairing, uses one selected local Wi-Fi address for shared audio/artwork URLs, displays local Party playback failures, and cancels superseded public-catalog requests so typing does not leave older YouTube lookups running. The original package, signing key, data schema, playback service, and all 0.2.4 features remain in place.

This personal build enables automatic YouTube replay caching by default. Fully received audio can replay offline from the app-private, quota-controlled cache. The owner can stop new caching in Settings. Provider permission remains restricted; personal storage does not establish YouTube authorization. See `docs/TEST_REPORT.md` for the six production-path cache checks and physical-device limits.

The media transport follows NewPipe’s progressive audio POST protocol, preserving Media3 byte-range seeks and adding public client headers internally. A stale URL/HTML media response triggers at most one fresh resolution. This is not proof that the public CDN plays from every connection.

If an older installed app asks for a Jamendo ID, open **AfterHours v2.5** instead. The original app remains a separate installation.

See `docs/TEST_REPORT.md` for the exact evidence and remaining device checks. Metadata results, resolved URLs, decoded audio and offline replay are reported separately.

## Install safely

The updated APK is built at `app/build/outputs/apk/debug/app-debug.apk`. Run `scripts/build-and-install-preview.sh --build-only` to rebuild it. It uses the existing preview signing key and debug package `app.afterhours.music.v2`; `adb install -r` updates an existing v2 preview in place and preserves its private data when the installed app has that same signature. Do not uninstall the preview first. It remains separate from the original package `app.afterhours.music`; a different signing key cannot update an installed package. Keep the original app until you have separately backed up or reimported any music you need from it.

When migrating from the separate original package, export a backup there and restore it under Settings in v2. That backup contains metadata/history, not private audio files; keep the original app until any music you need has been separately backed up or reimported. Schema migration 1→2 is included for builds that legitimately retain the original package/signature; it preserves database rows without destructive migration.

A development-only preview signing key is included under `dev-signing/` so future preview builds can update this preview. The alias/passwords are ordinary Android debug values. Never use this public key for a production release.

## Use the preview

1. Open **AfterHours v2.5**. Discovery shows **AFTERHOURS 0.2.5-preview**. Home → **Find a song** opens online Discovery. Search runs after a short typing pause, or press Search.
2. Leave **YouTube (unofficial)** selected and type `I really want to stay at your house`. No developer ID or custom request header is needed. This source searches public music, videos, albums, channels and playlists without listener developer credentials. Titles/uploader/version labels remain visible. A channel badge is not proof that a recording is an authorized original. If media is unavailable, open its original source page or retry later; no alternate recording is silently substituted.
3. **Commons** is the freely licensed source; Commons and enabled personal YouTube playback use the replay cache. Try `Piano-phrase` for the short recording used in the live source probe, or search a composer/instrument. Recognized licenses and attribution accompany each result. MIDI is excluded.
4. Press **Play** normally. Received Commons and enabled YouTube audio enters the automatic replay cache; no Download tap or MP3 import is required. A partially received song stays **Partially cached**. **Fully cached · offline ready** requires known total length and complete byte coverage.
5. Downloads → **Automatic replay cache** shows actual bytes and partial/complete state. Complete recordings can replay and seek with network requests blocked. Cache can be evicted at its limit, cleared, or removed selectively.
6. **Keep offline / Download** creates a durable separate copy where permitted. A complete compatible replay cache is reused, including when offline. Ordinary cache clearing cannot remove permanent saves. Transfers show progress/cancel/retry; Wi-Fi/unmetered preference applies to new network transfers.
7. Once a permitted permanent copy exists, its options include **Save audio file…**. Android's document picker chooses the destination. Real M4A/WebM/Ogg/WAV/FLAC formats retain their extension; nothing is renamed to MP3 or transcoded.

YouTube personal replay caching is an owner-selected behavior and keeps the provider status **RESTRICTED**. Its general terms restrict retention outside authorized features or permission; keeping the build private is not proof of authorization. Permanent YouTube saving/export remain disabled. Audius retention remains unknown and disabled. The default main flow needs no developer ID or custom header.

## Playback and library

The existing service owns the player used by the UI, notification, lock screen and Bluetooth commands. Mini-player, Now Playing, queue reorder/removal, shuffle/repeat, favorites, sleep timer, headphone disconnect handling, local imports, playlists, statistics, 22 achievements and Skater Mode are retained. Queue restoration stays paused; an unavailable previous item cannot apply its seek position to a different song.

Listening counts come from advancing playback and monotonic time, not file transfers or cache completion. Unknown duration cannot qualify. Pauses, stalls and seeks do not earn fictitious listening time; automatic repeats need their own play attempt.

Three themes remain: Minimalist, muted Cyberpunk and original Tokyo Ghoul inspired ink/crimson. The inherited dark text problem is fixed through the actual content color. Accent, AMOLED, layout, effects, intensity, haptics and monochrome preferences persist. Reduced motion, battery saver and inactive lifecycles suppress decoration.

Cyberpunk has a separate random screen-interference layer. Its persisted defaults are 0.370 Hz, 325 ms, 100% timing randomness, and 45% visual intensity. In Settings → Cyberpunk signal, the event rate can be set in Hz or average seconds, disabled, and customized for duration, randomness, intensity, and reduced motion. Event gaps use a gamma process so the configured mean rate is retained; effects are shortened when needed to avoid overlap. The layer pauses outside the resumed app and never consumes touches. The working glitch engine is preserved in this update. It renders RGB ghost bars, horizontal bands, scanline bursts, border flicker, and restrained noise; it does not split actual text glyphs or distort album artwork.

## Party Mode

Open the **Party** tab on both phones. Create a room on one phone; join from the nearby-room list, the temporary QR/deep link, or the manual local IP and port. If needed, turn on a Wi-Fi hotspot in Android Settings and connect the second phone. AfterHours does not silently turn the hotspot on. Some hotspots block mDNS, so use QR or IP in that case.

Add downloaded/imported music from either phone. The owner streams only the explicitly added local file through a temporary range-capable LAN endpoint; the other phone can seek without downloading the whole song. Play, pause, skip, seek, remove and reorder are shared. Each phone keeps its own volume and adjustable output-latency offset. Party Mode runs through the existing MediaSessionService. A single guest is supported; if the connection drops, the guest pauses and retries bounded reconnection. Keep the app open while waiting for a guest. Temporary pairing credentials expire after about an hour.

## Smart Autoplay

Smart Autoplay is on by default. Online search starts a one-song queue, so search-result order cannot select the next track. When the current queue reaches its end, the ranker selects from playable library tracks, considering title, artist, album, duration, recent history and queued IDs. Recent repeats and unsolicited variants are filtered by default. Explicit queues remain ahead of recommendations. Offline-only mode recommends only saved files or complete cache entries. Genre, mood and tempo are not fabricated when the source has no reliable metadata; the current version does not expand recommendations by making new online searches.

## Lyrics and artwork

Open **Now Playing → Show lyrics**. AfterHours checks embedded timed text and a matching local `.lrc` sidecar first, then the private imported lyric copy, then LRCLIB. Matching uses title, artist and duration checks; synchronized LRC lines follow playback, can be tapped to seek, and have a local timing adjustment. Plain text remains readable without pretending it is synchronized. Imported `.lrc` or `.txt` files remain available offline. Each Party phone performs its own lyrics lookup or uses its own local copy; lyric text is not sent over the room.

Online LRCLIB requests send track metadata and identify the client with a User-Agent. Successful results are stored in the app-private lyrics directory and missing results are briefly cached to avoid repeat requests. LRCLIB's public API documents client identification and 429 `Retry-After` handling; lyric display and local caching do not convey rights to redistribute lyrics. See [LRCLIB API documentation](https://lrclib.net/docs).

Online artwork uses the highest existing provider thumbnail up to 1200 px; local imported files use their embedded artwork. Coil still loads asynchronously, caches artwork in a bounded 32 MB disk cache, sizes decoding to the Compose view, and crops without stretching. The app does not invent larger image URLs or replace artwork with unrelated releases. Party artwork can be read by the paired phone from a tokenized local endpoint and then enters Coil's cache.

## Storage and privacy

- Replay cache: app-private `files/replay-cache`, a single Media3 SimpleCache, LRU with protected active readers. Adjustable real limits: 128 / 256 / 512 MB / 1 / 2 GB. An active read may temporarily exceed the quota until it closes.
- Permanent/imported music: app-private `files/music`, separate from eviction and ordinary replay-cache cleanup.
- Artwork: separate bounded 32 MB Coil cache, with its own clear action.
- Offline-only mode blocks online source operations and new HTTP, and switches complete audio to cache-only readers. A partial song fails locally with a readable message.
- No analytics SDK, ads, account requirement, listening-history upload, contacts, microphone or broad storage permission. Online searches and playback requests necessarily reach the selected providers. Exports/imports use Android's file picker.
- Uninstalling or clearing Android app storage still deletes that installation's private data. Exported metadata does not back up audio.

## Build and verification

Use **JDK 17 (a full JDK, including javac/jlink)**, Android SDK Platform **35**, Build Tools **34.0.0**, and internet for dependency sync. Pinned versions: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, KSP 2.0.21-1.0.28/KSP2, Compose BOM 2024.12.01, Room 2.7.2, Media3 1.5.1, NewPipeExtractor v0.26.5 and NIO desugaring 2.1.5. Tested build JDK: Temurin 17.0.21+9. Minimum remains API 26, target/compile API 35.

Open this directory in Android Studio; allow it to create your `local.properties` SDK path. The preview package and Android requirements are unchanged; version code is 7 / version name 0.2.5. Then:

```bash
./gradlew :catalog-core:test :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest
```

On Linux, `scripts/build-and-install-preview.sh` builds the preview and installs it with `adb` when a device is connected and authorized. Use `scripts/build-and-install-preview.sh --build-only` to only produce the APK. The script uses the existing Gradle wrapper and signing configuration.

Windows uses `gradlew.bat`. Output: `app/build/outputs/apk/debug/app-debug.apk`.

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
./gradlew connectedDebugAndroidTest
./gradlew :source-probe:run
```

The instrumentation suite should run on a **test installation**: it exercises real playback and changes its test app's listening history. Most tests use isolated databases/cache directories and a local HTTPS original test tone. Optional live Commons and exact-title Search-screen tests require an explicitly configured test proxy via the `sourceProxyPort` instrumentation argument and a matching public test CA at `app/src/androidTest/assets/build-proxy-ca.pem`; otherwise those tests are skipped. This test-only CA is not needed by the phone app and is not shipped in the source archive. Ordinary tests require no external network.

`source-probe` uses the same `catalog-core` adapter as the Android app. Its CLI reports actual IDs, uploaders, durations, stream-resolution and limited media-header results without saving popular music. CDN response restrictions in a cloud probe must not be relabeled as a phone playback pass.

The catalog-core tests, app JVM tests, Android lint, APK assembly and instrumentation APK compilation listed in `docs/TEST_REPORT.md` belong to 0.2.4. The 0.2.5 reliability follow-up has not yet been compiled or tested. A connected Infinix phone was detected for 0.2.4, but that build was not installed. LAN discovery/audio, actual Bluetooth output delay, long-run sync and performance profiling remain unverified.

## Source and licensing

The existing app is extended rather than replaced by a fork of another player. NewPipeExtractor is the isolated unofficial catalog adapter; SimpMusic's documented two-cache/lazy-resolution architecture was reviewed as a reference, not copied wholesale with its additional integrations. The application distribution is GPL-3.0-or-later; the original MIT notice is preserved under `licenses/`. See `THIRD_PARTY_NOTICES.md`.

Remaining: two-phone Party Mode testing across Wi-Fi and hotspot variants; measuring actual playback-position/audio-output drift and Bluetooth offsets; testing Android 13/Samsung hardware; profiling CPU, memory, UI frames and battery; verifying LRCLIB matches and local LRC imports on device. Party Mode streams user-selected offline files only, supports one guest, does not encrypt LAN transport, and does not migrate the host if it disconnects. The current Smart Autoplay candidate pool is saved/library audio only. The working Cyberpunk glitch engine is kept intact.

# AfterHours 0.2.5 preview — Party/search reliability source update

This is a source-only follow-up to 0.2.4. The reported Party pairing/playback failure and search timeout prompted changes to pairing acknowledgement, shared-stream address selection, playback error reporting, and cancellation of superseded catalog requests.

No Gradle build or automated tests were run for 0.2.5 in this environment because the Android SDK is not configured here. The 0.2.4 results below are historical and do not verify these changes. Two physical phones on the same Wi-Fi/hotspot are still required to verify join acknowledgement, host participant display, bidirectional audio, seek/range streaming, and output synchronization.

## 0.2.4 preview — historical build and test report

Prepared November 4, 2026 (Asia/Manila). Package `app.afterhours.music.v2`, version code 6 / name 0.2.4, minimum API 26 / target API 35. The existing preview key and Room schema version 2 are retained.

## Automated checks

| Check | Result |
| --- | --- |
| `:catalog-core:test` | Passed: 6 tests |
| `:app:testDebugUnitTest` | Passed: 26 tests, including glitch timing, LRC parsing/timing and Smart Autoplay filtering |
| `:app:lintDebug` | Passed with 22 warnings and 0 errors; warnings include dependency-update notices and existing exported-service/storage checks |
| `:app:assembleDebug` | Passed; debug preview APK produced and signed with the existing preview key |
| `:app:assembleDebugAndroidTest` | Passed; instrumentation APK compiled |
| Instrumentation tests on a device | Not run; this requires installing/updating both APKs and runs playback/theme flows that change listening history and preferences |
| Two-phone LAN tests | Not run; no second phone/session was available for a controlled test |
| CPU, memory, frame timing, startup and battery profiling | Not measured |

The connected USB device detected by ADB was an Infinix X6837. This update was not installed onto it, so its existing application state remains untouched. Automated unit tests and build checks do not establish real network, audio-output, or battery performance.

## Implemented behavior verified from source/build

- The search selection queue now begins with the selected item; the existing explicit multi-track library/playlist queue remains intact. Smart Autoplay ranks only bounded playable local/cache candidates and adds a result only while the current queue is still empty beyond its current item.
- Recommendation unit tests cover recent and queued filtering, same-title duplicates, variant rejection, deterministic related-track ranking, and no-candidate fallback.
- LRC parser unit tests cover timestamps, multiple timestamps per line, offsets, Unicode, plain text, empty records, binary-search line selection and manual timing offsets.
- Existing `GlitchTimingTest` remains in the JVM suite. Cyberpunk glitch code/settings were preserved.
- Room protocol and range server are compiled into the app. Their LAN discovery, HTTP range seeking, Bluetooth-output calibration, reconnect behavior and multi-minute drift are not verified on devices.
- The Now Playing lyrics screen supports local/imported and LRCLIB results. Party track metadata is represented in the local player so each device can independently render its own lyrics; no lyric text is transmitted to the other phone.
- Source selection chooses the highest available thumbnail no larger than 1200 px, with Coil decoding at display bounds. Image sharpness and memory use have not been visually/profiler measured on device.

APK: `app/build/outputs/apk/debug/app-debug.apk` (26,605,204 bytes), SHA-256 `f3226add128b1b3551083381a49ea98a2f1dda7fa50ca8d1ae3635b528d15c5c`. `aapt` confirmed package `app.afterhours.music.v2`, version `0.2.4-preview`, min SDK 26 and target SDK 35. `apksigner verify` passed; certificate SHA-256 `0649deb5e1d460ae1aadd4567cac8e152d32dd300ce8cb8f0c8486b0c66bf77e`. `zipalign -c -v 4` passed. See `COMPATIBILITY_REPORT.md` for the preserved identity/storage audit and `IMPLEMENTATION_PLAN.md` for the implementation sequence. Historical 0.2.3 and 0.2.2 reports follow below.

---

# 0.2.3 source update status (historical)

The 0.2.3 preview added the Cyberpunk random-glitch controls and a Linux build/install script. A JVM test covered deterministic timing and the mean/variation of randomized event intervals. The v0.2.2 test results below did not cover the 0.2.3 change.

# AfterHours 0.2.2 preview — personal replay cache

Prepared November 3, 2026, Asia/Manila. Package `app.afterhours.music.v2`, version code 4, Android API 26 minimum / 35 target. Launcher: **AfterHours v2.2**. Same development preview certificate as 0.2.0 and 0.2.1.

## What changed

YouTube automatic replay caching is **enabled by default** in this personal build. Press Play normally; received audio goes into the existing private Media3 replay cache. **Fully cached · available offline** requires known total length and complete byte coverage. Partial playback, seeking to the end, or merely finishing a listening achievement cannot create that status.

Settings → Data & storage → **Cache YouTube playback** controls future caching. Turning it off stops new writes; existing cache stays usable until removed or evicted. The existing 128/256/512 MB and 1/2 GB limits, LRU eviction, selective removal and clear-cache controls apply to YouTube too. Cached YouTube songs are included in the offline song count. Their cache cards offer replay/removal; unsupported permanent Keep offline controls are hidden.

A complete cached song is found before network checks or URL resolution. Its old signed URL may expire without preventing local playback. Online cache misses use the separate YouTube POST transport; Commons keeps its normal transport. Cache identity includes track, rendition, format and YouTube's last-modified marker where supplied. A resolution without a reliable revision marker gets an isolated snapshot to avoid merging different unknown representations.

## Permission status

The earlier disablement was an app design rule, not an Android or NewPipe inability to cache. This release separates local owner-selected behavior from provider permission: YouTube's stored permission status remains **RESTRICTED**. Private use is not itself provider authorization, and [YouTube's general terms](https://www.youtube.com/static?template=terms) restrict downloading outside authorized features or permission. The unofficial adapter does not use the official YouTube Data API; the general service terms are the relevant distinction here.

This change concerns the evictable replay cache. Permanent YouTube saving and external file export remain disabled. Eligible Commons permanent saves, cache promotion and format-preserving export continue to work.

## Current verification

| Check | Result |
| --- | --- |
| App/instrumentation assembly | PASS |
| JVM tests | 23 PASS: listening/achievement/source rules, public request protocol, personal-cache choice and media revision isolation |
| Android lint | 0 errors, 6 warnings |
| Signature / ZIP alignment | PASS; same preview certificate |
| Cache toggle disabled | Production reader streamed through required POST/ranges and retained zero bytes |
| Partial ranges | Stayed incomplete; offline full read failed locally with zero new HTTP attempts |
| Complete bytes / expired URL / reopen | Byte-for-byte full and seek replay passed after closing and reopening Room/SimpleCache; all network rejected |
| Fresh offline player | Original M4A streamed and decoded, then a fresh player decoded and sought from reopened cache with the remote URL expired and all network rejected |
| Eviction / clear | Actual small quota evicted old YouTube bytes; clearing removed offline availability without making another HTTP request |
| Commons regression | Production stream-to-offline decode and worker cache promotion/permanent M4A export passed |

The six targeted Android checks ran on an Android 8/API 26 x86_64 software emulator. Controlled HTTPS used a `googlevideo.com` test hostname mapped only to a local TLS fixture. The endpoint required the expected POST body and HTTP ranges. The audio was an original generated six-second CC0 tone, not a popular recording. Muted decoded/rendered buffers were checked; no physical audible-output or Bluetooth certification is claimed. The offline decoder used a new player after cache/database reopening, avoiding a pass based only on an old player's memory buffers.

The user reported that v0.2.1 search/playback worked on their phone. This new cache behavior has not yet been independently tested with a real YouTube recording on that phone. The historical cloud public-media request returned HTTP 405 HTML; it is not relabeled as a current popular-song offline pass. Earlier source/search/theme/migration evidence is preserved under versioned build-evidence folders.

APK: 26,007,120 bytes. SHA-256: `d157cd73faeb3b3885c54a2b6333cf31cd5db7a0268946e7d3f1fa9cf3c92f6c`.

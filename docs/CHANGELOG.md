## 0.2.9+ karaoke segment correctness (source patch)

- Preserve Enhanced LRC inline fragments exactly, including authored spaces, so
  syllables can stay joined as a single visual word while highlighting separately.
- Group timed fragments into natural wrapping units in the Compose karaoke renderer.
- Align TTML/Lyricsfile word labels against displayed text when providers omit whitespace.
- Keep honest fallback: standard line-synced LRC cannot acquire genuine syllable timing
  from a gradient animation alone. A precise recording needs word/segment timestamps.
- Add parser and visual grouping regression tests. **APK build not verified.**

## 0.2.9-preview — Riff-inspired UI and LRCLIB Lyricsfile support

- Added isolated fullscreen karaoke lyrics with word-progress animation, artwork-derived dark ambience, integrated minimal playback controls, and lyrics options menu.
- Added LRCLIB Lyricsfile `lines[].words` timestamp parsing with import support, cached-lyrics upgrade, and a retry action.
- Consolidated navigation into Home, Search, Library and More without removing remaining screens.
- Reworked search around prioritized playable/local results, delayed online discovery, and tucked-away provider controls.
- Bumped preview versionCode to 11. All prior app storage/schemas remain unchanged.
- Full Android build/device testing pending: isolated parser and search-priority Kotlin smoke checks passed.

# 0.2.6 preview — SmartPlay radio and night-mode UI refresh

- Corrected the scoring flaw that awarded almost as many points to an arbitrary different artist as to the currently playing artist. An unrelated library song cannot qualify on title/duration alone.
- SmartPlay now combines direct song-related suggestions from the currently playing public YouTube stream, a ranked same-artist discovery pool, and existing album/playlist links; the default **Adventurous** mode allows directly related tracks beyond the library, whereas **Stay close** limits transitions to known connections. No developer key or fabricated audio URL is required.
- Preserves user queue priority, filters variants and recent plays without silently disabling those filters, and stops when no supported recommendation is available.
- Surfaces the SmartPlay selection and its reason in Now Playing / queue, including after normal queue restore.
- Refreshed the late-night home hero, current-session card, player artwork halo, persistent mini-player, and theme palettes (Minimalist/Cyberpunk/Tokyo Ghoul); effects remain reduced-motion and battery-aware.
- Preserves Room schema version 2, playback service, LAN Party, artwork/lyrics and preview app identity/signing configuration. Bumps to version 0.2.6 / code 8.
- Source review and regression tests were added; APK compilation, Gradle tests and device checks are **not yet verified** because the current build environment cannot obtain Gradle 8.9.

# 0.2.5 preview — Party and search reliability follow-up

- Party clients remain in a pairing state until the host sends an authoritative room snapshot; stale, mismatched, full-room and expired links now report a clear rejection instead of looking connected.
- Shared audio and local artwork URLs now use the room phone's selected Wi-Fi address, avoiding the previous independent interface guess in the HTTP server.
- Party player errors are shown in Party Mode so a failed range request or unsupported local file is diagnosable.
- Superseded public YouTube catalog requests are canceled, and network timeouts name the affected provider and offer a usable next step.
- Preserves package identity, preview signing config, Room schema 2 and existing data. Bumps preview version to 0.2.5 / code 7.
- Build and two-phone verification are still required; these changes have not been validated on the user's devices.

# 0.2.4 preview — Party Mode, Smart Autoplay, lyrics and artwork

- Added two-phone LAN Party Mode with mDNS discovery, QR/manual joining, temporary pairing, shared controls/queue, local range streaming, reconnection, clock estimation and playback drift correction, reusing the existing MediaSessionService.
- Added bounded local-file sharing and authenticated artwork paths; no broad storage sharing or cloud coordination.
- Added Smart Autoplay from playable saved/cache candidates, keeping the manually selected queue intact and filtering recent repeats and unsolicited variants.
- Added LRC parsing, LRCLIB matching, private local cache, local/imported lyrics, line seek, highlighting, automatic scroll and timing offset. Party phones resolve/render lyrics independently.
- Improved real thumbnail resolution selection and retained Coil's size-aware decode, async loading and bounded artwork cache; local artwork is included in Party metadata.
- Added unit tests for lyrics parsing/timing and recommendation filtering. Preserved the already working Cyberpunk glitch engine and its saved settings.
- Kept package identity, preview signing config, Room schema 2 and user data; version is 0.2.4 / code 6.
- Full Gradle build, unit tests, lint and instrumentation APK compilation passed. Two-phone LAN/audio/latency and profiler measurements remain pending on hardware.

# 0.2.3 preview — Cyberpunk glitch controls

- Adds a theme-gated random signal overlay with RGB ghost bars, horizontal bands, scanline bursts, border flicker, and restrained noise.
- Persists glitch enablement, average rate (default 0.370 Hz), duration (325 ms), timing randomness (100%), and intensity (45%). Rate can be edited as Hz or average seconds; zero disables the event rate.
- Uses gamma-distributed event gaps to keep the configured long-term average. It shortens a visual effect when needed to avoid overlapping events and pauses while the app is not resumed.
- Adds a reduced-motion preference and preserves system animation/battery-saver suppression.
- Adds `scripts/build-and-install-preview.sh` for Linux build and optional `adb install -r` using the existing Gradle wrapper and signing setup.
- Keeps the existing application ID, preview signing config, and stored settings. Bumps preview version to 0.2.3 / code 5.

This is an incremental update. LAN Music Jam, Smart Autoplay, synchronized lyrics, and artwork-source improvements are not implemented in this version. The updated source still requires a Gradle build and physical-phone verification; previous 0.2.2 test evidence does not verify these changes.

# 0.2.2 preview

Enables owner-selected automatic YouTube replay caching, default on, with a persisted switch for future writes. Complete cached audio survives URL expiry and cache/database reopening; partial coverage stays unavailable for whole-song offline replay. Provider permission remains restricted. Cached YouTube songs count toward offline availability, while permanent save/export controls are hidden for this source. Adds stable media revision handling and six targeted cache checks. See TEST_REPORT.md.


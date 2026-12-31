> Historical v0.1.0 document. Current evidence and coverage: [TEST_REPORT.md](TEST_REPORT.md).

# QA evidence — 0.1.0 beta

Prepared November 3, 2026 (Asia/Manila). This file distinguishes actual build/policy verification from device behavior that still needs testing.

## Executed checks

| Check | Result |
| --- | --- |
| Kotlin app compilation | Passed with Kotlin 2.0.21 and the Compose compiler plugin |
| Room schema/DAO generation | Passed; schema is included under `app/schemas/` |
| Android debug APK assembly | Completed; `app-debug.apk` produced |
| Android instrumentation APK assembly | Completed; database, UI, and playback test code compiles |
| Listening policy JVM tests | 7 passed; 0 failures/errors |
| Achievement/license JVM tests | 4 passed; 0 failures/errors |
| Live Commons catalog request | Official API returned real recordings, their MIME types, license metadata, and audio URLs |
| Live Commons audio retrieval | Public-domain `Pleasant Moments Piano Roll.ogg` returned 2,854,297 bytes; ffprobe recognized Ogg audio, duration 176.181406 seconds |
| Bundled original recordings | AAC/M4A files generated successfully with embedded title/artist/album metadata |

The delivered build summary in `build-evidence/summary.json` records final APK and lint verification results. These are build and policy checks; they are not a substitute for real phone playback tests.

The listening tests cover: threshold/cap math, paused or buffering time, seek jumps, repeated-fragment farming, merging and restoring coverage, complete short-track coverage, and invalid coverage. Achievement tests check unique milestone IDs, exact milestone boundaries, special counters, and fail-closed Commons license selection.

## Android runtime test limitation

An Android 11/API 30 software emulator was configured and started without KVM/hardware acceleration. It reached Android kernel/init startup but did not complete boot in the available test window. **The app was not launched in a working emulator, and the instrumentation tests were not executed.** No screen-lock, Bluetooth, or physical-device playback pass is claimed.

Included instrumentation tests are ready to run with `./gradlew connectedDebugAndroidTest`:

- `PersistenceTest`: creates a real Room database, saves a playlist and unlock, reopens the file, verifies membership and duplicate-unlock rejection.
- `AppSmokeTest`: launches the real activity, opens Library/Achievements, applies Cyberpunk, recreates the activity, and verifies the theme persists.
- `PlaybackIntegrationTest`: binds to the production MediaSessionService, plays a bundled 64-second AAC recording, backgrounds the activity, waits for the real listening threshold, and verifies pause/seek operations cannot add another play.

## Phone acceptance matrix — pending

| Scenario | Expected behavior | Status |
| --- | --- | --- |
| First launch | Two original recordings appear; no account needed | Pending device |
| MP3/M4A/FLAC/OGG import | Private readable copies and metadata appear | Pending device |
| Local playback without internet | Play/pause, seek, previous/next, repeat, shuffle work | Pending device |
| Home/app minimized | Playback continues with media notification | Pending device |
| Lock/unlock | Audio continues; media controls work | Pending device |
| Headphone unplug | Playback pauses | Pending hardware |
| Bluetooth controls | Headset/speaker transport controls operate the same session | Pending hardware |
| Network loss/reconnect | Local audio continues; remote errors are recoverable | Pending device |
| Interrupted download | Incomplete file stays out of the library; retry restarts safely | Pending device |
| Wi-Fi/unmetered constraint | Metered transfers wait or retry under the selected policy | Pending device |
| Playlist/restart | Names, membership, favorites, history, queue, settings persist | Pending device |
| Theme/reduced motion | Instant theme switch; effects obey settings/system preferences | Pending device |
| First milestone | One original play qualifies after roughly 32 seconds of actual audio; one unlock only | Pending device |
| Repeat-mode replay | New automatic attempt qualifies separately after hearing its threshold | Pending device |
| Backup/restore | Queue stops; stable-ID merge preserves totals without duplicates | Pending device |
| Low storage/memory | Import/download errors are visible; existing library remains usable | Pending device |
| Configuration changes | UI reconnects to the same service without starting a second player | Pending device |

## Provider checks still needed

Jamendo endpoints are implemented against official documentation, but no client ID was supplied. Authenticated/registered Jamendo API calls and playback were not live-tested. MusicBrainz requires a real configured maintainer contact; no invented contact identity was used to run a live request. Spotify OAuth/import and licensed lyrics are intentionally absent from this milestone.

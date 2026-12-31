# AfterHours 0.2.6 — SmartPlay quick test

## Build

Use the same project and preview signing configuration as version 0.2.5. On a machine with Android SDK 35, JDK 17+ and Gradle wrapper connectivity:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The output APK is `app/build/outputs/apk/debug/app-debug.apk`, using the existing preview application ID `app.afterhours.music.v2`. Install with `adb install -r` to keep app data **only if the installed preview uses the same signing certificate**. Back up your library before changing installations.

## Phone checks

1. In Settings, enable SmartPlay, **Adventurous**, **Avoid recently played**, and **Filter unsolicited versions**.
2. Search for **LANY**, play a real LANY song, and open Now Playing. When a suggestion is available, the radio card and queue label should say **why** the next song was selected.
3. Specifically verify that an unrelated saved track such as **Obadiah — Mike North** does not qualify from the library on title/duration similarity alone. An external related-song feed can still contain imperfect recommendations, so observe a few transitions and record any questionable pair.
4. Add a song to the queue manually. It must go ahead of the radio-generated track. Close and reopen AfterHours; the auto-pick label should survive normal queue restoration.
5. Switch to **Stay close**. A same-artist, same-album or curated-playlist connection is now required; radio should stop if no connected song is available.
6. Test offline mode with both an imported file and a complete replay cache. No online discovery should occur, and the next track must be accessible offline.
7. Smoke-test lyrics, Cyberpunk glitch settings, playback controls, and LAN Party on two phones; no verified phone results are claimed by this source update.

## Scope and known limits

This is a transparent, metadata-and-source-affinity ranker. It does **not** measure acoustic similarity, infer BPM, or claim genres from missing metadata. Direct YouTube related-song results are a useful adventurous input but can still be imperfect. Online discovery depends on the unofficial source remaining reachable. There are no fabricated playable URLs or unlicensed permanent-download controls.

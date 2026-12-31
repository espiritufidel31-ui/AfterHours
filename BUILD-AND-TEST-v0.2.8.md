# AfterHours 0.2.8 — Build and test

This is **updated source, not a compiled APK**. The execution environment did not provide Android SDK Platform 35 or a cached Gradle 8.9 distribution, so the new changes could not be compiled or device-tested here. Any existing debug APK is the older version.

## Build the preview

1. Extract the ZIP, then open its top-level folder as an Android Gradle project in Android Studio or an Android build environment that supports Android Gradle Plugin 8.7.3 and Kotlin 2.0.21.
2. Install Android SDK Platform 35, Build Tools 34+, and use a full JDK 17 or newer.
3. Allow dependency synchronization. It needs Google Maven, Maven Central, and the existing NewPipe JitPack dependency. The optional NextGenVisualizer code is already vendored, so no extra Git clone is needed.
4. From the project root, run:

```bash
bash gradlew :app:assembleDebug :app:testDebugUnitTest
```

5. The APK will be `app/build/outputs/apk/debug/app-debug.apk` (application ID `app.afterhours.music.v2`). This build uses the supplied development preview key, matching the v0.2.6 preview signature. Install over the previous preview with your package installer, or `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

If the build fails, send the **first actual `e:`/`error:` line** and the surrounding 20 lines. Avoid re-uploading gigabytes of build caches; source and the error are enough.

### Optional — build on GitHub from your phone

The source includes `.github/workflows/android-preview.yml`. Upload the extracted project's files to a GitHub repository, keeping the `.github` folder. Open **Actions → AfterHours Android preview → Run workflow**. If the Gradle job passes, download the **AfterHours-v0.2.8-preview-apk** artifact, extract it, and install the APK. The workflow is manual only; it does not publish any release or change your installed app. Keep the app's existing `dev-signing/preview.keystore` when building over an earlier preview install.

## Quick check on the phone

- Open Settings → **Minimalist Ivory** → Apply. Confirm texts and controls remain visible on white surfaces; then try the dark themes.
- Open Home: check greeting, large current-track card, Discover/Import/Skater shortcuts, recommended-cover rail, and floating mini-player. Test each shortcut.
- Open Now Playing and switch **Cover / Lyrics / Visualizer**. Ensure all three modes work, including the NextGenVisualizer animation, lyrics offset and word-by-word synchronization.
- Test YouTube tracks whose original thumbnails were visibly fuzzy; the cover should try larger real source images and fall back gracefully if the provider has none. Also test an Audius, local, and Party cover. Offline-only must not fetch images over the network.
- Rotate, pause, resume, skip, seek, and try a long track title on a small phone screen; verify controls stay reachable and no overlapping text.
- Play a track, open Now Playing → **Visualizer**, and tap **Enable audio visualizer**. Try **Circle RGB**, **Aurora**, **Bars**, and **Wave** in Settings. Verify bars move while playing, freeze when paused, and resume after seeking and changing tracks.
- Play a song with AMLL TTML timing (when available), open **Lyrics**, and check that words fill progressively, line scrolling follows, and tap-to-seek plus ±100ms offset still work. Try an imported `.ttml` or Enhanced `.lrc` as a second test. Line-only lyrics should continue to highlight whole lines.
- Verify a high-resolution album cover is visibly crisp when the provider supplies one. A low-resolution source thumbnail still cannot become sharp merely by decoding it larger.
- Test offline replay, searching, queue/SmartPlay, and Party Mode against the previous preview before considering release.

## Notes

The new visualizer asks for Android's `RECORD_AUDIO` permission because the Android Visualizer effect API requires it to sample playback FFT; AfterHours does not access the microphone or save captured samples. Permission is requested only when opening the visualizer and pressing Enable.

The music stream and artwork are unchanged when this feature is disabled. Existing listening data, settings, saved music, and Party Mode schema were not migrated or cleared. This remains a **preview** until a successful Android build and on-device testing.

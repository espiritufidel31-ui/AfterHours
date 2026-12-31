# AfterHours 0.2.4 implementation plan

1. Audit the existing identity, signing config, player service, source adapters, Room/DataStore, cache, themes and SDK levels. Preserve those integration points.
2. Add Party Mode around the existing Media3 service: local discovery, short-lived pairing, equal queue/playback commands, bounded reconnect, range streaming of explicitly selected local files, scheduled starts, clock-offset estimation and drift correction.
3. Add deterministic Smart Autoplay from playable library/cache candidates, filter recent duplicates/variants, and keep explicit queue entries ahead of recommendations.
4. Add LRC parsing and lyric lookup to Now Playing, including local/imported fallbacks, line seeking and timing offset. Keep Party lyrics local to each phone.
5. Inspect the existing artwork source/render path, select the best real available thumbnail, keep Coil's bounded asynchronous image path, and expose local artwork over the paired room path.
6. Keep Cyberpunk's already working glitch scheduler and controls intact; add focused unit coverage for lyrics and recommendation ranking.
7. Build the app, run catalog/app JVM tests and lint, compile the instrumentation APK, then produce and verify the signed preview APK. Record physical multi-device and profiling work as pending unless measured on hardware.

All implementation steps are represented in this source tree. The final build and test outcomes are recorded in `TEST_REPORT.md`.

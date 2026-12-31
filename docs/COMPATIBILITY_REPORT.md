# AfterHours 0.2.4 compatibility report

## Existing app audit

- Android app ID: `app.afterhours.music`; debug preview suffix remains `.v2`, so the installed preview package is `app.afterhours.music.v2`.
- Preview signing config still uses `dev-signing/preview.keystore`; version increments to code 6 / name 0.2.4.
- Kotlin 2.0.21, Jetpack Compose, MVVM/repositories and DataStore remain the UI/state architecture.
- Media3 ExoPlayer 1.5.1 remains the only playback engine, owned by `PlaybackService : MediaSessionService`.
- Room remains schema version 2; no table or entity schema was changed for this update. Existing migrations and library/history/achievement records remain intact.
- Offline audio remains app-private imported/permanent audio and the existing bounded Media3 replay cache. Party sharing accepts only explicit offline files, with streams exposed through tokenized range endpoints.
- Online search remains in `catalog-core`/NewPipeExtractor and the existing discovery repository. Artwork continues through Coil 2.7.0.
- Themes and glitch scheduling continue through the existing persisted settings and Compose renderer; this update leaves the working Cyberpunk glitch behavior in place.
- Minimum SDK 26, target/compile SDK 35. Java 17 is required to build.

## Compatibility decisions

- Party Mode reuses the existing MediaSessionService/player. `NsdManager` advertises/discovers `_afterhours._tcp`; a Java-WebSocket endpoint carries versioned snapshots and commands. ZXing Core generates QR payloads, while manual IP and link fallbacks cover networks where mDNS is unavailable.
- Local HTTP is limited in app networking code to tokenized Party audio/art paths at private/link-local addresses. Normal catalog and lyric clients continue to require HTTPS. The party endpoint serves only files the user explicitly adds.
- Smart Autoplay ranks bounded playable library/cache candidates. It uses actual title/artist/album/duration and play history; absent genre, mood and tempo metadata are not guessed. It makes no extra catalog searches.
- Lyrics use LRC parsing, local/imported files and LRCLIB's public metadata/signature endpoints. LRCLIB responses are locally cached and are not propagated to Party peers.
- Artwork selection uses the largest actual provider thumbnail up to 1200 px; Coil decodes to the Compose target size and retains its existing bounded disk cache.

## Dependencies added

- Java-WebSocket 1.6.0, MIT, for the local control channel.
- ZXing Core 3.5.4, Apache-2.0, for QR generation.

No Room migration is needed. New preferences have defaults and are read through the existing DataStore flow, preserving previously stored settings.

Android's [local-network permission guidance](https://developer.android.com/privacy-and-security/local-network-permission) describes the Android 17/API 37 enforcement for apps targeting API 37+. This app targets API 35, so the new runtime permission is not required by its declared target; mDNS still uses the existing Wi-Fi state and multicast-lock permissions where needed by older platform releases.

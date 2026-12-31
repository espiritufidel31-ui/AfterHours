# Credits and licenses

AfterHours is distributed under GPL-3.0-or-later because it links NewPipeExtractor. The earlier AfterHours code retains its MIT notice in `licenses/AfterHours-0.1-MIT.txt`. This software license does not grant rights to music or lyrics.

- NewPipeExtractor v0.26.5 — Team NewPipe / NewPipe e.V., GPL-3.0-or-later. Source: https://github.com/TeamNewPipe/NewPipeExtractor/tree/v0.26.5 . The release archive was inspected and the exact dependency is pinned in catalog-core.
- NewPipe player media transport — Team NewPipe / NewPipe e.V., GPL-3.0-or-later. `YoutubeMediaTransport.kt` adapts the public progressive-media request protocol from `YoutubeHttpDataSource.java` at commit `b541f120fb069845030cea23c3b6c2b3a81b72ce`: https://github.com/TeamNewPipe/NewPipe/blob/b541f120fb069845030cea23c3b6c2b3a81b72ce/app/src/main/java/org/schabi/newpipe/player/datasource/YoutubeHttpDataSource.java . Media3 HTTP ranges are retained. No account credentials or private API key are supplied.
- NewPipe nanojson fork — Apache 2.0, pinned by NewPipeExtractor.
- jsoup — MIT.
- Rhino / Rhino engine — Mozilla, MPL 2.0.
- Protocol Buffers lite — Google, BSD 3-Clause.

- Kotlin — JetBrains, Apache 2.0.
- AndroidX Compose, Core, Activity, Lifecycle, Media3, Room, DataStore, WorkManager, and Android test libraries — Android Open Source Project/Google, Apache 2.0.
- Retrofit, OkHttp — Square, Apache 2.0.
- Gson — Google, Apache 2.0.
- Kotlin Coroutines — JetBrains, Apache 2.0.
- Coil — Coil contributors, Apache 2.0.
- Java-WebSocket 1.6.0 — TooTallNate contributors, MIT.
- ZXing Core 3.5.4 — ZXing contributors, Apache 2.0.
- SLF4J API (Java-WebSocket logging API) — SLF4J contributors, MIT.
- Material Icons — Google, Apache 2.0.
- Gradle wrapper — Gradle contributors, Apache 2.0.
- NextGenVisualizer — Jeff Shee, Apache 2.0. AfterHours v0.2.7 vendors selected FFT painters and its audio-capture helper from https://github.com/jeffshee/NextGenVisualizer into `nextgen-visualizer/`, with a modern Gradle wrapper and an app-specific lifecycle-aware Compose host. See `nextgen-visualizer/LICENSE`.
- Apache Commons Math 3 — Apache Software Foundation, Apache 2.0. Used by NextGenVisualizer interpolation.

These dependencies retain their own bundled notices and licenses. The project does not claim ownership of provider recordings or metadata.

## Original assets

`city_at_0417.m4a`, `last_train.m4a`, and their abstract cover images are original procedural assets created for AfterHours. The audio uses generated oscillators, chord progressions, and envelopes; it contains no third-party samples or performed covers. These bundled assets are dedicated to the public domain under [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/).

The Tokyo Ghoul inspired theme is original interface code and abstract artwork. It contains no franchise art, logos, characters, dialogue, or music.

## Online content

Each Commons recording retains its author, original source, license name, and license URL. Different recordings have different licenses; consult the original page before redistributing or adapting them. The legacy Jamendo adapter is not a default source, and its retained downloads are disabled because API-wide restrictions apply. MusicBrainz results are metadata only and retain original catalog links. Spotify trademarks and services remain the property of their respective owners; this project is not affiliated with Spotify, Jamendo, MusicBrainz, Wikimedia, or Tokyo Ghoul rights holders.

YouTube uses an unofficial public adapter. Audius is a separate public API adapter with gated recordings excluded. Channel/uploader verification does not verify recording ownership. No provider endorsement is claimed. This personal build enables evictable YouTube replay cache as a local owner choice; provider permission remains restricted. YouTube permanent saves/export remain disabled, and Audius retention permission remains unknown.

The six-second integration test tone is original generated audio, CC0. The optional live test searches for the public Commons file `Piano-phrase.wav`; see its source and license recorded in the test report. No popular music is bundled with this app.

`dev-signing/preview.keystore` is a public development-only key (standard Android debug passwords), supplied to make subsequent preview builds update-compatible. Never use it for a production release. No production signing key or private API credential is included.

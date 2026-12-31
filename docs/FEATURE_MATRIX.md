> Historical v0.1.0 document. Current evidence and coverage: [TEST_REPORT.md](TEST_REPORT.md).

# Feature coverage — 0.1.0

“Implemented” refers to code included in this build. It does not mean every device scenario was physically tested; see QA.md for actual executed checks.

| Area | Included | Limits |
| --- | --- | --- |
| Local playback | Private file import; metadata/artwork extraction; Media3 decoders; original starter audio | Format support depends on container, codec, device, and file validity. No filesystem-wide scan. |
| Player | Play, pause, previous/next, seek, shuffle, repeat one/all; full-screen and mini-player | Last queue restores paused. Crossfade is not implemented. |
| Background | Foreground MediaSessionService; media notification; audio focus; noisy/headphone pause; external transport controls | OEM battery policies and Bluetooth hardware need device checks. |
| Queue | Add, remove, jump, move an item upward, persistence | No drag gesture; reordering controls are explicit. |
| Playlists | Create, rename, delete; add/remove songs; ordered membership; persistence | JSON library backup contains playlist metadata. No M3U/CSV importer yet. |
| Library | Liked songs, recent plays, recently added sorting, local search, title/artist/album/added sorting, local artist/album pages | Metadata edits affect the app database, not original audio tags. |
| Commons discovery | Official API search; real freely licensed audio; per-recording attribution and license links; streaming and downloading | Mostly contributor/classical catalog. Results with missing/unrecognized license information are excluded. |
| Jamendo discovery | Songs/artists/albums/playlists; artist/album/playlist track pages; provider-returned streams; quality choice | Requires user's registered public client ID. No built-in shared key. API/terms eligibility is outside this project. |
| MusicBrainz | Popular-song, artist, album metadata search; rate limiting; caching; source links | Requires real contact setting. Metadata-only; no audio invented. Full external discographies open at source. |
| Recommendations | Suggestions from recent artists and own local library | No cloud recommendation model or unsolicited provider polling. |
| Downloads | Permission refresh; foreground WorkManager; network constraints; byte progress; cancel/retry; disk-space guard; private permanent library | Interrupted transfers restart from zero rather than byte-range resume. Android unmetered network is the Wi-Fi-only criterion. |
| Data saving | Offline-only mode; unmetered downloads; Jamendo data-saver quality; no audio disk cache | Each queued job keeps its original WorkManager constraint. New settings also block metered transfers when a worker starts. Artwork cache is fixed at 32 MB, manually clearable. |
| Three themes | Minimalist; muted Cyberpunk; original Tokyo Ghoul inspired identity; preview/apply without restart; custom/preset accents | Contrast protection lightens very dark custom accents. |
| Effects | Brief track/navigation scanline/RGB displacement; slow ink/particle atmosphere; themed achievement banners | Effects are simplified original Compose drawings, not full-screen postprocessing. No flashing/strobing. |
| Accessibility | 48dp controls, semantic labels, readable theme accents, optional effects, reduced-motion/battery-saver suppression, compact/spacious rows | TalkBack and maximum system font scaling require further hardware review. |
| Skater Mode | Oversized play/pause and transport buttons, current song and time | Does not alter audio policy or system lock behavior. |
| Sleep timer | Service-owned pause deadline, 15–120 minute presets and cancellation | Deadline does not survive full service/process termination. |
| Gapless | Standard Media3 same-queue playback | Depends on codec/encoder metadata. No custom overlap/crossfade. |
| Achievements | All 12 play milestones and 10 special milestones; real ledger; progress; rarity; unlock dates; percentage; showcase | Offline-only achievements require no internet throughout qualification. Artist totals use normalized artist text; advanced multi-artist identity matching is not included. |
| Statistics | Completed plays; actual listening time; top songs/artists; daily/weekly/monthly charts; hourly activity; connected/offline completed plays; streak; longest session; unlock count | Day chart shows 7 days, week chart 8 weeks, month chart 6 months. Charts use local device time. |
| Backup/restore | Local JSON of library, playlists, attribution, attempts, sessions, time buckets, unlocks; stable-ID merge | Audio and settings/API configuration are not embedded. Reimport local audio on another installation. |
| Spotify | Open metadata-only song search in Spotify/browser; architecture docs for future PKCE | OAuth, playlist fetching, automatic source matching, and Spotify playback are not implemented. |
| Lyrics | Embedded timed text, local/imported LRC or TXT, LRCLIB matching/cache, line highlighting, tap-to-seek and timing offset | Provider matching, terms, multilingual rendering and Party playback synchronization still need device testing; lyrics are looked up independently on each Party phone. |
| Privacy | No account, ads, analytics, history uploads, microphone access, or broad storage permission | User-initiated online searches and audio requests communicate with providers. |

This version completes the local-player/theme milestones and implements the authorized-discovery/download architecture. The Spotify and optional enhancement milestone remains partial.

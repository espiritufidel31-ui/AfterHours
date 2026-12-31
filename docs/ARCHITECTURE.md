# AfterHours v0.2.0 architecture

`AppGraph` owns Room, settings, source repositories, bounded HTTP, one replay cache and the achievement engine. The existing MediaSessionService owns the production ExoPlayer; Compose connects through MediaController. Source resolution is outside composables.

`catalog-core` is a platform-independent Kotlin/JVM adapter around pinned NewPipeExtractor v0.26.5. `source-probe` invokes that same module. YouTube is public/unofficial, without private credentials, account/territory bypass or a public proxy service. `DiscoveryRepository` adds official Audius streaming and existing licensed Commons access. Legacy metadata/Jamendo code is retained for data compatibility, with offline restrictions enforced.

`SourcePolicy` separates technical support from ALLOWED, RESTRICTED and UNKNOWN permission. Commons requires recognized recording licensing; YouTube/Jamendo retained cache and saves are restricted; Audius retained permission remains unknown. All non-allowed retained operations stay disabled.

## Automatic replay

A MediaItem stores a stable track URI (`afterhours://track/...`), not a transient CDN URL. `PlaybackDataSource.open` first checks a readable permanent file and then a complete eligible cached asset. A complete cache uses `CacheDataSource` with **no upstream factory and no write sink**, so an expired URL or unavailable API is not a prerequisite. Offline-only/incomplete input throws a local error.

Online misses resolve a progressive representation and persist its `AudioAssetEntity`. The cache key is SHA-256 of provider/track identity, media version, rendition and MIME/container. It is not based solely on a signed query string. Commons preserves the API's SHA-1/media revision when supplied; its original URL path is the fallback version identity. Only allowed audio uses the caching writer. Other sources stream without retained disk cache. HTML/JSON/XML responses are rejected as media.

`AudioCache` owns one SimpleCache in persistent private files. Completeness requires positive Media3 resource length and `isCached(key, 0, length)` for the whole representation. Ended playback, achievements, partial EOF and file existence cannot set it. An adjustable LRU evictor protects active keys, then trims at close; span add/remove/eviction signals refresh actual availability. HLS/DASH/live completeness is not advertised or implemented by this progressive-only pipeline.

## Permanent saves and export

WorkManager refreshes permission for a network download. A complete already-permitted compatible cache is read through supported Media3 APIs into a separate temporary output, synced, checked by the platform media metadata parser and atomically committed under `files/music`. No internal cache span file is renamed/copied manually. Incomplete promotion fails instead of claiming success. The existing progress, cancel, bounded retry and unmetered preference remain. Network-free promotion has no connectivity constraint.

Permanent files are outside the cache directory and its LRU. Cache clearing/selective removal cannot remove them. Explicit removal of a private permanent copy remains a separate user action. SAF export copies an existing allowed file with its actual MIME and extension, without lossy conversion.

## Persistence and accounting

Room 1→2 adds source/representation fields and `audio_assets` without dropping any original table. Legacy playlists, track IDs, likes, attempts, buckets, unlocks and state survive. Old JSON metadata backups receive defaults for the new fields before deserialization; cache bytes and signed URLs are not treated as a portable audio backup.

The service-owned ledger tracks real advancing intervals, monotonic time, coverage and stable attempt/session IDs. Its final advancing interval can close at pause/end, while deltas still reject seeks/stalls. Ordinary seeks/restoration do not create extra attempts; automatic repeat transitions do. Download/cache operations have no path to the ledger.

Settings remain DataStore-backed. Queue restoration is paused. The preview's separate app ID avoids overwriting the older APK's differently signed installation; cross-install audio migration is not claimed.

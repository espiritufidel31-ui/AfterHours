package app.afterhours.ui

/**
 * Prefer real, larger source images instead of asking Coil to enlarge a tiny thumbnail.
 * The existing provider image is always kept as the last, known-working fallback.
 * Only known YouTube thumbnail hosts and verified YouTube track IDs are rewritten.
 */
internal object ArtworkSources {
    private val youtubeId = Regex("^[A-Za-z0-9_-]{11}$")
    private val youtubeThumbnail = Regex("^https://(?:i[0-9]?\\.ytimg\\.com|img\\.youtube\\.com)/vi(?:_webp)?/([A-Za-z0-9_-]{11})/[^?#]+(?:[?#].*)?$")

    fun candidates(artwork: String, trackId: String = ""): List<String> {
        if (artwork.startsWith("file:") || artwork.startsWith("content:") || artwork.startsWith("http://"))
            return listOfNotNull(artwork.takeIf { it.isNotBlank() })

        val matchedId = youtubeThumbnail.matchEntire(artwork)?.groupValues?.get(1)
        val sourceId = trackId.takeIf { it.startsWith("youtube:") }?.removePrefix("youtube:")
            ?.takeIf(youtubeId::matches)
        // Don't replace artwork from another provider even when the track is a YouTube result.
        val id = matchedId ?: sourceId?.takeIf { artwork.isBlank() }
        if (id == null) return listOfNotNull(artwork.takeIf { it.isNotBlank() })

        val base = "https://i.ytimg.com/vi/$id"
        return listOf("$base/maxresdefault.jpg", "$base/sddefault.jpg", "$base/hqdefault.jpg")
            .plus(artwork.takeIf { it.isNotBlank() }.orEmpty())
            .filter { it.isNotBlank() }
            .distinct()
    }
}

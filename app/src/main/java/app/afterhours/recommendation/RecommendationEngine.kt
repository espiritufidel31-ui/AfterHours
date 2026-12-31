package app.afterhours.recommendation

import app.afterhours.data.TrackEntity
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** A suggestion needs evidence of a connection to the seed song. */
data class RecommendationPick(val track: TrackEntity, val reason: String, val confidence: Int)

object RecommendationEngine {
    private val variants = Regex("\\b(remix|slowed|sped up|speed up|nightcore|reverb|cover|instrumental|karaoke|live version|edit|remaster(?:ed)?|alternate upload|duplicate recording|8d audio)\\b", RegexOption.IGNORE_CASE)
    private val genericArtists = setOf("", "unknown artist", "various artists", "youtube music")
    private val genericAlbums = setOf("", "unknown album", "commons recordings", "single", "singles")

    fun choose(
        current: TrackEntity,
        candidates: List<TrackEntity>,
        recentIds: Set<String>,
        queuedIds: Set<String> = emptySet(),
        avoidRecent: Boolean = true,
        avoidVariants: Boolean = true,
        limit: Int = 250
    ): TrackEntity? = choosePick(current, candidates, recentIds, queuedIds, avoidRecent, avoidVariants, limit = limit)?.track

    /** Provider suggestions are from the playing recording, never unrelated search results. */
    fun choosePick(
        current: TrackEntity,
        candidates: List<TrackEntity>,
        recentIds: Set<String>,
        queuedIds: Set<String> = emptySet(),
        avoidRecent: Boolean = true,
        avoidVariants: Boolean = true,
        providerRelatedRanks: Map<String, Int> = emptyMap(),
        playlistRelatedIds: Set<String> = emptySet(),
        limit: Int = 250
    ): RecommendationPick? {
        val currentTitle = titleKey(current.title)
        val currentArtist = artistKey(current.artist)
        val currentAlbum = key(current.album)
        val recentRecordings = if (avoidRecent) candidates.filter { it.id in recentIds }
            .map { titleKey(it.title) to artistKey(it.artist) }.toSet() else emptySet()
        return candidates.asSequence().take(limit)
            .filter { it.playable && it.id != current.id && it.id !in queuedIds }
            .filterNot { avoidRecent && it.id in recentIds }
            .filterNot { candidate ->
                val artist = artistKey(candidate.artist)
                val sameRecording = titleKey(candidate.title) == currentTitle &&
                    (artist == currentArtist || currentArtist in genericArtists)
                val unsolicitedVersion = avoidVariants && variants.containsMatchIn(candidate.title) &&
                    !variants.containsMatchIn(current.title)
                sameRecording || unsolicitedVersion || (titleKey(candidate.title) to artist) in recentRecordings
            }
            .mapNotNull { candidate ->
                val artist = artistKey(candidate.artist)
                val sameArtist = currentArtist !in genericArtists && artist == currentArtist
                val sameAlbum = currentAlbum !in genericAlbums && currentAlbum == key(candidate.album)
                val playlistMatch = candidate.id in playlistRelatedIds
                val relatedRank = providerRelatedRanks[candidate.id]
                // Never autoplay an unrelated library track simply because its title or length matches.
                if (!sameArtist && !sameAlbum && !playlistMatch && relatedRank == null) return@mapNotNull null
                var score = 0
                if (sameArtist) score += 90
                if (sameAlbum) score += 60
                if (playlistMatch) score += 50
                if (relatedRank != null) score += 44 + (15 - relatedRank.coerceIn(0, 15))
                if (candidate.durationMs > 0 && current.durationMs > 0 &&
                    abs(candidate.durationMs - current.durationMs) < 90_000) score += 2
                if (candidate.liked) score += 8
                val reason = when {
                    sameArtist -> "More by ${current.artist}"
                    sameAlbum -> "From the same album"
                    playlistMatch -> "From your playlists"
                    else -> "Related to this song"
                }
                RecommendationPick(candidate, reason, score)
            }
            .sortedWith(compareByDescending<RecommendationPick> { it.confidence }
                .thenBy { providerRelatedRanks[it.track.id] ?: Int.MAX_VALUE }
                .thenBy { key(it.track.title) }.thenBy { it.track.id })
            .firstOrNull()
    }

    fun titleKey(value: String): String = key(value.replace(variants, " ").replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " "))
    private fun artistKey(value: String): String = key(value).removeSuffix(" official").removeSuffix(" vevo")
        .removeSuffix("vevo").removeSuffix(" topic").trim()
    private fun key(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim().replace(Regex("\\s+"), " ")
}

/** Isolates candidate lookup from scoring so providers can be added without changing the ranker. */
fun interface CandidateProvider { suspend fun candidates(): List<TrackEntity> }

fun interface PlaybackHistory { suspend fun recentlyPlayed(limit: Int): Set<String> }

package app.afterhours.ui

import app.afterhours.data.TrackEntity
import java.text.Normalizer
import java.util.Locale

/** Deterministic relevance ranking. Never mixes nonplayable metadata ahead of audio matches. */
object SearchPriority {
    fun score(query: String, track: TrackEntity): Int {
        val q = normalized(query)
        if (q.length < 2) return -1000
        val title = normalized(track.title)
        val artist = normalized(track.artist)
        val album = normalized(track.album)
        val combined = "$artist $title"
        val tokens = q.split(' ').filter { it.isNotBlank() }
        val relevance = when {
            title == q -> 500
            combined == q || "$title $artist" == q -> 480
            title.startsWith(q) -> 380
            title.contains(q) -> 300
            combined.contains(q) -> 280
            artist == q -> 260
            album == q -> 200
            tokens.all { it in "$title $artist $album" } -> 170
            else -> return -1000
        }
        val requestedAlternate = q.contains("remix") || q.contains("sped up") || q.contains("nightcore") || q.contains("slowed")
        val alternatePenalty = if(!requestedAlternate && listOf("remix","sped up","slowed","nightcore").any { it in title }) 40 else 0
        return relevance + (if(track.playable) 100 else -200) + (if(track.offline) 65 else 0) - alternatePenalty
    }

    private fun normalized(input: String): String {
        val cleaned = Normalizer.normalize(input.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("\\([^)]*(?:official audio|official music video|lyrics? video|visualizer)\\)",RegexOption.IGNORE_CASE), " ")
            .replace(Regex("[^a-z0-9]+"), " ").trim().replace(Regex("\\s+")," ")
        return cleaned
    }
}

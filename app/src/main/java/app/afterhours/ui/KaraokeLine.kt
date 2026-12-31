package app.afterhours.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import app.afterhours.lyrics.LyricLine
import app.afterhours.lyrics.LyricWord

/**
 * A timed segment may be a word, syllable, or punctuation. Keep source spacing
 * rather than inserting a space between each timed segment. Place each complete
 * visual word in one FlowRow item so syllables cannot wrap away from each other.
 */
internal fun karaokeWordGroups(line: LyricLine): List<List<LyricWord>> {
    val tokens = line.words.orEmpty()
    if (tokens.isEmpty()) return emptyList()
    // LRCLIB/TTML sources sometimes omit space characters in token labels even
    // though the displayed line contains them. Re-align in that case instead
    // of visually concatenating every word.
    val adjusted = if (tokens.joinToString("") { it.text }.trim() == line.text.trim()) tokens else {
        var cursor = 0
        val rebuilt = mutableListOf<LyricWord>()
        var okay = true
        for (word in tokens) {
            val trimmed = word.text.trim()
            if (trimmed.isEmpty()) continue
            val position = line.text.indexOf(trimmed, cursor)
            if (position < 0) { okay = false; break }
            val prefix = line.text.substring(cursor, position)
            if (prefix.isNotEmpty()) {
                // A separating space is display-only, not a new timed syllable.
                rebuilt += LyricWord(word.startMs, word.startMs + 1, prefix)
            }
            rebuilt += word.copy(text = trimmed)
            cursor = position + trimmed.length
        }
        if (okay) {
            val suffix = line.text.substring(cursor)
            if (suffix.isNotEmpty()) rebuilt += LyricWord(tokens.last().endMs, tokens.last().endMs + 1, suffix)
            rebuilt
        } else tokens
    }

    val groups = mutableListOf<List<LyricWord>>()
    val current = mutableListOf<LyricWord>()
    // Each word and its trailing space remain together in the wrapping layout.
    // Partial syllables, e.g. 'syl', 'la', 'ble ', remain one visual word.
    for (token in adjusted) {
        for (part in Regex("\\S+\\s*|\\s+").findAll(token.text)) {
            val chunk = part.value
            current += token.copy(text = chunk)
            if (chunk.any(Char::isWhitespace)) {
                groups += current.toList()
                current.clear()
            }
        }
    }
    if (current.isNotEmpty()) groups += current.toList()
    return groups
}

/** Reveals only genuinely timestamped fragments, without guessing syllable timings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KaraokeLine(
    line: LyricLine,
    active: Boolean,
    past: Boolean,
    positionMs: Long,
    fullscreen: Boolean = false
) {
    val accent = if (fullscreen) Color(0xFFF9E1EC) else LocalVisual.current.accent
    val muted = if (fullscreen) Color.White.copy(alpha = if (past) .20f else .37f)
        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (past) .29f else .52f)
    val words = line.words.orEmpty()
    val font = if (fullscreen) {
        if (active) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge
    } else {
        if (active) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
    }
    if (!active || words.isEmpty()) {
        Text(
            line.text,
            modifier = Modifier.fillMaxWidth(),
            style = font,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) accent else muted,
            textAlign = TextAlign.Start
        )
    } else {
        val groups = remember(line) { karaokeWordGroups(line) }
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            groups.forEach { wordGroup ->
                Row(horizontalArrangement = Arrangement.Start) {
                    wordGroup.forEach { segment ->
                        val duration = (segment.endMs - segment.startMs).coerceAtLeast(1L)
                        val progress = ((positionMs - segment.startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        Box {
                            Text(segment.text, style = font, fontWeight = FontWeight.SemiBold, color = muted)
                            Text(
                                segment.text,
                                style = font,
                                fontWeight = FontWeight.SemiBold,
                                color = accent,
                                modifier = Modifier.drawWithContent {
                                    clipRect(right = size.width * progress) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

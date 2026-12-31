package app.afterhours.ui

import app.afterhours.lyrics.LyricLine
import app.afterhours.lyrics.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Test

class KaraokeWordGroupsTest {
    @Test fun syllablesRemainOneVisualWord() {
        val line = LyricLine(12_000, "syllable now", listOf(
            LyricWord(12_000, 12_300, "syl"),
            LyricWord(12_300, 12_600, "la"),
            LyricWord(12_600, 13_000, "ble "),
            LyricWord(13_000, 13_500, "now")
        ))
        val grouped = karaokeWordGroups(line)
        assertEquals(listOf("syllable ", "now"), grouped.map { group -> group.joinToString("") { it.text } })
        assertEquals(listOf(3, 1), grouped.map { it.size })
    }

    @Test fun legacyTtmlWordLabelsCanBeAlignedToDisplayText() {
        val line = LyricLine(1_000, "hello world", listOf(
            LyricWord(1_000, 1_500, "hello"),
            LyricWord(1_500, 2_000, "world")
        ))
        assertEquals("hello world", karaokeWordGroups(line).flatten().joinToString("") { it.text })
    }
}

package app.afterhours.lyrics

import org.junit.Assert.*
import org.junit.Test

class LyricsfileParserTest {
    @Test fun wordTimingIsPreserved() {
        val input = """
            version: '1.0'
            metadata:
              title: Example
            lines:
              - text: 'A synchronized lyric line'
                start_ms: 12000
                end_ms: 15500
                words:
                  - text: 'A '
                    start_ms: 12000
                    end_ms: 12800
                  - text: 'synchronized '
                    start_ms: 12800
                    end_ms: 14000
                  - text: 'lyric '
                    start_ms: 14000
                    end_ms: 14800
                  - text: line
                    start_ms: 14800
                    end_ms: 15500
        """.trimIndent()
        val parsed = requireNotNull(LyricsfileParser.parse(input))
        assertEquals(1, parsed.lines.size)
        assertEquals(12000L, parsed.lines.single().timeMs)
        assertEquals("A synchronized lyric line", parsed.lines.single().text)
        assertEquals(4, parsed.lines.single().words!!.size)
        assertEquals(12800L, parsed.lines.single().words!![0].endMs)
    }

    @Test fun missingWordEndUsesFollowingStart() {
        val input = """
            version: "1.0"
            lines:
              - text: "Feel the music"
                start_ms: 100
                end_ms: 1100
                words:
                  - text: Feel
                    start_ms: 100
                  - text: the
                    start_ms: 480
                  - text: music
                    start_ms: 800
        """.trimIndent()
        val words = requireNotNull(LyricsfileParser.parse(input)).lines.single().words!!
        assertEquals(480L, words[0].endMs)
        assertEquals(800L, words[1].endMs)
        assertEquals(1100L, words[2].endMs)
    }

    @Test fun lineWithoutWordTimingStillWorks() {
        val input = """
            version: "1.0"
            lines:
              - text: 'This whole line is timed'
                start_ms: 500
                end_ms: 1200
        """.trimIndent()
        val parsed = requireNotNull(LyricsfileParser.parse(input))
        assertTrue(parsed.synchronized)
        assertTrue(parsed.lines.single().words.isNullOrEmpty())
    }

    @Test fun unsupportedFutureVersionIsNotGuessed() {
        val input = "version: '2.0'\nlines:\n  - text: Tomorrow\n    start_ms: 100"
        assertNull(LyricsfileParser.parse(input))
    }

}

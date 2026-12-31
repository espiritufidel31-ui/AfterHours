package app.afterhours.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    @Test fun parsesUnicodeMultipleTimestampsAndOffset() {
        val document=LrcParser.parse("""
            [ar:Artist]
            [offset:-50]
            [00:01.20][00:02.3]夜の音楽 🎧
            [00:03.05]بعد منتصف الليل
        """.trimIndent())

        assertNotNull(document)
        assertTrue(document!!.synchronized)
        assertEquals(listOf(1150L,2250L,3000L),document.lines.map { it.timeMs })
        assertEquals("夜の音楽 🎧",document.lines[0].text)
        assertEquals("بعد منتصف الليل",document.lines[2].text)
    }

    @Test fun activeLineUsesBinarySearchAndManualOffset() {
        val lines=LrcParser.parse("[00:01.00]First\n[00:02.00]Second\n[00:03.00]Third")!!.lines

        assertEquals(-1,LrcParser.activeIndex(lines,999))
        assertEquals(0,LrcParser.activeIndex(lines,1000))
        assertEquals(2,LrcParser.activeIndex(lines,2500,500))
    }

    @Test fun plainUnicodeTextIsRetainedWithoutPretendingItIsTimed() {
        val document=LrcParser.parse("[ar:Artist]\nПривет мир\n你好，世界")

        assertNotNull(document)
        assertFalse(document!!.synchronized)
        assertEquals(listOf("Привет мир","你好，世界"),document.lines.map { it.text })
        assertTrue(document.lines.all { it.timeMs==null })
        assertEquals(-1,LrcParser.activeIndex(document.lines,10_000))
    }

    @Test fun metadataOnlyOrEmptyLyricsAreRejected() {
        assertNull(LrcParser.parse("[ar:Artist]\n[offset:120]"))
        assertNull(LrcParser.parse("[00:10.00]"))
    }

    @Test fun enhancedLrcKeepsActualWordTimes() {
        val lyrics=LrcParser.parse("[00:02.00]<00:02.00>Hold <00:02.45>on <00:02.90>tight")!!
        assertEquals("Hold on tight",lyrics.lines.first().text)
        assertEquals(listOf(2000L,2450L,2900L),lyrics.lines.first().words!!.map { it.startMs })
        assertEquals(2450L,lyrics.lines.first().words!![0].endMs)
    }

    @Test fun ttmlWordTimingIsRetained() {
        val lyrics=LrcParser.parse("""<?xml version="1.0"?><tt xmlns="http://www.w3.org/ns/ttml"><body><div>
          <p begin="00:00:03.000" end="00:00:05.000"><span begin="00:00:03.000" end="00:00:03.700">Stay</span> <span begin="00:00:03.700" end="00:00:05.000">here</span></p>
          </div></body></tt>""")!!
        assertEquals("Stay here",lyrics.lines.first().text)
        assertEquals(2,lyrics.lines.first().words!!.size)
        assertEquals(3700L,lyrics.lines.first().words!![1].startMs)
        assertEquals(5000L,lyrics.lines.first().words!![1].endMs)
    }
    @Test fun enhancedLrcSyllableFragmentsDoNotGainSpaces() {
        val lyrics = LrcParser.parse("[00:12.00]<00:12.00>syl<00:12.30>la<00:12.60>ble <00:13.00>now")!!
        val line = lyrics.lines.single()
        assertEquals("syllable now", line.text)
        assertEquals(listOf("syl", "la", "ble ", "now"), line.words!!.map { it.text })
        assertEquals(listOf(12000L, 12300L, 12600L, 13000L), line.words!!.map { it.startMs })
    }

    @Test fun enhancedLrcPreservesWordSpacesAndFractionPrecision() {
        val lyrics = LrcParser.parse("[00:12.345]<00:12.345>Beau<00:12.567>ti<00:12.901>ful <00:13.2>day")!!
        assertEquals("Beautiful day", lyrics.lines.single().text)
        assertEquals(listOf(12345L, 12567L, 12901L, 13200L), lyrics.lines.single().words!!.map { it.startMs })
    }

}

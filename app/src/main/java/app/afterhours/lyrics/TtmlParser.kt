package app.afterhours.lyrics

import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** Word timestamps are read as authored: a line timestamp is never divided into guessed words. */
object TtmlParser {
    private val clock = Regex("^(?:(\\d+):)?(\\d+):(\\d{2})(?:\\.(\\d{1,3}))?$")

    internal fun timeMs(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        clock.matchEntire(text)?.let { m ->
            val hoursOrMinutes = m.groupValues[1].toLongOrNull()
            val minutes = m.groupValues[2].toLong()
            val seconds = m.groupValues[3].toLong()
            if (seconds >= 60 || (hoursOrMinutes != null && minutes >= 60)) return null
            val fraction = m.groupValues[4]
            val millis = fraction.padEnd(3, '0').ifEmpty { "0" }.toLong()
            return if (hoursOrMinutes != null)
                hoursOrMinutes * 3_600_000 + minutes * 60_000 + seconds * 1_000 + millis
            else minutes * 60_000 + seconds * 1_000 + millis
        }
        return text.removeSuffix("ms").toLongOrNull()?.takeIf { text.endsWith("ms") }
            ?: text.removeSuffix("s").toDoubleOrNull()?.takeIf { text.endsWith("s") }?.times(1000)?.toLong()
    }

    fun parse(xml: String, source: String = "TTML lyrics"): LyricsDocument? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        val xmlDoc = factory.newDocumentBuilder().parse(xml.byteInputStream())
        val elements = xmlDoc.getElementsByTagNameNS("*", "p")
        val lines = mutableListOf<LyricLine>()
        for (i in 0 until elements.length) {
            val paragraph = elements.item(i) as? Element ?: continue
            val text = paragraph.textContent.replace(Regex("\\s+"), " ").trim()
            if (text.isBlank()) continue
            val lineStart = timeMs(paragraph.getAttribute("begin"))
            val lineEnd = timeMs(paragraph.getAttribute("end"))
            val wordElements = paragraph.getElementsByTagNameNS("*", "span")
            val words = mutableListOf<LyricWord>()
            for (j in 0 until wordElements.length) {
                val span = wordElements.item(j) as? Element ?: continue
                // Skip containers with nested spans so syllables aren't duplicated.
                if (span.getElementsByTagNameNS("*", "span").length > 0) continue
                val label = span.textContent.replace(Regex("\\s+"), " ").trim()
                val start = timeMs(span.getAttribute("begin"))
                if (label.isNotBlank() && start != null) {
                    val end = timeMs(span.getAttribute("end")) ?: (start + 450)
                    words += LyricWord(start, end.coerceAtLeast(start + 1), label)
                }
            }
            val ordered = words.sortedBy { it.startMs }
            val displayText=if(ordered.size>1 && text.none(Char::isWhitespace)) ordered.joinToString(" ") { it.text } else text
            lines += LyricLine(lineStart ?: ordered.firstOrNull()?.startMs,
                displayText, ordered.mapIndexed { j, word ->
                    // A missing explicit end can safely stop when the following word starts.
                    word.copy(endMs = minOf(word.endMs, ordered.getOrNull(j + 1)?.startMs ?: (lineEnd ?: Long.MAX_VALUE)).coerceAtLeast(word.startMs + 1))
                }.takeIf { it.isNotEmpty() })
        }
        lines.sortedBy { it.timeMs ?: Long.MAX_VALUE }.takeIf { it.isNotEmpty() }?.let {
            LyricsDocument("", "", "", it, it.any { line -> line.timeMs != null }, source)
        }
    }.getOrNull()
}

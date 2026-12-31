package app.afterhours.lyrics

/**
 * A deliberately narrow reader for LRCLIB Lyricsfile 1.0 timing data.
 * Handles `lines[].words[]` without interpreting arbitrary YAML tags or object constructors.
 * Unknown fields are ignored. Unsupported documents fall back to LRC/plain lyrics.
 * The Lyricsfile 1.0 specification is still a draft.
 */
object LyricsfileParser {
    private data class Token(var text: String = "", var start: Long? = null, var end: Long? = null)
    private data class Line(var text: String = "", var start: Long? = null, var end: Long? = null, val words: MutableList<Token> = mutableListOf())

    fun parse(sourceText: String, source: String = "LRCLIB Lyricsfile"): LyricsDocument? {
        if (sourceText.length > 1_000_000) return null
        // Draft format 1.0 requires an exact version. Unknown revisions are not silently interpreted.
        if (!Regex("(?m)^version: +[\"']?1\\.0[\"']? *$").containsMatchIn(sourceText)) return null
        val rows = mutableListOf<Line>()
        var inLines = false
        var inWords = false
        var line: Line? = null
        var word: Token? = null
        var lineIndent = -1
        var wordsIndent = -1
        var wordIndent = -1
        for (raw in sourceText.lineSequence()) {
            if (raw.isBlank() || raw.trimStart().startsWith('#') || raw.startsWith('\t')) continue
            val indent = raw.indexOfFirst { it != ' ' }.coerceAtLeast(0)
            val code = raw.substring(indent).trimEnd()
            if (indent == 0) {
                inLines = code == "lines:"
                inWords = false
                line = null
                word = null
                continue
            }
            if (!inLines) continue
            if (lineIndent >= 0 && indent <= lineIndent && !code.startsWith("- ") && code != "-") {
                inWords = false
            }
            if (code == "-" || code.startsWith("- ")) {
                if (line == null || !inWords || indent <= lineIndent) {
                    if (line != null && indent > lineIndent) continue
                    lineIndent = indent
                    line = Line().also(rows::add)
                    word = null
                    inWords = false
                    parseField(code.removePrefix("-").trimStart(), line!!, null)
                } else if (inWords && indent > wordsIndent) {
                    wordIndent = indent
                    word = Token().also { line!!.words.add(it) }
                    parseField(code.removePrefix("-").trimStart(), null, word)
                }
                continue
            }
            if (line == null) continue
            if (code == "words:" && indent > lineIndent) {
                inWords = true
                wordsIndent = indent
                word = null
                continue
            }
            if (inWords && word != null && indent > wordIndent) {
                parseField(code, null, word)
            } else if (indent > lineIndent && (!inWords || indent <= wordsIndent)) {
                parseField(code, line, null)
            }
        }
        val result = rows.mapIndexedNotNull { index, item ->
            val nextLineStart = rows.drop(index + 1).firstNotNullOfOrNull { it.start }
            val lineStart = item.start ?: item.words.firstNotNullOfOrNull { it.start }
            val lineEnd = item.end ?: nextLineStart ?: (lineStart?.plus(3_000))
            val timedWords = item.words.mapIndexedNotNull { i, token ->
                val start = token.start ?: return@mapIndexedNotNull null
                if (token.text.isBlank()) return@mapIndexedNotNull null
                val next = item.words.drop(i + 1).firstNotNullOfOrNull { it.start }
                val end = token.end ?: next ?: lineEnd ?: (start + 450)
                LyricWord(start.coerceAtLeast(0), end.coerceAtLeast(start + 1), token.text)
            }
            val renderedText = item.text.ifBlank { item.words.joinToString(" ") { it.text.trim() } }
            if (renderedText.isBlank()) null else LyricLine(lineStart?.coerceAtLeast(0), renderedText, timedWords.takeIf { it.isNotEmpty() })
        }.sortedBy { it.timeMs ?: Long.MAX_VALUE }
        return result.takeIf { it.isNotEmpty() }?.let {
            LyricsDocument("", "", "", it, it.any { row -> row.timeMs != null }, source)
        }
    }

    private fun parseField(code: String, line: Line?, word: Token?) {
        val colon = code.indexOf(':')
        if (colon < 1) return
        val name = code.substring(0, colon).trim()
        val value = code.substring(colon + 1).trim()
        when (name) {
            "text" -> { val text = scalar(value); if (line != null) line.text = text else if (word != null) word.text = text }
            "start_ms" -> value.toLongOrNull()?.takeIf { it in 0..86_400_000 }?.let { if (line != null) line.start = it else if (word != null) word.start = it }
            "end_ms" -> value.toLongOrNull()?.takeIf { it in 0..86_400_000 }?.let { if (line != null) line.end = it else if (word != null) word.end = it }
        }
    }

    // Common YAML scalars. Explicitly reject tagged or multiline values instead of misreading them.
    private fun scalar(value: String): String {
        if (value.startsWith("!!") || value == "|" || value == ">" || value == "|-") return ""
        if (value.length >= 2 && value.first() == '\'' && value.last() == '\'')
            return value.substring(1, value.lastIndex).replace("''", "'")
        if (value.length >= 2 && value.first() == '"' && value.last() == '"') {
            return runCatching { com.google.gson.JsonParser.parseString(value).asString }.getOrElse {
                value.substring(1, value.lastIndex).replace("\\\"", "\"")
            }
        }
        return value.substringBefore(" # ")
    }
}

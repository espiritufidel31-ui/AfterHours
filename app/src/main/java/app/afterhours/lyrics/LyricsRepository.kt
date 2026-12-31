package app.afterhours.lyrics

import app.afterhours.BuildConfig
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import app.afterhours.data.TrackEntity
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

data class LyricWord(val startMs: Long, val endMs: Long, val text: String)
// Nullable for compatibility with Gson caches written by v0.2.6.
data class LyricLine(val timeMs: Long?, val text: String, val words: List<LyricWord>? = null)
data class LyricsDocument(val title: String, val artist: String, val album: String, val lines: List<LyricLine>, val synchronized: Boolean, val source: String, val durationMs:Long=0,val trackId:String="")

object LrcParser {
    private val stamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val wordStamp = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")
    private fun milliseconds(match: MatchResult): Long {
        val fraction = match.groupValues[3]
        return match.groupValues[1].toLong() * 60_000 + match.groupValues[2].toLong() * 1_000 +
            when (fraction.length) { 1 -> fraction.toLong()*100; 2 -> fraction.toLong()*10; 3 -> fraction.toLong(); else -> 0 }
    }
    fun parse(text: String, source: String = "Local lyrics"): LyricsDocument? {
        if (text.trimStart().startsWith("<?xml") || text.contains("<tt ") || text.contains("<tt>"))
            return TtmlParser.parse(text, source)
        if (text.lineSequence().any { it.trim() == "lines:" } && text.lineSequence().any { it.trim().startsWith("version:") })
            return LyricsfileParser.parse(text, source)
        val lines = mutableListOf<LyricLine>()
        var offset = 0L
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("[offset:", true)) {
                offset = line.substringAfter(':').substringBefore(']').trim().toLongOrNull() ?: 0L
            } else {
                val matches = stamp.findAll(line).toList()
                if (matches.isEmpty()) {
                    if (line.isNotBlank() && !line.startsWith("[") && !line.startsWith("<!--")) lines += LyricLine(null, line)
                } else {
                    val content = line.substring(matches.last().range.last + 1)
                    val wordMatches = wordStamp.findAll(content).toList()
                    // Keep the authored spacing. Timed chunks may be whole words OR
                    // successive syllables of the same word; never insert spaces.
                    val visibleText = content.replace(wordStamp, "").trim()
                    if (visibleText.isNotBlank()) matches.forEach { match ->
                        val timedSegments = wordMatches.mapIndexedNotNull { i, token ->
                            val fragment = content.substring(
                                token.range.last + 1,
                                wordMatches.getOrNull(i + 1)?.range?.first ?: content.length
                            )
                            if (fragment.isEmpty()) null else {
                                val start = (milliseconds(token) + offset).coerceAtLeast(0)
                                val following = wordMatches.getOrNull(i + 1)?.let(::milliseconds)
                                val end = ((following ?: (milliseconds(token) + 650L)) + offset)
                                    .coerceAtLeast(start + 1)
                                LyricWord(start, end, fragment)
                            }
                        }
                        lines += LyricLine(
                            (milliseconds(match) + offset).coerceAtLeast(0),
                            visibleText,
                            timedSegments.takeIf { it.isNotEmpty() }
                        )
                    }
                }
            }
        }
        val sorted = lines.sortedBy { it.timeMs ?: Long.MAX_VALUE }
        return sorted.takeIf { it.isNotEmpty() }?.let { LyricsDocument("", "", "", it, it.any { row -> row.timeMs != null }, source) }
    }

    fun activeIndex(lines: List<LyricLine>, positionMs: Long, manualOffsetMs: Long = 0): Int {
        var low = 0; var high = lines.lastIndex; var answer = -1
        val time = (positionMs + manualOffsetMs).coerceAtLeast(0)
        while (low <= high) {
            val mid = (low + high) ushr 1
            val at = lines[mid].timeMs
            if (at != null && at <= time) { answer = mid; low = mid + 1 } else high = mid - 1
        }
        return answer
    }
}

/** Reads user-provided local text first, then uses LRCLIB's public signature API. */
class LyricsRepository(private val context: Context, private val http: OkHttpClient) {
    private val directory = File(context.filesDir, "lyrics").apply { mkdirs() }
    private val gson = Gson()
    private val requestRateLock=Any()
    private var nextRequestElapsedMs=0L
    @Volatile private var retryAfterElapsedMs = 0L
    @Volatile private var requestFailed=false

    suspend fun load(track: TrackEntity): LyricsDocument? = withContext(Dispatchers.IO) {
        localLyrics(track)?.let { return@withContext it }
        val cache = cacheFile(track)
        val cached=if(cache.isFile) runCatching { gson.fromJson(cache.readText(), LyricsDocument::class.java) }.getOrNull() else null
        if(cached?.lines?.any { !it.words.isNullOrEmpty() }==true) return@withContext cached
        requestFailed=false
        // Existing line-synced caches should be given one chance to upgrade to true word timings.
        // Keep a separate short-lived marker so every replay doesn't trigger remote searches.
        val wordCheck=File(directory,"${key(track)}.word-checked")
        if(!wordCheck.isFile || System.currentTimeMillis()-wordCheck.lastModified()>7*24*60*60*1000L) {
            val better=runCatching { findWordSyncedTtml(track) }.getOrNull()
                ?: if (cached != null) runCatching { findWordSyncedLrclib(track) }.getOrNull() else null
            if(better!=null) { cache.writeText(gson.toJson(better)); wordCheck.writeText("matched"); return@withContext better }
            if(!requestFailed) wordCheck.writeText("no reliable match")
        }
        if(cached!=null) return@withContext cached
        val miss = missFile(track)
        if (miss.isFile && System.currentTimeMillis() - miss.lastModified() < 6 * 60 * 60 * 1000L) return@withContext null
        if (SystemClockCompat.elapsedRealtime() < retryAfterElapsedMs) return@withContext null
        requestFailed=false

        val exact = endpoint("get")
            .addQueryParameter("track_name", track.title.take(180))
            .addQueryParameter("artist_name", track.artist.take(180))
            .apply { if (track.album.isNotBlank()) addQueryParameter("album_name", track.album.take(180)); if (track.durationMs > 0) addQueryParameter("duration", (track.durationMs / 1000.0).toString()) }
            .build()
        var result = request(exact)?.let { body ->
            runCatching { parseRecord(JsonParser.parseString(body).asJsonObject, "LRCLIB") }.getOrNull()
        }?.takeIf { matches(track, it) }
        if (result == null && SystemClockCompat.elapsedRealtime() >= retryAfterElapsedMs) {
            val search = endpoint("search").addQueryParameter("q", "${track.title} ${track.artist}".take(280)).build()
            val records = request(search)?.let { body -> runCatching { JsonParser.parseString(body).asJsonArray.mapNotNull { if (it.isJsonObject) parseRecord(it.asJsonObject, "LRCLIB") else null } }.getOrNull() }.orEmpty()
            result = records.filter { matches(track, it) }.maxByOrNull { matchScore(track, it) }
        }
        if (result == null && !requestFailed) miss.writeText("not found") else if(result!=null) {
            cache.writeText(gson.toJson(result)); miss.delete()
        }
        result
    }

    /** Upgrade an older line-only cache when LRCLIB gains a true Lyricsfile word transcript. */
    private suspend fun findWordSyncedLrclib(track: TrackEntity): LyricsDocument? {
        if (track.title.isBlank() || track.artist.isBlank() || track.artist == "Unknown artist") return null
        val exact = endpoint("get")
            .addQueryParameter("track_name", track.title.take(180))
            .addQueryParameter("artist_name", track.artist.take(180))
            .apply {
                if (track.album.isNotBlank()) addQueryParameter("album_name", track.album.take(180))
                if (track.durationMs > 0) addQueryParameter("duration", (track.durationMs / 1000.0).toString())
            }.build()
        val document = request(exact)?.let { body ->
            runCatching { parseRecord(JsonParser.parseString(body).asJsonObject, "LRCLIB") }.getOrNull()
        }
        return document?.takeIf { matches(track, it) && it.lines.any { line -> !line.words.isNullOrEmpty() } }
    }

    /** AMLL's public, no-login TTML catalog. Require a strong title and artist match. */
    private suspend fun findWordSyncedTtml(track:TrackEntity):LyricsDocument? {
        if(track.title.isBlank() || track.artist.isBlank() || track.artist=="Unknown artist" || track.durationMs<=0) return null
        val title=lyricSearchTitle(track)
        val search=HttpUrl.Builder().scheme("https").host("api.amll.dev").addPathSegments("v1/lyrics/search")
            .addQueryParameter("musicName",title.take(120)).addQueryParameter("artistName",track.artist.take(120))
            .addQueryParameter("pageSize","10").build()
        val items=request(search)?.let { JsonParser.parseString(it).asJsonObject.getAsJsonObject("data")?.getAsJsonArray("items") }
            ?: return null
        val candidate=items.take(10).firstOrNull { element ->
            if(!element.isJsonObject) false else {
                val row=element.asJsonObject
                val titles=row.getAsJsonArray("musicNames")?.mapNotNull { it.asString } ?: emptyList()
                val artists=row.getAsJsonArray("artistNames")?.mapNotNull { it.asString } ?: emptyList()
                titles.any { normalize(it)==normalize(title) } &&
                    artists.any { normalize(it)==normalize(track.artist) || normalize(track.artist).contains(normalize(it)) && normalize(it).length>3 }
            }
        }?.asJsonObject ?: return null
        val id=candidate.get("id")?.asString ?: return null
        if(!id.matches(Regex("[0-9]{1,18}"))) return null
        val get=HttpUrl.Builder().scheme("https").host("api.amll.dev").addPathSegments("v1/lyrics/get")
            .addQueryParameter("id",id).build()
        val xml=request(get)?.let { JsonParser.parseString(it).asJsonObject.getAsJsonObject("data")?.getString("lyrics") }
            ?: return null
        val parsed=TtmlParser.parse(xml,"AMLL TTML") ?: return null
        if(parsed.lines.none { !it.words.isNullOrEmpty() } || parsed.lines.last().timeMs?.let { it>track.durationMs+6_000 }==true) return null
        return parsed.copy(title=track.title,artist=track.artist,album=track.album,durationMs=track.durationMs)
    }

    private fun lyricSearchTitle(track:TrackEntity):String {
        val title=track.title.trim()
        val prefix=title.split(Regex("\\s+[-–—]\\s+"),limit=2)
        val withoutArtist=if(prefix.size==2 && normalize(prefix[0])==normalize(track.artist)) prefix[1] else title
        return withoutArtist.replace(Regex("(?i)\\s*(?:\\(|\\[)(official (music )?video|official audio|lyrics? video|visualizer|audio)(?:\\)|\\]).*$"),"")
            .trim().ifBlank { title }
    }

    suspend fun importUserLyrics(track: TrackEntity, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText().take(1_000_001) }
            ?: error("Could not read the selected lyrics file")
        require(text.length <= 1_000_000) { "Lyrics file is larger than 1 MB" }
        val parsed = LrcParser.parse(text, "Imported lyrics") ?: error("That file contains no readable lyric lines")
        File(directory, "${key(track)}.lrc").writeText(text)
        cacheFile(track).delete(); missFile(track).delete()
        parsed.lines.isNotEmpty()
    }

    private fun localLyrics(track: TrackEntity): LyricsDocument? {
        val imported = File(directory, "${key(track)}.lrc")
        if (imported.isFile) LrcParser.parse(imported.readText(), "Imported lyrics")?.let { return it }
        val uri = runCatching { Uri.parse(track.localUri) }.getOrNull()
        if (uri?.scheme == "file") {
            val audio = uri.path?.let(::File)
            val sidecar = audio?.let { File(it.parentFile, it.nameWithoutExtension + ".lrc") }
            if (sidecar?.isFile == true) LrcParser.parse(sidecar.readText(), "Local LRC file")?.let { return it }
            if (audio?.isFile == true) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(audio.absolutePath)
                    // METADATA_KEY_TIMED_TEXT is 16 in Android's public MediaMetadataRetriever API.
                    val embedded = runCatching { retriever.extractMetadata(16) }.getOrNull()
                    embedded?.let { LrcParser.parse(it, "Embedded audio lyrics") }?.let { return it }
                } catch (_: Exception) { } finally { runCatching { retriever.release() } }
            }
        }
        return null
    }

    private fun endpoint(path: String): HttpUrl.Builder = HttpUrl.Builder().scheme("https").host("lrclib.net").addPathSegments("api/$path")
    private suspend fun request(url: HttpUrl): String? {
        if(SystemClockCompat.elapsedRealtime() < retryAfterElapsedMs) return null
        val waitMs=synchronized(requestRateLock) {
            val now=SystemClockCompat.elapsedRealtime()
            val scheduled=maxOf(now,nextRequestElapsedMs)
            nextRequestElapsedMs=scheduled+250
            scheduled-now
        }
        if(waitMs>0) delay(waitMs)
        if(SystemClockCompat.elapsedRealtime() < retryAfterElapsedMs) return null
        val response = try {
            http.newCall(Request.Builder().url(url).header("User-Agent", "AfterHours/${BuildConfig.VERSION_NAME} (Android; package app.afterhours.music)").build()).execute()
        } catch (_: Exception) { requestFailed=true;return null }
        response.use {
            if (it.code == 429) {
                val seconds = it.header("Retry-After")?.toLongOrNull()?.coerceIn(1, 3600) ?: 60L
                retryAfterElapsedMs = SystemClockCompat.elapsedRealtime() + seconds * 1000
                requestFailed=true
                return null
            }
            if(it.code>=500) requestFailed=true
            if (!it.isSuccessful) return null
            return it.body?.string()?.takeIf { body -> body.length <= 2_000_000 }
        }
    }

    private fun parseRecord(record: JsonObject, source: String): LyricsDocument? {
        val title = record.getString("trackName") ?: record.getString("name") ?: return null
        val artist = record.getString("artistName") ?: return null
        val album = record.getString("albumName").orEmpty()
        val durationMs = (record.get("duration")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble }.getOrNull() }?.times(1000))?.toLong() ?: 0L
        val synced = record.getString("syncedLyrics")
        val plain = record.getString("plainLyrics")
        // The newer Lyricsfile field is LRCLIB's only reliable word-timing source.
        // Prefer it over the legacy line-only LRC when both are available.
        val richer = record.getString("lyricsfile")?.let { LyricsfileParser.parse(it, "LRCLIB word sync") }
        val lyrics = richer?.takeIf { it.lines.any { row -> !row.words.isNullOrEmpty() } }
            ?: synced?.let { LrcParser.parse(it, source) }
            ?: richer
            ?: plain?.let { LrcParser.parse(it, source) }
            ?: return null
        return lyrics.copy(title = title, artist = artist, album = album,
            synchronized = lyrics.synchronized, durationMs = durationMs)
    }

    private fun matches(track: TrackEntity, doc: LyricsDocument): Boolean = matchScore(track, doc) >= 78
    private fun matchScore(track: TrackEntity, doc: LyricsDocument): Int {
        var score = 0
        if (normalize(track.title) == normalize(doc.title)) score += 48 else if (similar(track.title, doc.title) >= .86) score += 34
        if (normalize(track.artist) == normalize(doc.artist)) score += 42 else if (similar(track.artist, doc.artist) >= .80) score += 26
        if (track.album.isNotBlank() && doc.album.isNotBlank() && normalize(track.album) == normalize(doc.album)) score += 8
        if(track.durationMs>0 && doc.durationMs>0) {
            val delta=kotlin.math.abs(track.durationMs-doc.durationMs)
            if(delta<=3_000) score+=10 else if(delta>5_000) score-=30 else score-=5
        }
        return score
    }

    /** Forces a fresh lookup without removing lyrics the listener imported manually. */
    suspend fun invalidateAutomatic(track: TrackEntity) = withContext(Dispatchers.IO) {
        cacheFile(track).delete()
        missFile(track).delete()
        File(directory, "${key(track)}.word-checked").delete()
    }

    private fun cacheFile(track: TrackEntity) = File(directory, "${key(track)}.json")
    private fun missFile(track: TrackEntity) = File(directory, "${key(track)}.miss")
    private fun key(track: TrackEntity) = digest("${normalize(track.title)}|${normalize(track.artist)}|${normalize(track.album)}|${track.durationMs / 1000}")
    private fun normalize(value: String): String = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim().replace(Regex("\\s+"), " ")
    private fun similar(a: String, b: String): Double { val aa=normalize(a).split(' ').toSet(); val bb=normalize(b).split(' ').toSet(); return if(aa.isEmpty() || bb.isEmpty()) 0.0 else aa.intersect(bb).size.toDouble()/aa.union(bb).size }
    private fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    private fun JsonObject.getString(name: String): String? = get(name)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asString?.takeIf(String::isNotBlank)
}

private object SystemClockCompat { fun elapsedRealtime() = android.os.SystemClock.elapsedRealtime() }

package app.afterhours.data

import android.text.Html
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.QueryMap
import retrofit2.http.Url
import java.util.concurrent.TimeUnit
import java.io.IOException
import java.net.SocketTimeoutException
import app.afterhours.catalog.CatalogGateway
import app.afterhours.catalog.CatalogItem
import app.afterhours.catalog.CatalogPage
import java.security.MessageDigest

interface CatalogApi {
    @GET suspend fun request(@Url url: String, @QueryMap params: Map<String, String>): JsonObject
}
data class CatalogCollection(val id: String, val title: String, val artist: String, val type: String, val source: String, val artwork: String = "", val url: String = "")
data class SearchResults(val tracks: List<TrackEntity> = emptyList(), val collections: List<CatalogCollection> = emptyList(), val note: String = "",val nextToken:String="")
private fun JsonObject.s(key: String) = get(key)?.takeUnless { it.isJsonNull }?.asString.orEmpty()
private fun JsonObject.n(key: String) = s(key).toLongOrNull() ?: 0
private fun clean(value: String) = Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("\\s+"), " ").trim()

class DiscoveryRepository(val client: OkHttpClient) {
    private val publicCatalogLazy=lazy { CatalogGateway(client) }
    private val publicCatalog by publicCatalogLazy
    private val api = Retrofit.Builder().baseUrl("https://commons.wikimedia.org/").client(client).addConverterFactory(GsonConverterFactory.create()).build().create(CatalogApi::class.java)
    private val mbMutex=Mutex()
    private var lastMb=0L
    private val cache=object : LinkedHashMap<String, Pair<Long,SearchResults>>(20,.75f,true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long,SearchResults>>?) = size>24
    }
    fun cancelActiveSearch() {
        if(publicCatalogLazy.isInitialized()) publicCatalog.cancelActiveRequest()
    }
    suspend fun search(query: String, source: String, kind: String, settings: UserSettings,nextToken:String=""): SearchResults = withContext(Dispatchers.IO) {
        require(!settings.offlineOnly) { "Offline-only mode is on. Your library is still available." }
        val key="$source:$kind:$query:${settings.quality}:${settings.jamendoId}:$nextToken"
        synchronized(cache) { cache[key] }?.takeIf { System.currentTimeMillis()-it.first < 15*60_000 }?.let { return@withContext it.second }
        val result=try {
            when(source) {
                "YouTube (unofficial)" -> catalogResult(publicCatalog.search(query.ifBlank { "indie music" },kind,nextToken))
                "Audius" -> audius(query)
                "Commons" -> commons(query)
                else -> error("Choose YouTube (unofficial), Audius, or Commons. These search sources need no developer ID.")
            }
        } catch(e:CancellationException) {
            throw e
        } catch(e:Exception) {
            if(isTimeout(e)) {
                val message=if(source=="YouTube (unofficial)")
                    "YouTube search timed out. This unofficial source may be slow or unreachable; check your internet connection or try Audius/Commons."
                else "$source search timed out. Check your internet connection and try again."
                throw IOException(message,e)
            }
            throw e
        }
        synchronized(cache) { cache[key]=System.currentTimeMillis() to result }
        result
    }
    private fun isTimeout(error:Throwable):Boolean {
        var cause:Throwable?=error
        while(cause!=null) {
            if(cause is SocketTimeoutException || cause.message?.contains("timeout",ignoreCase=true)==true) return true
            cause=cause.cause
        }
        return false
    }
    private fun catalogResult(page:CatalogPage)=SearchResults(
        tracks=page.items.filter { it.type=="Songs" }.map { t->TrackEntity(id=t.id,title=t.title,artist=recordingArtist(t.title,t.uploader),durationMs=t.durationSeconds*1000,artwork=t.artwork,source="YOUTUBE",sourceUrl=t.url,license="Source recording rights apply",inLibrary=false,versionLabel=t.version,uploaderVerified=t.uploaderVerified,cachePermission="RESTRICTED",savePermission="RESTRICTED") },
        collections=page.items.filter { it.type!="Songs" }.map { CatalogCollection(it.id,it.title,it.uploader,it.type,"YOUTUBE",it.artwork,it.url) },
        note="Unofficial YouTube connection • personal replay cache is controlled in Settings. Fully cached songs can play offline; uploader names do not verify recording rights.",nextToken=page.nextToken)

    /** Recognize explicit 'Artist - Track' uploads; otherwise preserve the uploader identity. */
    private fun recordingArtist(title:String,uploader:String):String {
        val prefix=title.split(Regex("\\s+[-–—]\\s+"),limit=2).takeIf { it.size==2 }?.first()?.trim()
        return if(prefix!=null && prefix.length in 2..60 &&
            !Regex("(?i)\\b(playlist|mix|radio|lyrics|nightcore|slowed|sped up)\\b").containsMatchIn(prefix)) prefix
        else uploader
    }

    /** A no-key online radio pool tied to the current YouTube video. */
    suspend fun related(track:TrackEntity, settings:UserSettings):List<TrackEntity> = withContext(Dispatchers.IO) {
        if(settings.offlineOnly || track.source!="YOUTUBE" || !track.sourceUrl.startsWith("https://")) emptyList()
        else catalogResult(publicCatalog.related(track.sourceUrl)).tracks.take(75)
    }

    /** Search expands the candidate pool only. The ranker must establish artist affinity. */
    suspend fun artistRadio(track:TrackEntity,settings:UserSettings):List<TrackEntity> = withContext(Dispatchers.IO) {
        val artist=track.artist.trim()
        if(settings.offlineOnly || track.source!="YOUTUBE" || artist.length !in 2..65 ||
            artist.equals("Unknown artist",ignoreCase=true)) emptyList()
        else catalogResult(publicCatalog.search("$artist songs", "Songs")).tracks.take(35)
    }

    private suspend fun audius(query:String):SearchResults {
        val endpoint=if(query.isBlank()) "https://api.audius.co/v1/tracks/trending" else "https://api.audius.co/v1/tracks/search"
        val params=mutableMapOf("app_name" to "AfterHours","limit" to "30")
        if(query.isNotBlank()) params["query"]=query
        val data=api.request(endpoint,params)
        return SearchResults(data.getAsJsonArray("data")?.mapNotNull { audiusTrack(it.asJsonObject) }.orEmpty(),note="Audius • public creator uploads. Covers and remixes retain their labels. Retained cache/download permission is unverified, so this adapter streams only.")
    }
    private fun audiusTrack(t:JsonObject):TrackEntity? {
        if(t.s("is_streamable")!="true" || t.s("is_stream_gated")=="true" || t.n("duration")<=0) return null
        val user=t.getAsJsonObject("user") ?: return null
        val id=t.s("id")
        val artwork=t.getAsJsonObject("artwork")?.let { a -> a.s("1000x1000").ifBlank { a.s("480x480") } }.orEmpty()
        return TrackEntity(id="audius:$id",title=t.s("title"),artist=user.s("name"),durationMs=t.n("duration")*1000,artwork=artwork,source="AUDIUS",sourceUrl="https://audius.co"+t.s("permalink"),license=t.s("license").ifBlank { "Uploader rights apply" },inLibrary=false,versionLabel=CatalogGateway.version(t.s("title")),uploaderVerified=user.s("is_verified")=="true",cachePermission="UNKNOWN",savePermission="UNKNOWN",mimeType="audio/mpeg")
    }

    /** Called on the loader thread. A complete eligible local asset is checked before this call. */
    suspend fun resolve(track:TrackEntity,settings:UserSettings):AudioAssetEntity = withContext(Dispatchers.IO) {
        require(!settings.offlineOnly) { "Offline-only mode: this song isn't fully cached." }
        val policy=SourcePolicy.capability(track)
        val url:String;val mime:String;val extension:String;val rendition:String;val expiry:Long
        var resolvedVersion=""
        when(track.source) {
            "YOUTUBE" -> {
                val a=publicCatalog.resolve(track.sourceUrl,settings.quality=="mp32")
                url=a.url;mime=a.mime;extension=a.extension;rendition=a.rendition;expiry=a.expiresAt
                resolvedVersion=a.mediaVersion
            }
            "AUDIUS" -> {
                val id=track.id.removePrefix("audius:")
                val data=api.request("https://api.audius.co/v1/tracks/$id",mapOf("app_name" to "AfterHours"))
                val fresh=data.getAsJsonArray("data")?.firstOrNull()?.asJsonObject?.let(::audiusTrack) ?: error("This track is unavailable or gated.")
                require(fresh.playable)
                url="https://api.audius.co/v1/tracks/$id/stream?app_name=AfterHours";mime="audio/mpeg";extension="mp3";rendition="public-mp3";expiry=System.currentTimeMillis()+120_000
            }
            else -> {
                require(track.streamUrl.startsWith("https://")) { "No playable public audio URL" }
                url=track.streamUrl;mime=track.mimeType.ifBlank { mimeForUrl(url) };extension=extensionForMime(mime)
                rendition="original-$extension";expiry=Long.MAX_VALUE
            }
        }
        val version=resolvedVersion.ifBlank { track.mediaVersion.ifBlank { track.streamUrl.substringBefore('?').ifBlank { track.id } } }
        val key=MessageDigest.getInstance("SHA-256").digest("${track.id}|$version|$rendition|$mime".toByteArray()).joinToString("") { "%02x".format(it) }
        AudioAssetEntity(key,track.id,rendition,version,url,mime,extension,expiry,policy.retainedCache.name,policy.permanentSave.name)
    }
    companion object {
        fun extensionForMime(type:String):String=when(type.substringBefore(';').lowercase()) {
            "audio/mpeg","audio/mp3"->"mp3";"audio/ogg","application/ogg"->"ogg";"audio/opus"->"opus";"audio/mp4","audio/x-m4a"->"m4a";"audio/webm"->"webm";"audio/flac","audio/x-flac"->"flac";"audio/wav","audio/x-wav","audio/vnd.wave"->"wav"; else->error("Unsupported audio container: $type")
        }
        fun mimeForUrl(url:String):String=when(url.substringBefore('?').substringAfterLast('.').lowercase()) {
            "ogg","oga"->"audio/ogg";"opus"->"audio/opus";"m4a","mp4"->"audio/mp4";"webm"->"audio/webm";"flac"->"audio/flac";"wav"->"audio/wav";"mp3"->"audio/mpeg"; else->"application/octet-stream"
        }
        fun allowedCommonsLicense(name: String,url:String): Boolean {
            val n=name.lowercase()
            return n=="public domain" || n=="cc0" || ((n.startsWith("cc by ") || n.startsWith("cc by-sa ")) && (url.startsWith("https://creativecommons.org/licenses/") || url.startsWith("http://creativecommons.org/licenses/")))
        }
    }
    private suspend fun commons(query: String): SearchResults {
        val json=api.request("https://commons.wikimedia.org/w/api.php", mapOf("action" to "query","format" to "json","generator" to "search", "gsrnamespace" to "6","gsrlimit" to "12","gsrsearch" to "${query.ifBlank { "piano music" }} filetype:audio", "prop" to "imageinfo","iiprop" to "url|mime|size|sha1|extmetadata|metadata", "iiextmetadatafilter" to "Artist|LicenseShortName|LicenseUrl|Attribution|ObjectName"))
        val tracks=json.getAsJsonObject("query")?.getAsJsonObject("pages")?.entrySet()?.mapNotNull { (_,v) -> commonsTrack(v.asJsonObject) }.orEmpty()
        return SearchResults(tracks, note="Wikimedia Commons • freely licensed recordings. Catalog quality and coverage vary. Attribution is shown in track details.")
    }
    private fun commonsTrack(page: JsonObject): TrackEntity? {
        val info=page.getAsJsonArray("imageinfo")?.firstOrNull()?.asJsonObject ?: return null
        val mime=info.s("mime")
        if(!(mime.startsWith("audio/") && mime!="audio/midi" && mime!="audio/x-midi" || mime=="application/ogg")) return null
        val ext=info.getAsJsonObject("extmetadata") ?: return null
        fun value(k:String)=clean(ext.getAsJsonObject(k)?.s("value").orEmpty())
        val license=value("LicenseShortName")
        if(!allowedCommonsLicense(license,value("LicenseUrl"))) return null
        val attribution=value("Artist").ifBlank { value("Attribution") }
        if(license.lowercase().startsWith("cc by") && attribution.isBlank()) return null
        val url=info.s("url")
        if(!url.startsWith("https://upload.wikimedia.org/")) return null
        val duration=info.getAsJsonArray("metadata")?.firstOrNull { it.asJsonObject.s("name")=="length" }?.asJsonObject?.s("value")?.toDoubleOrNull()?.times(1000)?.toLong() ?: 0L
        val name=page.s("title")
        return TrackEntity(id="commons:${page.s("pageid")}", title=value("ObjectName").ifBlank { name.removePrefix("File:").substringBeforeLast('.').replace('_',' ') }, artist=attribution.ifBlank { "Wikimedia contributor" }.take(400), album="Commons recordings", durationMs=duration, streamUrl=url, source="COMMONS", sourceUrl=info.s("descriptionurl"), license=license, licenseUrl=value("LicenseUrl"), downloadUrl=url, downloadAllowed=true, inLibrary=false, albumId=name,cachePermission="ALLOWED",savePermission="ALLOWED",mimeType=mime,mediaVersion=info.s("sha1"),versionLabel="Contributor recording")
    }
    private suspend fun jamendo(query: String, kind: String, settings: UserSettings): SearchResults {
        require(settings.jamendoId.isNotBlank()) { "Add your free Jamendo client ID in Settings → Providers. Local playback and Commons need no key." }
        val path=when(kind) { "Artists"->"artists"; "Albums"->"albums"; "Playlists"->"playlists"; else->"tracks" }
        val params=mutableMapOf("client_id" to settings.jamendoId,"format" to "json","limit" to "30", "audioformat" to settings.quality)
        if(query.isNotBlank()) params[if(path=="tracks") "search" else "namesearch"]=query
        else if(path=="tracks") params["order"]="popularity_total"
        val data=api.request("https://api.jamendo.com/v3.0/$path/",params)
        checkJamendo(data)
        val list=data.getAsJsonArray("results")?.map { it.asJsonObject }.orEmpty()
        return if(path=="tracks") SearchResults(list.map(::jamendoTrack),note="Jamendo • independent artists. Downloads depend on each artist's permission.")
        else SearchResults(collections=list.map { CatalogCollection(it.s("id"),it.s("name"),it.s("artist_name"),kind,"JAMENDO",it.s("image"),it.s("shareurl")) })
    }
    private fun checkJamendo(json: JsonObject) {
        val h=json.getAsJsonObject("headers") ?: error("Invalid Jamendo response")
        require(h.s("status")=="success") { h.s("error_message").ifBlank { "Jamendo request failed" } }
    }
    private fun jamendoTrack(t: JsonObject): TrackEntity = TrackEntity(id="jamendo:${t.s("id")}", title=t.s("name"),artist=t.s("artist_name").ifBlank { "Independent artist" },album=t.s("album_name"),durationMs=t.n("duration")*1000,streamUrl=t.s("audio").secureUrl(),artwork=t.s("image").secureUrl(),source="JAMENDO",sourceUrl=t.s("shareurl").secureUrl(),license="Jamendo • ${t.s("license_ccurl").substringAfter("/licenses/").trim('/')}",licenseUrl=t.s("license_ccurl").secureUrl(),downloadUrl=t.s("audiodownload").secureUrl(),downloadAllowed=false,cachePermission="RESTRICTED",savePermission="RESTRICTED",mimeType="audio/mpeg",inLibrary=false,artistId=t.s("artist_id"),albumId=t.s("album_id"))
    suspend fun collection(c: CatalogCollection, settings: UserSettings): SearchResults = withContext(Dispatchers.IO) {
        require(!settings.offlineOnly) { "Offline-only mode is on" }
        if(c.source=="YOUTUBE") return@withContext catalogResult(publicCatalog.collection(c.url,c.type))
        if(c.source!="JAMENDO") return@withContext SearchResults(note="This is a metadata-only catalog entry. Open the source to explore its full discography.")
        val path=if(c.type=="Playlists") "playlists/tracks" else "tracks"
        val idKey=when(c.type) { "Artists"->"artist_id"; "Albums"->"album_id"; else->"id" }
        val data=api.request("https://api.jamendo.com/v3.0/$path/",mapOf("client_id" to settings.jamendoId,"format" to "json","limit" to "100",idKey to c.id,"audioformat" to settings.quality))
        checkJamendo(data)
        val list=data.getAsJsonArray("results") ?: return@withContext SearchResults()
        val tracks=if(c.type=="Playlists") list.firstOrNull()?.asJsonObject?.getAsJsonArray("tracks")?.map { jamendoTrack(it.asJsonObject) }.orEmpty() else list.map { jamendoTrack(it.asJsonObject) }
        SearchResults(tracks,note="${c.title} • Jamendo")
    }
    private suspend fun musicBrainz(query: String,kind: String, settings: UserSettings): SearchResults = mbMutex.withLock {
        require(settings.musicBrainzContact.contains('@') || settings.musicBrainzContact.startsWith("https://")) { "MusicBrainz asks for a maintainer email or contact URL. Set one in Providers to enable metadata search." }
        delay((1100-(System.currentTimeMillis()-lastMb)).coerceAtLeast(0))
        val entity=when(kind) { "Artists"->"artist"; "Albums"->"release-group"; else->"recording" }
        require(kind!="Playlists") { "MusicBrainz does not provide playlists here. Try Jamendo or your local playlists." }
        lastMb=System.currentTimeMillis()
        // A per-call client supplies a real, user-configured contact; no fake maintainer identity.
        val mbClient=client.newBuilder().addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent","AfterHours/0.1 (${settings.musicBrainzContact})").build()) }.build()
        val mbApi=Retrofit.Builder().baseUrl("https://musicbrainz.org/").client(mbClient).addConverterFactory(GsonConverterFactory.create()).build().create(CatalogApi::class.java)
        val data=mbApi.request("https://musicbrainz.org/ws/2/$entity/",mapOf("query" to query.take(200),"fmt" to "json","limit" to "25"))
        val list=data.getAsJsonArray(if(entity=="release-group") "release-groups" else "${entity}s")?.map { it.asJsonObject }.orEmpty()
        fun artist(t:JsonObject)=t.getAsJsonArray("artist-credit")?.joinToString("") { a-> val o=a.asJsonObject; o.s("name")+o.s("joinphrase") }.orEmpty()
        if(entity=="recording") SearchResults(list.map { TrackEntity(id="mb:${it.s("id")}",title=it.s("title"),artist=artist(it),album=it.getAsJsonArray("releases")?.firstOrNull()?.asJsonObject?.s("title").orEmpty(),durationMs=it.n("length"),source="MUSICBRAINZ",sourceUrl="https://musicbrainz.org/recording/${it.s("id")}",license="Metadata only • no audio provided",inLibrary=false) }, note="MusicBrainz metadata • these results do not contain playable audio.")
        else SearchResults(collections=list.map { CatalogCollection(it.s("id"),it.s(if(entity=="artist") "name" else "title"),artist(it),kind,"MUSICBRAINZ",url="https://musicbrainz.org/$entity/${it.s("id")}") },note="MusicBrainz metadata • no audio provided.")
    }
    /** Download authorization is refreshed immediately before each transfer. */
    suspend fun refreshDownload(track: TrackEntity,settings: UserSettings): TrackEntity = withContext(Dispatchers.IO) {
        when(track.source) {
            "COMMONS" -> {
                require(track.id.startsWith("commons:"))
                val json=api.request("https://commons.wikimedia.org/w/api.php",mapOf("action" to "query","format" to "json","pageids" to track.id.removePrefix("commons:"),"prop" to "imageinfo","iiprop" to "url|mime|extmetadata","iiextmetadatafilter" to "Artist|LicenseShortName|LicenseUrl|ObjectName"))
                json.getAsJsonObject("query")?.getAsJsonObject("pages")?.entrySet()?.firstOrNull()?.value?.asJsonObject?.let(::commonsTrack) ?: error("License or audio is no longer available for download")
            }
            "JAMENDO" -> error("Jamendo API rules restrict retained downloads.")
            else -> error("This source does not authorize downloads")
        }
    }
}
private fun String.secureUrl(): String = if(startsWith("http://")) replaceFirst("http://","https://") else takeIf { startsWith("https://") }.orEmpty()

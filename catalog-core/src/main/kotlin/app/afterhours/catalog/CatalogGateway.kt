package app.afterhours.catalog

import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import java.io.IOException
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Public unauthenticated adapter. No cookies, private keys, account or regional bypass. */
data class CatalogItem(val id:String,val title:String,val uploader:String,val durationSeconds:Long,
    val url:String,val artwork:String,val type:String="Songs",val uploaderVerified:Boolean=false,
    val version:String="Version unverified")
data class CatalogPage(val items:List<CatalogItem>,val nextToken:String="")
data class ResolvedAudio(val url:String,val mime:String,val extension:String,val rendition:String,
    val expiresAt:Long,val durationSeconds:Long,val license:String,val mediaVersion:String="")

class CatalogGateway(client:OkHttpClient) {
    private val extractorHttp=ExtractorHttp(client)
    private data class Cursor(val type:String,val url:String,val page:Page,val query:String="",val filter:String="")
    private val cursors=object:LinkedHashMap<String,Cursor>(16,.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,Cursor>?)=size>20
    }
    init {
        synchronized(lock) {
            NewPipe.init(extractorHttp,Localization("en","PH"),ContentCountry("PH"))
        }
    }
    fun cancelActiveRequest() = extractorHttp.cancelActive()
    fun search(query:String,kind:String="Songs",nextToken:String=""):CatalogPage = synchronized(lock) {
        if(nextToken.isNotEmpty()) return@synchronized more(nextToken)
        val filter=when(kind) { "Albums"->"music_albums"; "Playlists"->"music_playlists"; "Artists"->"channels"; "Videos"->"videos"; else->"music_songs" }
        val handler=ServiceList.YouTube.searchQHFactory.fromQuery(query.take(200),listOf(filter),"")
        val info=SearchInfo.getInfo(ServiceList.YouTube,handler)
        page(info.relatedItems,info.nextPage,"search",handler.url,query,filter)
    }
    fun collection(url:String,type:String,nextToken:String=""):CatalogPage = synchronized(lock) {
        requirePublicUrl(url)
        if(nextToken.isNotEmpty()) return@synchronized more(nextToken)
        if(type=="Artists") {
            val info=ChannelInfo.getInfo(ServiceList.YouTube,url)
            // Channel tabs are deliberately not fabricated as discographies.
            val tab=info.tabs.firstOrNull { it.contentFilters.contains("videos") } ?: info.tabs.firstOrNull()
                ?: return@synchronized CatalogPage(emptyList())
            val extractor=ServiceList.YouTube.getChannelTabExtractor(tab)
            extractor.fetchPage()
            val p=extractor.initialPage
            page(p.items,p.nextPage,"channel",tab.url)
        } else {
            val info=PlaylistInfo.getInfo(ServiceList.YouTube,url)
            page(info.relatedItems,info.nextPage,"playlist",url)
        }
    }
    /** Direct suggestions attached to this stream, not a generic keyword-search page. */
    fun related(url:String):CatalogPage = synchronized(lock) {
        requirePublicUrl(url)
        val info=StreamInfo.getInfo(ServiceList.YouTube,url)
        page(info.relatedItems, null,"related",url)
    }
    private fun more(token:String):CatalogPage {
        val c=cursors[token] ?: throw IOException("This result page expired. Search again.")
        val p=when(c.type) {
            "search"->ServiceList.YouTube.getSearchExtractor(c.query,listOf(c.filter),"").getPage(c.page)
            "channel"->ServiceList.YouTube.getChannelTabExtractor(ServiceList.YouTube.channelTabLHFactory.fromUrl(c.url)).getPage(c.page)
            else->PlaylistInfo.getMoreItems(ServiceList.YouTube,c.url,c.page)
        }
        return page(p.items,p.nextPage,c.type,c.url,c.query,c.filter)
    }
    private fun page(items:List<InfoItem>,next:Page?,type:String,url:String,query:String="",filter:String=""):CatalogPage {
        val token=if(Page.isValid(next)) UUID.randomUUID().toString().also { cursors[it]=Cursor(type,url,next!!,query,filter) } else ""
        return CatalogPage(items.mapNotNull(::item).distinctBy { it.id },token)
    }
    private fun item(item:InfoItem):CatalogItem? {
        // Keep the best real thumbnail available for the player. Coil requests decode
        // to the Compose target size for small rows, so this does not decode 1k art there.
        val thumbnails=item.thumbnails
        val suitable=thumbnails.filter { it.height in 1..1200 }
        val art=(suitable.maxByOrNull { it.height } ?: thumbnails.minByOrNull { it.height })?.url.orEmpty()
        return when(item) {
            is StreamInfoItem -> {
                if(item.streamType !in listOf(StreamType.VIDEO_STREAM,StreamType.AUDIO_STREAM) || item.duration<=0) return null
                CatalogItem("youtube:"+ServiceList.YouTube.streamLHFactory.getId(item.url),item.name,item.uploaderName,
                    item.duration,item.url,art,uploaderVerified=item.isUploaderVerified,version=version(item.name))
            }
            is PlaylistInfoItem -> CatalogItem(item.url,item.name,item.uploaderName,0,item.url,art,"Playlists",item.isUploaderVerified)
            is ChannelInfoItem -> CatalogItem(item.url,item.name,item.name,0,item.url,art,"Artists",item.isVerified)
            else -> null
        }
    }
    fun resolve(url:String,highQuality:Boolean=false):ResolvedAudio = synchronized(lock) {
        requirePublicUrl(url)
        val info=StreamInfo.getInfo(ServiceList.YouTube,url)
        require(info.streamType in listOf(StreamType.VIDEO_STREAM,StreamType.AUDIO_STREAM)) { "Live streams aren't supported as offline songs." }
        // Progressive audio only: no fake completeness checks for segmented media.
        val streams=info.audioStreams.filter { it.isUrl && it.content.startsWith("https://") && it.deliveryMethod==DeliveryMethod.PROGRESSIVE_HTTP }
        val preferred=streams.filter { it.format?.suffix=="m4a" }.ifEmpty { streams }
        val target=if(highQuality) 192 else 128
        val audio=preferred.filter { it.averageBitrate<=target }.maxByOrNull { it.averageBitrate }
            ?: preferred.minByOrNull { it.averageBitrate } ?: throw IOException("No public audio stream is available. Open the source or try again later.")
        val format=audio.format ?: throw IOException("Unsupported audio format")
        val expires=URI(audio.content).rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("expire=") }
            ?.substringAfter('=')?.toLongOrNull()?.times(1000) ?: (System.currentTimeMillis()+4*60_000)
        ResolvedAudio(audio.content,format.mimeType,format.suffix,"${audio.itag}-${audio.averageBitrate}-${format.suffix}",expires,info.duration,info.licence.orEmpty(),mediaVersion(audio.content))
    }
    private fun requirePublicUrl(url:String) {
        val u=URI(url);val host=u.host.orEmpty()
        require(u.scheme=="https" && (host=="youtube.com" || host.endsWith(".youtube.com") || host=="youtu.be")) { "Unsupported public source URL" }
    }
    companion object {
        private val lock=Any()
        /** Signed URL expiry is not a media version. Unknown revisions get isolated snapshots. */
        fun mediaVersion(url:String):String {
            val parsed=url.toHttpUrl()
            val modified=parsed.queryParameter("lmt")?.toLongOrNull()?.takeIf { it>0 }
            val length=parsed.queryParameter("clen")?.toLongOrNull()?.takeIf { it>0 }
            return if(modified!=null) "lmt:$modified:length:${length ?: "unknown"}" else "unverified:${UUID.randomUUID()}"
        }
        fun version(title:String):String {
            val t=title.lowercase()
            return when { Regex("\\b(remix|edit|slowed|sped up|nightcore)\\b").containsMatchIn(t)->"Remix / edit"; Regex("\\bcover\\b").containsMatchIn(t)->"Cover"; Regex("\\blive\\b").containsMatchIn(t)->"Live version"; else->"Version unverified" }
        }
    }
}

private class ExtractorHttp(client:OkHttpClient):Downloader() {
    private val client=client.newBuilder().connectTimeout(15,TimeUnit.SECONDS).readTimeout(25,TimeUnit.SECONDS).callTimeout(40,TimeUnit.SECONDS).build()
    @Volatile private var retryAfter=0L
    @Volatile private var activeCall:Call?=null
    fun cancelActive() { activeCall?.cancel() }
    override fun execute(request:Request):Response {
        if(System.currentTimeMillis()<retryAfter) throw IOException("Source is rate limited. Try again in ${(retryAfter-System.currentTimeMillis())/1000+1} seconds.")
        require(request.url().startsWith("https://")) { "Insecure provider request was rejected" }
        val builder=okhttp3.Request.Builder().url(request.url()).header("User-Agent","Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36")
        request.headers().forEach { (key,values)-> builder.removeHeader(key);values.forEach { builder.addHeader(key,it) } }
        val data=request.dataToSend()
        val body=if(data!=null) data.toRequestBody() else if(request.httpMethod() in listOf("POST","PUT","PATCH")) ByteArray(0).toRequestBody() else null
        builder.method(request.httpMethod(),body)
        val call=client.newCall(builder.build())
        activeCall=call
        try {
            call.execute().use { r ->
                if(r.code==429) { retryAfter=System.currentTimeMillis()+((r.header("Retry-After")?.toLongOrNull() ?: 30).coerceIn(1,300))*1000; throw IOException("Source is rate limited. Please wait and retry.") }
                if(r.code==403 || r.code==451) throw IOException("Source access blocked (${r.code}). No account or regional bypass is attempted.")
                if(r.code>=500) throw IOException("Source is temporarily unavailable (${r.code}). Try again later.")
                val text=r.body?.string().orEmpty()
                if(text.contains("/sorry/index") || r.request.url.encodedPath.startsWith("/sorry")) throw ReCaptchaException("Source requires a browser verification. Open the source page.",request.url())
                return Response(r.code,r.message,r.headers.toMultimap(),text,r.request.url.toString())
            }
        } finally {
            if(activeCall===call) activeCall=null
        }
    }
}

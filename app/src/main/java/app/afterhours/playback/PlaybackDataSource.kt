package app.afterhours.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import app.afterhours.AppGraph
import app.afterhours.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.net.InetAddress

/** The production path. Local availability is decided before resolving any remote URL. */
@UnstableApi
class PlaybackDataSource(private val graph:AppGraph):DataSource {
    private var delegate:DataSource?=null
    private var retainedKey:String?=null
    private val listeners=mutableListOf<TransferListener>()
    private fun httpFactory(youtube:Boolean=false)=OkHttpDataSource.Factory(if(youtube) graph.youtubeMediaHttp else graph.http).setContentTypePredicate { type ->
        val mime=type?.lowercase().orEmpty()
        !mime.contains("text/") && !mime.contains("html") && !mime.contains("json") && !mime.contains("xml")
    }
    override fun addTransferListener(listener:TransferListener) { listeners.add(listener);delegate?.addTransferListener(listener) }
    override fun open(spec:DataSpec):Long {
        if(spec.uri.scheme!="afterhours") return use(DefaultDataSource.Factory(graph.app,httpFactory()).createDataSource(),spec)
        val id=spec.uri.lastPathSegment ?: throw IOException("Unknown song")
        return runBlocking(Dispatchers.IO) {
            val track=graph.dao.track(id) ?: throw IOException("Song is no longer in the library")
            val local=track.localUri.takeIf { it.isNotBlank() && (Uri.parse(it).scheme!="file" || Uri.parse(it).path?.let { p->File(p).isFile }==true) }
            if(local!=null) return@runBlocking use(DefaultDataSource.Factory(graph.app).createDataSource(),spec.buildUpon().setUri(local).build())
            if(track.source=="PARTY") {
                val remote=Uri.parse(track.streamUrl)
                val host=remote.host
                val local=host?.let { name -> runCatching { InetAddress.getAllByName(name).any { it.isSiteLocalAddress || it.isLinkLocalAddress } }.getOrDefault(false) }==true
                if(remote.scheme!="http" || !local || remote.port !in 1024..65535 || !remote.path.orEmpty().matches(Regex("/audio/[A-Fa-f0-9]{48}"))) throw IOException("Invalid room audio address")
                val source=OkHttpDataSource.Factory(graph.partyHttp).setContentTypePredicate { type -> type?.startsWith("audio/")==true || type=="application/octet-stream" }.createDataSource()
                return@runBlocking use(source,spec.buildUpon().setUri(track.streamUrl).setKey(id).build())
            }
            val cached=graph.audioCache.completeAsset(id)
            if(cached!=null) return@runBlocking openCache(cached,spec,false)
            val settings=graph.settings.flow.first()
            if(settings.offlineOnly || !graph.network.online()) throw IOException("This song isn't fully cached. Connect to finish listening, or choose a fully cached / saved song.")
            val old=graph.dao.assets(id).firstOrNull { it.expiresAt>System.currentTimeMillis()+45_000 }
            var asset=old ?: graph.discovery.resolve(track,settings).also { graph.dao.putAsset(it) }
            try { openRemote(track,asset,spec,settings.personalYoutubeCache) }
            catch(e:IOException) {
                val stale=e is HttpDataSource.InvalidContentTypeException || e is HttpDataSource.InvalidResponseCodeException && e.responseCode in listOf(403,410)
                if(!stale || track.source!="YOUTUBE") throw e
                close()
                // One fresh resolution for expired public URLs; no account or access bypass.
                asset=graph.discovery.resolve(track,settings).also { graph.dao.putAsset(it) }
                openRemote(track,asset,spec,settings.personalYoutubeCache)
            }
        }
    }
    private fun openRemote(track:TrackEntity,asset:AudioAssetEntity,spec:DataSpec,personalYoutubeCache:Boolean):Long {
        if(SourcePolicy.canWriteReplay(track,personalYoutubeCache) && SourcePolicy.canReadReplay(track,asset)) return openCache(asset,spec,true,track.source=="YOUTUBE")
        return use(httpFactory(track.source=="YOUTUBE").createDataSource(),spec.buildUpon().setUri(asset.streamUrl).setKey(asset.cacheKey).build())
    }
    private fun openCache(asset:AudioAssetEntity,spec:DataSpec,online:Boolean,youtube:Boolean=false):Long {
        graph.audioCache.retain(asset.cacheKey);retainedKey=asset.cacheKey
        val reader=graph.audioCache.reader(if(online) httpFactory(youtube) else null)
        val resolved=spec.buildUpon().setUri(if(online) asset.streamUrl else "https://cached.afterhours.invalid/audio").setKey(asset.cacheKey).build()
        return try { use(reader,resolved) } catch(e:Exception) { close();throw e }
    }
    private fun use(source:DataSource,spec:DataSpec):Long { delegate=source;listeners.forEach(source::addTransferListener);return source.open(spec) }
    override fun read(buffer:ByteArray,offset:Int,length:Int)=delegate?.read(buffer,offset,length) ?: throw IOException("Audio source is not open")
    override fun getUri():Uri?=delegate?.uri
    override fun getResponseHeaders():Map<String,List<String>> = delegate?.responseHeaders ?: emptyMap()
    override fun close() { try { delegate?.close() } finally { delegate=null;retainedKey?.let { graph.audioCache.release(it) };retainedKey=null;graph.audioCache.changed() } }
}

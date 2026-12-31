package app.afterhours.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.*
import app.afterhours.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.TreeSet

data class CachedAudio(val asset:AudioAssetEntity,val track:TrackEntity?,val bytes:Long,val total:Long,val complete:Boolean)
data class CacheSnapshot(val bytes:Long=0,val limitBytes:Long=512L*1024*1024,val entries:List<CachedAudio> = emptyList())

/** One owner per directory. Uses Media3 span APIs; never renames/copies internal cache files. */
@UnstableApi
@OptIn(FlowPreview::class)
class AudioCache(context:Context,private val dao:MusicDao,private val scope:CoroutineScope,directoryName:String="replay-cache") {
    private val directory=File(context.filesDir,directoryName)
    private val requests=Channel<Unit>(Channel.CONFLATED)
    private val evictor=AdjustableLruEvictor(512L*1024*1024) { requests.trySend(Unit) }
    val cache:SimpleCache by lazy { SimpleCache(directory,evictor,StandaloneDatabaseProvider(context)) }
    val state=MutableStateFlow(CacheSnapshot())
    private val pendingRemoval=mutableSetOf<String>()
    init {
        scope.launch { requests.receiveAsFlow().debounce(180).collect { refresh() } }
        requests.trySend(Unit)
    }
    fun changed() { requests.trySend(Unit) }
    suspend fun setLimit(mb:Long) = withContext(Dispatchers.IO) {
        val requested=mb.coerceIn(128,2048)*1024*1024
        setQuotaBytes(requested)
        changed()
    }
    internal fun setQuotaBytes(bytes:Long) { synchronized(cache) { evictor.setLimit(cache,bytes.coerceAtLeast(1)) };changed() }
    fun complete(asset:AudioAssetEntity,track:TrackEntity?):Boolean = synchronized(cache) {
        if(!SourcePolicy.canReadReplay(track,asset) || asset.cacheKey in pendingRemoval) return@synchronized false
        val length=ContentMetadata.getContentLength(cache.getContentMetadata(asset.cacheKey))
        length>0 && cache.isCached(asset.cacheKey,0,length)
    }
    suspend fun completeAsset(trackId:String):AudioAssetEntity? = withContext(Dispatchers.IO) {
        val track=dao.track(trackId)
        dao.assets(trackId).firstOrNull { complete(it,track) }
    }
    fun reader(upstream:DataSource.Factory?=null):DataSource = CacheDataSource.Factory().setCache(cache)
        .setUpstreamDataSourceFactory(upstream)
        .also { if(upstream==null) it.setCacheWriteDataSinkFactory(null) }
        .setFlags(CacheDataSource.FLAG_BLOCK_ON_CACHE).createDataSource()

    fun cachedSpec(asset:AudioAssetEntity,position:Long=0):DataSpec = DataSpec.Builder()
        .setUri("https://cached.afterhours.invalid/audio") // Never opened by the cache-only reader.
        .setKey(asset.cacheKey).setPosition(position).build()

    fun retain(key:String) { synchronized(cache) { evictor.retain(key) } }
    fun release(key:String) { synchronized(cache) {
        evictor.release(cache,key)
        if(key in pendingRemoval && !evictor.isRetained(key)) { cache.removeResource(key);pendingRemoval.remove(key) }
    }; changed() }
    suspend fun remove(key:String)=withContext(Dispatchers.IO) {
        synchronized(cache) {
            if(evictor.isRetained(key)) pendingRemoval.add(key)
            cache.removeResource(key)
        };changed()
    }
    suspend fun clear()=withContext(Dispatchers.IO) { cache.keys.toList().forEach { remove(it) }; refresh() }
    suspend fun invalidate(trackId:String) { dao.assets(trackId).forEach { remove(it.cacheKey) } }
    suspend fun refresh()=withContext(Dispatchers.IO) {
        val rows=dao.allAssets().mapNotNull { a ->
            val count=cache.getCachedBytes(a.cacheKey,0,C.LENGTH_UNSET.toLong())
            val track=dao.track(a.trackId)
            if(count<=0) null else CachedAudio(a,track,count,ContentMetadata.getContentLength(cache.getContentMetadata(a.cacheKey)),complete(a,track))
        }
        state.value=CacheSnapshot(cache.cacheSpace,evictor.limit,rows.sortedByDescending { it.asset.createdAt })
    }
}

/** Mutable quota, LRU eviction and active-reader protection; all calls under the Cache monitor. */
@UnstableApi
private class AdjustableLruEvictor(@Volatile var limit:Long,private val changed:()->Unit):CacheEvictor {
    private val spans=TreeSet<CacheSpan>(compareBy<CacheSpan> { it.lastTouchTimestamp }.thenBy { it.key }.thenBy { it.position })
    private val retained=mutableMapOf<String,Int>()
    private var size=0L
    override fun requiresCacheSpanTouches()=true
    override fun onCacheInitialized() { changed() }
    override fun onStartFile(cache:Cache,key:String,position:Long,length:Long) { trim(cache,if(length==C.LENGTH_UNSET.toLong()) 0 else length) }
    override fun onSpanAdded(cache:Cache,span:CacheSpan) { spans.add(span);size+=span.length;trim(cache,0);changed() }
    override fun onSpanRemoved(cache:Cache,span:CacheSpan) { if(spans.remove(span)) size-=span.length;changed() }
    override fun onSpanTouched(cache:Cache,oldSpan:CacheSpan,newSpan:CacheSpan) { spans.remove(oldSpan);spans.add(newSpan) }
    fun retain(key:String) { retained[key]=(retained[key] ?: 0)+1 }
    fun isRetained(key:String)=(retained[key] ?: 0)>0
    fun release(cache:Cache,key:String) { val n=(retained[key] ?: 1)-1;if(n<=0) retained.remove(key) else retained[key]=n;trim(cache,0) }
    fun setLimit(cache:Cache,bytes:Long) { limit=bytes;trim(cache,0);changed() }
    private fun trim(cache:Cache,additional:Long) {
        while(size+additional>limit) {
            val victim=spans.firstOrNull { !isRetained(it.key) } ?: break
            cache.removeSpan(victim)
        }
    }
}

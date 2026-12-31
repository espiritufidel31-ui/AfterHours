package app.afterhours.ui

import android.app.Application
import android.content.ComponentName
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.*
import androidx.media3.session.*
import app.afterhours.*
import app.afterhours.achievements.Achievement
import app.afterhours.data.*
import app.afterhours.downloads.AudioDownloadWorker
import app.afterhours.playback.*
import app.afterhours.lyrics.LyricsDocument
import app.afterhours.lyrics.LrcParser
import coil.Coil
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.time.LocalDate

data class QueueItem(val id:String,val title:String,val artist:String,val smartReason:String="")
data class PlaybackUi(val id:String="",val title:String="",val artist:String="",val artwork:String="",val duration:Long=0,val position:Long=0,val playing:Boolean=false,val buffering:Boolean=false,val shuffle:Boolean=false,val repeat:Int=0,val queue:List<QueueItem> = emptyList(),val index:Int=0,val error:String?=null)
data class SearchUi(val loading:Boolean=false,val results:SearchResults=SearchResults(),val error:String?=null)

@OptIn(kotlinx.coroutines.FlowPreview::class,coil.annotation.ExperimentalCoilApi::class)
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
class AppViewModel @JvmOverloads constructor(application:Application,graphOverride:AppGraph?=null): AndroidViewModel(application) {
    val graph=graphOverride ?: (application as AfterHoursApp).graph
    private val started=SharingStarted.WhileSubscribed(5000)
    val settings=graph.settings.flow.stateIn(viewModelScope,SharingStarted.Eagerly,UserSettings())
    val party=graph.party.state
    val cache=graph.audioCache.state
    val library=graph.dao.library().stateIn(viewModelScope,started,emptyList())
    val playlists=graph.dao.playlists().stateIn(viewModelScope,started,emptyList())
    val recent=graph.dao.recent().stateIn(viewModelScope,started,emptyList())
    val unlocks=graph.dao.unlocks().stateIn(viewModelScope,started,emptyList())
    val downloads=graph.dao.downloads().stateIn(viewModelScope,started,emptyList())
    val online=graph.network.flow.stateIn(viewModelScope,SharingStarted.Eagerly,graph.network.online())
    val totals=graph.dao.totals().stateIn(viewModelScope,started,Totals(0,0,0,0))
    val time=graph.dao.time().stateIn(viewModelScope,started,0L)
    val topSongs=graph.dao.topSongs().stateIn(viewModelScope,started,emptyList())
    val topArtists=graph.dao.topArtists().stateIn(viewModelScope,started,emptyList())
    val daily=graph.dao.daily().stateIn(viewModelScope,started,emptyList())
    val hours=graph.dao.hours().stateIn(viewModelScope,started,emptyList())
    val longestSession=graph.dao.longestSession().stateIn(viewModelScope,started,0L)
    val messages=MutableSharedFlow<String>(extraBufferCapacity=10)
    val achievementEvent=MutableStateFlow<Achievement?>(null)
    val counters=MutableStateFlow(Counters(0,0,0,0,0,0,0,0,0,0))
    val playback=MutableStateFlow(PlaybackUi())
    val partyCurrentTrack=combine(party,playback) { room,player ->
        val shared=room.queue.getOrNull(room.currentIndex)
        if(room.roomId.isBlank() || shared==null || shared.ownerId==room.selfId || !player.id.startsWith("party:")) null
        else TrackEntity(
            id="party:${room.roomId}:${shared.ownerId}:${shared.id}",title=shared.title,artist=shared.artist,
            album=shared.album,durationMs=shared.durationMs,streamUrl=shared.streamUrl,artwork=shared.artwork,
            source="PARTY",license="Temporary local room stream",inLibrary=false,mimeType=shared.mimeType,
            cachePermission="RESTRICTED",savePermission="RESTRICTED"
        ).takeIf { it.id==player.id }
    }.stateIn(viewModelScope,started,null)
    val lyrics=MutableStateFlow<LyricsDocument?>(null)
    val lyricsLoading=MutableStateFlow(false)
    val activeLyricIndex=combine(lyrics,playback,settings) { doc,player,prefs ->
        if(doc==null || doc.trackId!=player.id || !doc.synchronized) -1
        else LrcParser.activeIndex(doc.lines,player.position,prefs.lyricsOffsetMs)
    }.distinctUntilChanged().stateIn(viewModelScope,started,-1)
    val search=MutableStateFlow(SearchUi())
    val loading=MutableStateFlow(true)
    val uiActive=MutableStateFlow(true)
    val storage=MutableStateFlow(0L)
    val output=MutableStateFlow("Device audio")
    val visualizerAudioSession=MutableStateFlow(0)
    val selectedPlaylist=MutableStateFlow<String?>(null)
    @OptIn(ExperimentalCoroutinesApi::class)
    val playlistTracks=selectedPlaylist.flatMapLatest { id->if(id==null) flowOf(emptyList()) else graph.dao.playlistTracks(id) }.stateIn(viewModelScope,started,emptyList())
    private var controller:MediaController?=null
    private var queueSnapshot:List<QueueItem> = emptyList()
    private var searchJob:Job?=null
    private var lyricsJob:Job?=null
    private var lyricsRequestId:String?=null
    private var lastSearch=Triple("","YouTube (unofficial)","Songs")
    @androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
    private val controllerFuture=MediaController.Builder(application,SessionToken(application,ComponentName(application,PlaybackService::class.java))).buildAsync()
    private val playerListener=object:Player.Listener {
        override fun onEvents(player:Player,events:Player.Events) {
            if(events.contains(Player.EVENT_TIMELINE_CHANGED)) queueSnapshot=readQueue(player)
            if(events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) refreshVisualizerSession()
            updatePlayer()
        }
        override fun onPlayerError(error:PlaybackException) { viewModelScope.launch {
            messages.emit(playbackMessage(error))
        } }
    }
    init {
        controllerFuture.addListener({
            runCatching { controller=controllerFuture.get(); controller?.addListener(playerListener); updatePlayer(); refreshVisualizerSession() }
                .onFailure { messages.tryEmit("Could not connect to the playback service: ${it.message}") }
        },ContextCompat.getMainExecutor(application))
        action { graph.ready.await(); loading.value=false; refreshStorage(); refreshCounters() }
        viewModelScope.launch { graph.dao.downloads().collect { refreshStorage() } }
        viewModelScope.launch { graph.achievements.events.collect { a ->
            achievementEvent.value=a; delay(3600); achievementEvent.value=null; refreshCounters()
        } }
        viewModelScope.launch { uiActive.collectLatest { active -> if(active) {
            while(isActive) { updatePlayer(); if(controller?.isPlaying==true) { refreshOutput(); if(visualizerAudioSession.value<=0) refreshVisualizerSession() }; delay(500) }
        } } }
        viewModelScope.launch { uiActive.collectLatest { active -> if(active) {
            combine(totals,time,unlocks,library,playlists) { _,_,_,_,_->Unit }.sample(5000).collect { refreshCounters() }
        } } }
    }
    private fun action(block:suspend ()->Unit) { viewModelScope.launch { try { block() } catch(e:CancellationException) { throw e } catch(e:Exception) { loading.value=false; messages.emit(e.message ?: "Something went wrong") } } }
    private fun playbackMessage(error:PlaybackException):String {
        val response=generateSequence<Throwable>(error) { it.cause }.filterIsInstance<androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        return when {
            response!=null -> "The music source refused audio (HTTP ${response.responseCode}). Retry later or open the source page."
            error.errorCode==PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE -> "The music source returned a web page instead of audio. Retry later or open the source page."
            else -> "Playback stopped. Check the connection or audio file, then retry."
        }
    }
    private fun updatePlayer() {
        val c=controller ?: return
        val metadata=c.currentMediaItem?.mediaMetadata
        if(queueSnapshot.size!=c.mediaItemCount) queueSnapshot=readQueue(c)
        playback.value=PlaybackUi(c.currentMediaItem?.mediaId.orEmpty(),metadata?.title?.toString().orEmpty(),metadata?.artist?.toString().orEmpty(),metadata?.artworkUri?.toString().orEmpty(),c.duration.coerceAtLeast(0),c.currentPosition.coerceAtLeast(0),c.isPlaying,c.playbackState==Player.STATE_BUFFERING,c.shuffleModeEnabled,c.repeatMode,queueSnapshot,c.currentMediaItemIndex.coerceAtLeast(0),c.playerError?.let(::playbackMessage))
    }
    private fun refreshVisualizerSession() {
        val c=controller ?: return
        val future=c.sendCustomCommand(SessionCommand("visualizerSession",Bundle.EMPTY),Bundle.EMPTY)
        future.addListener({
            runCatching { future.get() }.getOrNull()?.let { result ->
                if(result.resultCode==SessionResult.RESULT_SUCCESS)
                    visualizerAudioSession.value=result.extras.getInt("audioSessionId",0)
            }
        },ContextCompat.getMainExecutor(getApplication()))
    }
    private fun readQueue(player:Player)=(0 until player.mediaItemCount).map { i->val m=player.getMediaItemAt(i); QueueItem(m.mediaId,m.mediaMetadata.title?.toString().orEmpty(),m.mediaMetadata.artist?.toString().orEmpty(),m.mediaMetadata.extras?.getString("afterhours.smartReason").orEmpty()) }
    fun play(track:TrackEntity,list:List<TrackEntity> = listOf(track)) = action {
        require(track.playable) { "This entry contains metadata only. Open it in its source app or match it with an authorized recording." }
        val needsLocal=settings.value.offlineOnly || !online.value
        val available=withContext(Dispatchers.IO) { track.offline || graph.audioCache.completeAsset(track.id)!=null }
        require(!needsLocal || available) { "This song isn't fully cached. Choose a fully cached or saved song." }
        val c=controller ?: error("Player is connecting. Try again in a moment.")
        // Search result order is not a queue. Preserve deliberate library/playlist selections;
        // online discovery starts with the chosen song and lets Smart Autoplay rank the next one.
        val requestedQueue=if(list.size>1 && list.all { it.inLibrary }) list else listOf(track)
        val queue=withContext(Dispatchers.IO) { requestedQueue.filter { it.playable && (!needsLocal || it.offline || graph.audioCache.completeAsset(it.id)!=null) }.distinctBy { it.id }.ifEmpty { listOf(track) } }
        withContext(Dispatchers.IO) { queue.forEach { graph.repository.save(it) } }
        c.setMediaItems(queue.map { it.mediaItem() },queue.indexOfFirst { it.id==track.id }.coerceAtLeast(0),0)
        c.prepare(); c.play()
    }
    fun toggle() { controller?.let { if(it.isPlaying) it.pause() else { if(it.playerError!=null || it.playbackState==Player.STATE_IDLE) it.prepare(); it.play() } } }
    fun previous() { controller?.seekToPreviousMediaItem() }
    fun next() { controller?.seekToNextMediaItem() }
    fun seek(position:Long) { controller?.seekTo(position.coerceAtLeast(0)) }
    fun partyDiscover() { graph.party.startDiscovery() }
    fun partyStopDiscovery() { graph.party.stopDiscovery() }
    fun partyCreate(name:String="AfterHours room") = action { graph.party.createRoom(name);messages.emit("Room created. Join from another phone on this Wi-Fi or hotspot.") }
    fun partyJoin(host:String,port:Int,token:String,roomId:String) = action { graph.party.joinRoom(host,port,token,roomId);messages.emit("Joining the AfterHours room") }
    fun partyJoin(link:String) = action { graph.party.joinRoom(link);messages.emit("Joining the AfterHours room") }
    fun partyAdd(track:TrackEntity) { graph.party.addTrack(track) }
    fun partyPlay() { graph.party.play() }
    fun partyPause() { graph.party.pause(playback.value.position) }
    fun partyNext() { graph.party.next() }
    fun partyPrevious() { graph.party.previous() }
    fun partySeek(positionMs:Long) { graph.party.seek(positionMs) }
    fun partyRemove(index:Int) { graph.party.remove(index) }
    fun partyMove(from:Int,to:Int) { graph.party.move(from,to) }
    fun partyLeave() { graph.party.leaveRoom();messages.tryEmit("Left the Party Mode room") }
    fun loadLyrics(track:TrackEntity) {
        if(lyrics.value?.trackId==track.id || lyricsRequestId==track.id && lyricsJob?.isActive==true) return
        lyricsJob?.cancel()
        lyricsRequestId=track.id;lyricsLoading.value=true
        lyricsJob=viewModelScope.launch {
            try {
                val loaded=withContext(Dispatchers.IO) { graph.lyrics.load(track) }
                if(lyricsRequestId==track.id && playback.value.id==track.id) lyrics.value=loaded?.copy(trackId=track.id)
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { if(lyricsRequestId==track.id) messages.emit(e.message ?: "Could not load lyrics") }
            finally { if(lyricsRequestId==track.id) lyricsLoading.value=false }
        }
    }
    fun retryLyrics(track:TrackEntity) = action {
        withContext(Dispatchers.IO) { graph.lyrics.invalidateAutomatic(track) }
        lyrics.value=null
        lyricsRequestId=""
        loadLyrics(track)
    }
    fun importLyrics(track:TrackEntity,uri:Uri) = action {
        lyricsJob?.cancel();lyricsRequestId=track.id;lyricsLoading.value=true
        try {
            withContext(Dispatchers.IO) { graph.lyrics.importUserLyrics(track,uri) }
            lyrics.value=withContext(Dispatchers.IO) { graph.lyrics.load(track)?.copy(trackId=track.id) }
        } finally { lyricsLoading.value=false }
        messages.emit("Lyrics imported for ${track.title}")
    }
    fun shuffle() { controller?.let { it.shuffleModeEnabled=!it.shuffleModeEnabled } }
    fun repeat() { controller?.let { it.repeatMode=when(it.repeatMode) { Player.REPEAT_MODE_OFF->Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL->Player.REPEAT_MODE_ONE; else->Player.REPEAT_MODE_OFF } } }
    fun queueJump(index:Int) { controller?.let { it.seekToDefaultPosition(index); it.play() } }
    fun queueRemove(index:Int) { controller?.removeMediaItem(index) }
    fun queueMove(from:Int,to:Int) { controller?.moveMediaItem(from,to) }
    fun enqueue(track:TrackEntity) = action {
        graph.repository.save(track)
        controller?.let { c ->
            // User requests always play before the generated radio tail.
            val start=(c.currentMediaItemIndex+1).coerceAtLeast(0)
            val smartIndex=(start until c.mediaItemCount).firstOrNull { i ->
                c.getMediaItemAt(i).mediaMetadata.extras?.containsKey("afterhours.smartReason")==true
            }
            c.addMediaItem(smartIndex ?: c.mediaItemCount,track.mediaItem())
        }
        messages.emit("Added ahead of SmartPlay")
    }
    fun sleep(minutes:Int) { controller?.sendCustomCommand(SessionCommand("sleep",Bundle.EMPTY),Bundle().apply { putInt("minutes",minutes) }); messages.tryEmit(if(minutes==0) "Sleep timer cancelled" else "Music will pause in $minutes minutes") }
    fun like(track:TrackEntity) = action { withContext(Dispatchers.IO) { graph.repository.save(track); graph.dao.like(track.id) } }
    fun likeCurrent() = action { val t=withContext(Dispatchers.IO) { graph.dao.track(playback.value.id) }; if(t!=null) like(t) }
    fun save(track:TrackEntity) = action { withContext(Dispatchers.IO) { graph.repository.save(track); graph.achievements.evaluate() }; messages.emit("Saved to your library") }
    fun import(uris:List<Uri>) = action {
        loading.value=true
        val count=graph.repository.importAudio(uris)
        loading.value=false; refreshStorage(); refreshCounters(); messages.emit("Imported $count song${if(count==1) "" else "s"}. Your originals stay untouched.")
    }
    fun newPlaylist(name:String) = action { require(name.isNotBlank()); withContext(Dispatchers.IO) { graph.dao.putPlaylist(PlaylistEntity(name=name.trim().take(80))); graph.achievements.evaluate() }; refreshCounters() }
    fun renamePlaylist(id:String,name:String) = action { require(name.isNotBlank()); withContext(Dispatchers.IO) { graph.dao.renamePlaylist(id,name.trim().take(80)) } }
    fun deletePlaylist(id:String) = action { withContext(Dispatchers.IO) { graph.dao.deletePlaylist(id) }; selectedPlaylist.value=null }
    fun addToPlaylist(track:TrackEntity,id:String) = action { withContext(Dispatchers.IO) { graph.repository.addToPlaylist(track,id) }; messages.emit("Added to playlist") }
    fun removeFromPlaylist(track:TrackEntity,id:String) = action { withContext(Dispatchers.IO) { graph.dao.removeEntry(id,track.id) } }
    fun editMetadata(track:TrackEntity,title:String,artist:String,album:String) = action { require(title.isNotBlank()); withContext(Dispatchers.IO) { graph.dao.putTrack(track.copy(title=title.trim().take(300),artist=artist.trim().ifBlank { "Unknown artist" }.take(300),album=album.trim().take(300))) }; messages.emit("Library metadata updated") }
    fun download(track:TrackEntity) = action {
        require(SourcePolicy.canSave(track) && track.source=="COMMONS") { SourcePolicy.capability(track).note }
        val fromCache=graph.audioCache.completeAsset(track.id)!=null
        require(!settings.value.offlineOnly || fromCache) { "This song isn't fully cached yet. Connect before saving it." }
        withContext(Dispatchers.IO) { graph.repository.save(track); graph.dao.putDownload(DownloadEntity(track.id,if(fromCache) "Queued from replay cache" else if(settings.value.wifiOnly) "Queued • unmetered network" else "Queued")) }
        AudioDownloadWorker.enqueue(getApplication(),track.id,settings.value.wifiOnly,fromCache)
        messages.emit(if(fromCache) "Keeping the cached audio. No new transfer needed." else "Download queued")
    }
    fun cancelDownload(id:String) = action { AudioDownloadWorker.cancel(getApplication(),id); withContext(Dispatchers.IO) { graph.dao.putDownload((graph.dao.download(id) ?: DownloadEntity(id)).copy(status="Cancelled")) } }
    fun retryDownload(id:String) = action { val t=withContext(Dispatchers.IO) { graph.dao.track(id) } ?: return@action; download(t) }
    fun removeOffline(track:TrackEntity) = action { if(playback.value.id==track.id) controller?.let { it.pause(); if(it.mediaItemCount>0) it.removeMediaItem(it.currentMediaItemIndex) }; graph.repository.removeOfflineCopy(track); refreshStorage() }
    fun search(query:String,source:String,kind:String) {
        lastSearch=Triple(query,source,kind)
        graph.discovery.cancelActiveSearch()
        searchJob?.cancel(); searchJob=viewModelScope.launch {
            search.value=SearchUi(loading=true)
            try {
                require(online.value) { "You're offline. Search your saved library instead." }
                val result=graph.discovery.search(query.trim().take(200),source,kind,settings.value)
                search.value=SearchUi(results=result)
            } catch(e:CancellationException) { throw e } catch(e:Exception) { search.value=SearchUi(error=e.message ?: "Search is unavailable. Please try again.") }
        }
    }
    fun loadMore() {
        val before=search.value.results
        if(before.nextToken.isBlank() || search.value.loading) return
        graph.discovery.cancelActiveSearch()
        searchJob?.cancel();searchJob=viewModelScope.launch {
            search.value=SearchUi(loading=true,results=before)
            try {
                val (q,s,k)=lastSearch
                val next=graph.discovery.search(q,s,k,settings.value,before.nextToken)
                search.value=SearchUi(results=next.copy(tracks=(before.tracks+next.tracks).distinctBy { it.id },collections=(before.collections+next.collections).distinctBy { it.id }))
            } catch(e:CancellationException) { throw e } catch(e:Exception) { search.value=SearchUi(results=before,error=e.message) }
        }
    }
    fun openCollection(collection:CatalogCollection) {
        graph.discovery.cancelActiveSearch()
        searchJob?.cancel(); searchJob=viewModelScope.launch { search.value=SearchUi(loading=true)
            try { search.value=SearchUi(results=graph.discovery.collection(collection,settings.value)) }
            catch(e:CancellationException) { throw e } catch(e:Exception) { search.value=SearchUi(error=e.message) }
        }
    }
    fun set(key:String,value:Boolean) = action {
        graph.settings.set(key,value)
        if(key=="offlineOnly" && value) {
            androidx.work.WorkManager.getInstance(getApplication()).cancelAllWorkByTag("audio-download")
            withContext(Dispatchers.IO) {
                downloads.value.filter { it.status.startsWith("Queued") || it.status in listOf("Downloading","Checking permission","Waiting to retry") }.forEach {
                    graph.dao.putDownload(it.copy(status="Cancelled",error="Offline-only mode enabled; Retry after turning it off"))
                }
            }
        }
    }
    fun set(key:String,value:String) = action { graph.settings.set(key,value) }
    fun set(key:String,value:Float) = action { graph.settings.set(key,value) }
    fun set(key:String,value:Long) = action { graph.settings.set(key,value) }
    fun export(uri:Uri) = action { controller?.pause(); graph.repository.exportBackup(uri); messages.emit("Backup exported: library metadata, playlists, statistics, achievements. Audio files are separate.") }
    fun restore(uri:Uri) = action {
        val c=controller ?: error("The player is still connecting. Try again shortly.")
        val future=c.sendCustomCommand(SessionCommand("restore",Bundle.EMPTY),Bundle.EMPTY)
        val result=suspendCancellableCoroutine<SessionResult> { continuation ->
            future.addListener({ try { if(continuation.isActive) continuation.resume(future.get()) } catch(e:Exception) { if(continuation.isActive) continuation.resumeWithException(e) } },ContextCompat.getMainExecutor(getApplication()))
        }
        require(result.resultCode==SessionResult.RESULT_SUCCESS) { "Playback could not be paused for restore" }
        graph.repository.restoreBackup(uri); refreshCounters(); messages.emit("Backup restored. Reimport any audio files from your previous device.")
    }
    fun clearCache() = action { withContext(Dispatchers.IO) { Coil.imageLoader(getApplication()).diskCache?.clear(); Coil.imageLoader(getApplication()).memoryCache?.clear() }; messages.emit("Cached artwork cleared. Your music is safe.") }
    fun clearReplayCache()=action { controller?.pause();controller?.stop();graph.audioCache.clear();messages.emit("Replay cache cleared. Permanent saves, playlists, and achievements remain.") }
    fun removeCached(key:String)=action {
        val entry=cache.value.entries.firstOrNull { it.asset.cacheKey==key }
        if(entry?.asset?.trackId==playback.value.id) { controller?.pause();controller?.stop() }
        graph.audioCache.remove(key);messages.emit("Removed from replay cache")
    }
    fun exportAudio(track:TrackEntity,uri:Uri)=action { graph.repository.exportAudio(track,uri);messages.emit("Audio file saved with its original format") }
    private suspend fun refreshStorage() { storage.value=withContext(Dispatchers.IO) { graph.repository.storageBytes() } }
    suspend fun refreshCounters() { counters.value=withContext(Dispatchers.IO) { graph.achievements.counters() } }
    fun currentTrack(): TrackEntity? = library.value.firstOrNull { it.id==playback.value.id }
    fun refreshOutput() {
        val audio=getApplication<Application>().getSystemService(AudioManager::class.java)
        val devices=audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val types=mutableListOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_BLUETOOTH_SCO,AudioDeviceInfo.TYPE_WIRED_HEADPHONES,AudioDeviceInfo.TYPE_WIRED_HEADSET,AudioDeviceInfo.TYPE_USB_HEADSET)
        if(Build.VERSION.SDK_INT>=31) types+=AudioDeviceInfo.TYPE_BLE_HEADSET
        val preferred=devices.firstOrNull { it.type in types }
        output.value=preferred?.productName?.toString() ?: "Device audio • system routing"
    }
    override fun onCleared() { controller?.removeListener(playerListener); MediaController.releaseFuture(controllerFuture); super.onCleared() }
}

fun currentStreak(days:List<DailyActivity>): Int {
    val active=days.filter { it.listenedMs>0 }.mapNotNull { runCatching { LocalDate.parse(it.day) }.getOrNull() }.toSet()
    var day=LocalDate.now(); if(day !in active) day=day.minusDays(1)
    var count=0; while(day in active) { count++; day=day.minusDays(1) }; return count
}

package app.afterhours.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.*
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.session.*
import app.afterhours.*
import app.afterhours.data.*
import app.afterhours.recommendation.RecommendationEngine
import app.afterhours.party.PartyUiState
import app.afterhours.party.PartyTrack
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.IOException

fun TrackEntity.mediaItem(): MediaItem = MediaItem.Builder().setMediaId(id).setUri("afterhours://track/"+Uri.encode(id))
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
        .setArtworkUri(artwork.takeIf { it.isNotBlank() }?.let(Uri::parse)).build()).build()

private fun MediaItem.withSmartPlayReason(reason:String):MediaItem = if(reason.isBlank()) this else
    buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(Bundle().apply {
        putString("afterhours.smartReason",reason)
    }).build()).build()

data class SavedQueue(val ids:List<String>,val index:Int,val position:Long,val shuffle:Boolean,val repeat:Int,
    val smartReasons:Map<String,String> = emptyMap())

@UnstableApi
class PlaybackService : MediaSessionService() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var player:ExoPlayer
    private var session:MediaSession?=null
    private lateinit var graph:AppGraph
    private lateinit var ledger:PlaybackLedger
    @Volatile private var offlineOnly=false
    private var sleepDeadline=0L
    private var restoring=false
    private var ticks=0
    private var lastPlaying=false
    private var lastDuration=0L

    override fun onCreate() {
        super.onCreate()
        graph=(application as AfterHoursApp).graph
        ledger=PlaybackLedger(graph)
        val gated=androidx.media3.datasource.DataSource.Factory { PlaybackDataSource(graph) }
        player=ExoPlayer.Builder(this)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(gated))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(10_000,30_000,1000,2000).build())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),true)
            .setHandleAudioBecomingNoisy(true).build()
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        session=MediaSession.Builder(this,player).setSessionActivity(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setCallback(object:MediaSession.Callback {
                override fun onAddMediaItems(mediaSession:MediaSession, controller:MediaSession.ControllerInfo, mediaItems:List<MediaItem>): ListenableFuture<List<MediaItem>> {
                    val result=SettableFuture.create<List<MediaItem>>()
                    scope.launch {
                        try { result.set(withContext(Dispatchers.IO) { mediaItems.mapNotNull { graph.dao.track(it.mediaId)?.takeIf { t->t.playable }?.mediaItem() } }) }
                        catch(e:Exception) { result.setException(e) }
                    }
                    return result
                }
                override fun onConnect(session:MediaSession,controller:MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                    val base=super.onConnect(session,controller)
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailablePlayerCommands(base.availablePlayerCommands)
                        .setAvailableSessionCommands(base.availableSessionCommands.buildUpon().add(SessionCommand("sleep",Bundle.EMPTY)).add(SessionCommand("restore",Bundle.EMPTY)).add(SessionCommand("visualizerSession",Bundle.EMPTY)).build()).build()
                }
                override fun onCustomCommand(session:MediaSession,controller:MediaSession.ControllerInfo,command:SessionCommand,args:Bundle): ListenableFuture<SessionResult> {
                    if(command.customAction=="visualizerSession" && controller.packageName==packageName) {
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply {
                            putInt("audioSessionId", player.audioSessionId)
                        }))
                    }
                    if(command.customAction=="sleep") {
                        val minutes=args.getInt("minutes",0).coerceIn(0,240)
                        sleepDeadline=if(minutes==0) 0 else SystemClock.elapsedRealtime()+minutes*60_000L
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    if(command.customAction=="restore" && controller.packageName==packageName) {
                        val result=SettableFuture.create<SessionResult>()
                        scope.launch {
                            try {
                                sample(); player.pause(); player.clearMediaItems()
                                ledger.clear()
                                withContext(Dispatchers.IO) { graph.dao.deleteState("queue") }
                                result.set(SessionResult(SessionResult.RESULT_SUCCESS))
                            } catch(e:Exception) { result.setException(e) }
                        }
                        return result
                    }
                    return super.onCustomCommand(session,controller,command,args)
                }
            }).build()
        player.addListener(object:Player.Listener {
            override fun onMediaItemTransition(item:MediaItem?,reason:Int) {
                if(item==null) return
                ledger.begin(item.mediaId, reason==Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT || reason==Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, graph.network.online())
                persistQueue()
                if(graph.party.state.value.roomId.isNotBlank()) {
                    if(!partyApplying) {
                        val room=graph.party.state.value
                        if(room.isHost) graph.party.publishProgress(player.currentPosition,player.isPlaying,player.currentMediaItemIndex)
                        else graph.party.localSelect(player.currentMediaItemIndex,player.currentPosition,player.isPlaying)
                    }
                } else queueSmartRecommendation()
            }
            override fun onPositionDiscontinuity(old:Player.PositionInfo,new:Player.PositionInfo,reason:Int) {
                ledger.sample(old.positionMs,lastDuration.takeIf { it>0 } ?: player.duration,lastPlaying,graph.network.online())
                if(old.mediaItem?.mediaId==new.mediaItem?.mediaId) ledger.sample(new.positionMs,player.duration,player.isPlaying,graph.network.online())
                if(!partyApplying && reason==Player.DISCONTINUITY_REASON_SEEK && graph.party.state.value.roomId.isNotBlank())
                    graph.party.localSeek(new.positionMs)
            }
            override fun onIsPlayingChanged(isPlaying:Boolean) {
                sample();persistQueue()
                if(!partyApplying) graph.party.localPlaying(isPlaying,player.currentPosition)
            }
            override fun onPlaybackStateChanged(playbackState:Int) { sample() }
            override fun onPlayerError(error:PlaybackException) {
                val id=player.currentMediaItem?.mediaId ?: return
                if(id.startsWith("party:")) {
                    graph.party.reportPlaybackError(error.cause?.message ?: error.message ?: "Player error ${error.errorCode}")
                    return
                }
                if(error.errorCode in listOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,PlaybackException.ERROR_CODE_DECODING_FAILED)) {
                    graph.scope.launch { graph.audioCache.invalidate(id) }
                }
            }
        })
        scope.launch {
            graph.settings.flow.collect { settings ->
                val entered=settings.offlineOnly && !offlineOnly
                offlineOnly=settings.offlineOnly
                if(entered) {
                    graph.http.dispatcher.cancelAll()
                    val id=player.currentMediaItem?.mediaId
                    val pos=player.currentPosition;val resume=player.isPlaying
                    player.stop()
                    if(id!=null) {
                        val canRead=withContext(Dispatchers.IO) { graph.dao.track(id)?.offline==true || graph.audioCache.completeAsset(id)!=null }
                        if(canRead) { player.seekTo(pos);player.prepare();if(resume) player.play() }
                    }
                }
            }
        }
        scope.launch {
            graph.network.flow.collect { online ->
                if(online && !offlineOnly && player.playerError!=null && player.playWhenReady) { player.prepare(); player.play() }
            }
        }
        scope.launch {
            var lastRoom=""
            var lastRevision=-1L
            var lastPlaybackRevision=-1L
            var recoveryPaused=false
            graph.party.state.collect { state ->
                if(state.roomId.isBlank()) {
                    if(lastRoom.isNotBlank()) {
                        if(player.currentMediaItem?.mediaId?.startsWith("party:")==true) {
                            player.pause();player.clearMediaItems()
                        } else {
                            (0 until player.mediaItemCount).reversed().filter { player.getMediaItemAt(it).mediaId.startsWith("party:") }.forEach(player::removeMediaItem)
                        }
                    }
                    lastRoom="";lastRevision=-1;lastPlaybackRevision=-1;recoveryPaused=false
                } else {
                    lastRoom=state.roomId
                    if(!state.isHost && state.status in setOf("Reconnecting","Disconnected")) {
                        if(player.isPlaying) player.pause()
                        recoveryPaused=true
                    } else if(!state.isHost && recoveryPaused && state.status=="Connected to room") {
                        applyPartyPlayback(state);lastPlaybackRevision=state.playbackRevision;lastRevision=state.revision;recoveryPaused=false
                    } else if(state.playbackRevision!=lastPlaybackRevision) {
                        applyPartyPlayback(state);lastPlaybackRevision=state.playbackRevision;lastRevision=state.revision
                    } else if(state.revision!=lastRevision) {
                        reconcilePartyQueue(state);lastRevision=state.revision
                        if(!state.isHost && state.playing && player.isPlaying && state.hostElapsedMs>0) correctPartyDrift(state)
                    } else if(!state.isHost && state.playing && player.isPlaying && state.hostElapsedMs>0) {
                        correctPartyDrift(state)
                    }
                }
            }
        }
        scope.launch {
            graph.ready.await()
            val json=withContext(Dispatchers.IO) { graph.dao.state("queue") }
            // Never replace a queue already provided by a connected UI.
            if(json!=null && player.mediaItemCount==0) runCatching {
                val saved=Gson().fromJson(json,SavedQueue::class.java)
                val items=withContext(Dispatchers.IO) { saved.ids.mapNotNull { id ->
                    graph.dao.track(id)?.takeIf { t->t.playable && (!offlineOnly || t.offline || graph.audioCache.completeAsset(t.id)!=null) }
                        ?.mediaItem()?.withSmartPlayReason(saved.smartReasons.orEmpty()[id].orEmpty())
                } }
                if(items.isNotEmpty() && player.mediaItemCount==0) {
                    restoring=true
                    val wanted=saved.ids.getOrNull(saved.index)
                    val index=items.indexOfFirst { it.mediaId==wanted }.coerceAtLeast(0)
                    player.setMediaItems(items,index,if(items[index].mediaId==wanted) saved.position.coerceAtLeast(0) else 0)
                    player.shuffleModeEnabled=saved.shuffle; player.repeatMode=saved.repeat
                    player.prepare(); restoring=false
                }
            }
            while(isActive) {
                sample(); ticks++
                if(ticks%5==0 && player.isPlaying) {
                    persistQueue()
                    if(graph.party.state.value.isHost && graph.party.state.value.roomId.isNotBlank())
                        graph.party.publishProgress(player.currentPosition,true,player.currentMediaItemIndex)
                }
                if(sleepDeadline!=0L && SystemClock.elapsedRealtime()>=sleepDeadline) { player.pause(); sleepDeadline=0 }
                delay(1000)
            }
        }
    }
    private var partyApplying=false
    private suspend fun applyPartyPlayback(state:PartyUiState) {
        if(state.queue.isEmpty()) return
        val tracks=partyTracks(state) ?: return
        val index=state.currentIndex.coerceIn(0,tracks.lastIndex)
        val offset=if(state.isHost) 0L else state.clockOffsetMs
        val outputOffset=if(state.isHost) 0L else graph.settings.flow.first().partySyncOffsetMs
        val now=SystemClock.elapsedRealtime()
        val expected=(state.positionMs+(now+offset-state.hostElapsedMs).coerceAtLeast(0)+outputOffset).coerceAtLeast(0)
        val localDeadline=if(state.startAtHostElapsedMs>0) state.startAtHostElapsedMs-offset-outputOffset else now+300
        partyApplying=true
        try {
            player.setMediaItems(tracks.map { it.mediaItem() },index,if(state.startAtHostElapsedMs>0) (state.positionMs+outputOffset).coerceAtLeast(0) else expected)
            player.prepare()
            if(state.playing) {
                val wait=(localDeadline-SystemClock.elapsedRealtime()).coerceIn(0,3000)
                scope.launch {
                    delay(wait)
                    if(graph.party.state.value.roomId==state.roomId && graph.party.state.value.playbackRevision==state.playbackRevision) player.play()
                }
            } else player.pause()
        } finally { scope.launch { delay(350);partyApplying=false } }
    }
    private suspend fun partyTracks(state:PartyUiState):List<TrackEntity>? = withContext(Dispatchers.IO) {
        state.queue.map { shared ->
            if(shared.ownerId==state.selfId) graph.dao.track(shared.id) ?: return@withContext null
            val localId="party:${state.roomId}:${shared.ownerId}:${shared.id}"
            TrackEntity(id=localId,title=shared.title,artist=shared.artist,album=shared.album,durationMs=shared.durationMs,
                streamUrl=shared.streamUrl,artwork=shared.artwork,source="PARTY",license="Temporary local room stream",
                inLibrary=false,mimeType=shared.mimeType,cachePermission="RESTRICTED",savePermission="RESTRICTED")
                .also { graph.dao.putTrack(it) }
        }
    }
    private suspend fun reconcilePartyQueue(state:PartyUiState) {
        if(state.queue.isEmpty()) return
        val tracks=partyTracks(state) ?: return
        val desired=tracks.map { it.id }
        val current=(0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        if(current==desired && player.currentMediaItemIndex==state.currentIndex) return
        if(current==desired && player.currentMediaItemIndex!=state.currentIndex) {
            val offset=if(state.isHost) 0L else state.clockOffsetMs
            val userOffset=if(state.isHost) 0L else graph.settings.flow.first().partySyncOffsetMs
            val expected=(state.positionMs+(SystemClock.elapsedRealtime()+offset-state.hostElapsedMs).coerceAtLeast(0)+userOffset).coerceAtLeast(0)
            partyApplying=true;player.seekTo(state.currentIndex.coerceIn(0,desired.lastIndex),expected)
            scope.launch { delay(350);partyApplying=false }
            return
        }
        if(desired.size>=current.size && desired.take(current.size)==current) {
            tracks.drop(current.size).forEach { player.addMediaItem(it.mediaItem()) }
        } else {
            val id=player.currentMediaItem?.mediaId
            val position=player.currentPosition
            val shouldPlay=player.isPlaying
            val index=desired.indexOf(id).takeIf { it>=0 } ?: state.currentIndex.coerceIn(0,desired.lastIndex)
            partyApplying=true
            player.setMediaItems(tracks.map { it.mediaItem() },index,position);player.prepare()
            if(shouldPlay) player.play() else player.pause()
            scope.launch { delay(350);partyApplying=false }
        }
    }
    private suspend fun correctPartyDrift(state:PartyUiState) {
        val expected=(state.positionMs+(SystemClock.elapsedRealtime()+state.clockOffsetMs-state.hostElapsedMs)).coerceAtLeast(0)
        val localOffset=graph.settings.flow.first().partySyncOffsetMs
        val drift=expected+localOffset-player.currentPosition
        if(kotlin.math.abs(drift)<80) { if(player.playbackParameters.speed!=1f) player.setPlaybackSpeed(1f);return }
        if(kotlin.math.abs(drift)<=450) {
            player.setPlaybackSpeed((1f+(drift/45000f)).coerceIn(.99f,1.01f))
            scope.launch { delay(1800);if(graph.party.state.value.roomId==state.roomId) player.setPlaybackSpeed(1f) }
        } else {
            player.setPlaybackSpeed(1f)
            partyApplying=true
            player.seekTo((expected+localOffset).coerceAtLeast(0))
            scope.launch { delay(350);partyApplying=false }
        }
    }
    private fun sample() { if(::player.isInitialized) {
        ledger.sample(player.currentPosition,player.duration,player.isPlaying,graph.network.online())
        lastPlaying=player.isPlaying; if(player.duration>0) lastDuration=player.duration
    } }
    private var recommendationJob:Job?=null
    private fun queueSmartRecommendation() {
        recommendationJob?.cancel()
        if(!::player.isInitialized || player.repeatMode==Player.REPEAT_MODE_ONE) return
        val index=player.currentMediaItemIndex
        if(index<0 || index!=player.mediaItemCount-1) return
        val currentId=player.currentMediaItem?.mediaId ?: return
        recommendationJob=scope.launch {
            try {
                val settings=graph.settings.flow.first()
                if(!settings.smartAutoplay || graph.party.state.value.roomId.isNotBlank()) return@launch
                val current=withContext(Dispatchers.IO) { graph.dao.track(currentId) } ?: return@launch
                if(current.source=="PARTY") return@launch
                val localOnly=settings.offlineOnly || !graph.network.online()
                val library=withContext(Dispatchers.IO) {
                    graph.dao.libraryOnce().filter { track ->
                        !localOnly || track.offline || graph.audioCache.completeAsset(track.id)!=null
                    }
                }
                // A provider's actual related-song feed is a stronger signal than search order.
                // When offline, SmartPlay is entirely local and never makes this request.
                val related=if(!localOnly && settings.smartPlayMode=="Adventurous")
                    runCatching { graph.discovery.related(current,settings) }.getOrDefault(emptyList()) else emptyList()
                val sameArtistPool=if(!localOnly && related.none { it.artist.equals(current.artist,ignoreCase=true) })
                    runCatching { graph.discovery.artistRadio(current,settings) }.getOrDefault(emptyList()) else emptyList()
                val savedById=library.associateBy { it.id }
                val candidates=((related+sameArtistPool).map { savedById[it.id] ?: it }+library).distinctBy { it.id }
                val recent=withContext(Dispatchers.IO) { graph.dao.recentTrackIds(30).toSet() }
                val queued=(0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
                val playlistLinks=withContext(Dispatchers.IO) {
                    val entries=graph.dao.entriesOnce()
                    val groups=entries.filter { it.trackId==currentId }.map { it.playlistId }.toSet()
                    entries.filter { it.playlistId in groups }.map { it.trackId }.toSet()
                }
                val choice=RecommendationEngine.choosePick(current,candidates,recent,queued,
                    settings.avoidRecentlyPlayed,settings.avoidUnsolicitedVariants,
                    related.mapIndexed { i,t->t.id to i }.toMap(),playlistLinks,limit=1000)
                if(choice!=null && player.currentMediaItem?.mediaId==currentId && player.currentMediaItemIndex==player.mediaItemCount-1 &&
                    graph.party.state.value.roomId.isBlank() && graph.settings.flow.first().smartAutoplay) {
                    withContext(Dispatchers.IO) { graph.repository.save(choice.track) }
                    player.addMediaItem(choice.track.mediaItem().withSmartPlayReason(choice.reason))
                    persistQueue()
                }
            } catch (e:CancellationException) { throw e }
            catch (_:Exception) { }
        }
    }
    private fun persistQueue() {
        if(restoring || player.mediaItemCount==0) return
        val items=(0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        val reasons=items.mapNotNull { item ->
            item.mediaMetadata.extras?.getString("afterhours.smartReason")?.takeIf { it.isNotBlank() }
                ?.let { item.mediaId to it }
        }.toMap()
        val data=SavedQueue(items.map { it.mediaId },player.currentMediaItemIndex,player.currentPosition,player.shuffleModeEnabled,player.repeatMode,reasons)
        graph.scope.launch { graph.dao.putState(StateEntity("queue",Gson().toJson(data))) }
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo): MediaSession? = session
    override fun onTaskRemoved(rootIntent:Intent?) { if(!player.playWhenReady) stopSelf() }
    override fun onDestroy() {
        sample(); persistQueue(); ledger.finish()
        session?.release(); player.release(); scope.cancel(); super.onDestroy()
    }
}

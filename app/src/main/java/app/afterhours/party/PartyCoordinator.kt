package app.afterhours.party

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.net.Uri
import android.net.ConnectivityManager
import android.net.Network
import app.afterhours.data.TrackEntity
import app.afterhours.data.MusicDao
import com.google.gson.Gson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.java_websocket.WebSocket
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.handshake.ServerHandshake
import org.java_websocket.server.WebSocketServer
import java.io.Closeable
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class PartyRoom(val name:String,val host:String,val port:Int,val roomId:String,val token:String)
data class PartyTrack(
    val id:String,val title:String,val artist:String,val album:String,val durationMs:Long,
    val artwork:String,val mimeType:String,val ownerId:String,val ownerName:String,val streamUrl:String
)
data class PartyUiState(
    val status:String="Not in a room",val roomId:String="",val isHost:Boolean=false,val selfId:String="",
    val address:String="",val controlPort:Int=0,val audioPort:Int=0,val pairingUri:String="",
    val participants:List<String> = emptyList(),val rooms:List<PartyRoom> = emptyList(),
    val queue:List<PartyTrack> = emptyList(),val currentIndex:Int=0,val playing:Boolean=false,
    val positionMs:Long=0,val revision:Long=0,val playbackRevision:Long=0,val hostElapsedMs:Long=0,
    val startAtHostElapsedMs:Long=0,val clockOffsetMs:Long=0,val roundTripMs:Long=0,val error:String=""
)

private data class PartyWire(
    val type:String="",val token:String="",val sender:String="",val name:String="",
    val reason:String="",
    val commandId:String="",val roomId:String="",val revision:Long=0,val playbackRevision:Long=0,
    val queue:List<PartyTrack> = emptyList(),val currentIndex:Int=0,val playing:Boolean=false,
    val positionMs:Long=0,val hostElapsedMs:Long=0,val startAtHostElapsedMs:Long=0,
    val track:PartyTrack?=null,val index:Int=0,val offsetMs:Long=0,val pingSentAt:Long=0,
    val hostReceivedAt:Long=0,val hostSentAt:Long=0,val participants:List<String> = emptyList()
)

/** Local-only room control. A short-lived pairing secret gates commands and track URLs. */
class PartyCoordinator(private val context:Context,private val dao:MusicDao) : Closeable {
    private val gson=Gson()
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private val random=SecureRandom()
    private val prefs=context.getSharedPreferences("party_identity",Context.MODE_PRIVATE)
    val selfId:String=prefs.getString("device_id",null) ?: token(12).also { prefs.edit().putString("device_id",it).apply() }
    private val mutableState=MutableStateFlow(PartyUiState(selfId=selfId))
    val state:StateFlow<PartyUiState> = mutableState.asStateFlow()
    private val hostPeers=ConcurrentHashMap<WebSocket,String>()
    private val heartbeats=ConcurrentHashMap<String,Long>()
    private val seenCommands=Collections.synchronizedSet(LinkedHashSet<String>())
    private val lock=Any()
    private var token=""
    private var roomName="AfterHours room"
    private var server:WebSocketServer?=null
    private var client:RoomClient?=null
    private var reconnectJob:Job?=null
    private var audio:RangeAudioServer?=null
    private var nsd:NsdManager?=null
    private var registration:NsdManager.RegistrationListener?=null
    private var pendingServiceUpdate=false
    private var networkCallback:ConnectivityManager.NetworkCallback?=null
    private var discovery:NsdManager.DiscoveryListener?=null
    private var multicast:WifiManager.MulticastLock?=null
    private var serverPort=0
    private var hostAddress=""
    private var roomTokenExpiresAt=0L
    private var revision=0L
    private var playbackRevision=0L
    private var clockSamples:List<Pair<Long,Long>> = emptyList()

    suspend fun createRoom(name:String="AfterHours room") = withContext(Dispatchers.IO) {
        leaveRoom()
        roomName=name.trim().take(48).ifBlank { "AfterHours room" }
        token=token(32); roomTokenExpiresAt=SystemClock.elapsedRealtime()+60*60*1000L
        hostAddress=localAddress() ?: error("Could not find a local Wi-Fi address. Connect both phones to the same Wi-Fi or hotspot.")
        audio=RangeAudioServer(context).also { it.start() }
        val started=CountDownLatch(1)
        val ws=object:WebSocketServer(InetSocketAddress(0)) {
            override fun onStart() { started.countDown() }
            override fun onOpen(conn:WebSocket,handshake:ClientHandshake) { }
            override fun onClose(conn:WebSocket,code:Int,reason:String,remote:Boolean) { hostPeers.remove(conn); if(mutableState.value.isHost && mutableState.value.roomId.isNotBlank()) refreshParticipants() }
            override fun onMessage(conn:WebSocket,message:String) { handleHostMessage(conn,message) }
            override fun onError(conn:WebSocket?,ex:Exception) { if(conn==null) mutableState.value=mutableState.value.copy(error="Room network error: ${ex.message}") }
        }
        server=ws; ws.start()
        check(started.await(5,TimeUnit.SECONDS)) { "Could not start the local room endpoint" }
        serverPort=ws.port
        val roomId=token(4).uppercase()
        val pairing=Uri.Builder().scheme("afterhours").authority("party").appendQueryParameter("host",hostAddress)
            .appendQueryParameter("port",serverPort.toString()).appendQueryParameter("token",token)
            .appendQueryParameter("room",roomId).build().toString()
        mutableState.value=PartyUiState(status="Waiting for another listener",roomId=roomId,isHost=true,selfId=selfId,
            address=hostAddress,controlPort=serverPort,audioPort=audio!!.port,pairingUri=pairing,participants=listOf(deviceName()))
        publishService(roomId,serverPort)
        watchNetwork()
        scope.launch {
            while(isActive && mutableState.value.roomId==roomId && mutableState.value.isHost) {
                delay(5000)
                val now=SystemClock.elapsedRealtime()
                val stale=heartbeats.filterValues { now-it>15_000 }.keys
                if(stale.isNotEmpty()) {
                    hostPeers.keys.toList().forEach { socket -> if(socket.isOpen) socket.close(1001,"Heartbeat timed out") }
                    refreshParticipants()
                }
            }
        }
    }

    fun startDiscovery() {
        stopDiscovery()
        val manager=context.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsd=manager
        runCatching {
            val wifi=context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicast=wifi.createMulticastLock("afterhours-party-discovery").apply { setReferenceCounted(false); acquire() }
        }
        val rooms=mutableMapOf<String,PartyRoom>()
        val listener=object:NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType:String) {
                val old=mutableState.value
                mutableState.value=old.copy(status=if(old.roomId.isBlank()) "Looking for nearby AfterHours rooms" else "Reconnecting",error="")
            }
            override fun onServiceFound(service:NsdServiceInfo) {
                if(!service.serviceType.contains("_afterhours._tcp")) return
                runCatching { manager.resolveService(service,object:NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo:NsdServiceInfo,errorCode:Int) { }
                    override fun onServiceResolved(serviceInfo:NsdServiceInfo) {
                        val roomId=serviceInfo.attributes["room"]?.toString(Charsets.UTF_8).orEmpty()
                        val pairingToken=serviceInfo.attributes["pair"]?.toString(Charsets.UTF_8).orEmpty()
                        val host=serviceInfo.host?.hostAddress ?: return
                        if(roomId.isBlank() || pairingToken.isBlank() || !isLocalHost(host)) return
                        synchronized(rooms) {
                            rooms[roomId]=PartyRoom(serviceInfo.serviceName,host,serviceInfo.port,roomId,pairingToken)
                            mutableState.value=mutableState.value.copy(rooms=rooms.values.toList())
                        }
                    }
                }) }
            }
            override fun onServiceLost(service:NsdServiceInfo) {
                synchronized(rooms) { rooms.entries.removeAll { it.value.name==service.serviceName }; mutableState.value=mutableState.value.copy(rooms=rooms.values.toList()) }
            }
            override fun onDiscoveryStopped(serviceType:String) { }
            override fun onStartDiscoveryFailed(serviceType:String,errorCode:Int) {
                val old=mutableState.value
                mutableState.value=old.copy(status=if(old.roomId.isBlank()) "Room discovery unavailable" else "Reconnecting",error="Automatic discovery failed. Use the QR code or manual IP address.")
                runCatching { manager.stopServiceDiscovery(this) }
            }
            override fun onStopDiscoveryFailed(serviceType:String,errorCode:Int) { }
        }
        discovery=listener
        runCatching { manager.discoverServices("_afterhours._tcp.",NsdManager.PROTOCOL_DNS_SD,listener) }
            .onFailure { mutableState.value=mutableState.value.copy(status="Room discovery unavailable",error="Use the QR code or manual IP address.") }
    }

    fun stopDiscovery() {
        val manager=nsd; val listener=discovery
        if(manager!=null && listener!=null) runCatching { manager.stopServiceDiscovery(listener) }
        discovery=null
        runCatching { multicast?.release() }; multicast=null
    }

    suspend fun joinRoom(host:String,port:Int,pairingToken:String,roomId:String) = withContext(Dispatchers.IO) {
        require(isLocalHost(host)) { "Enter a local Wi-Fi address, such as 192.168.1.20" }
        require(port in 1024..65535 && pairingToken.matches(Regex("[A-Fa-f0-9]{48,80}")) && roomId.matches(Regex("[A-Za-z0-9_-]{3,24}"))) { "The room code is invalid or expired." }
        leaveRoom()
        token=pairingToken; hostAddress=host; serverPort=port
        audio=RangeAudioServer(context).also { it.start() }
        mutableState.value=PartyUiState(status="Connecting to room",roomId=roomId,isHost=false,selfId=selfId,address=host,
            controlPort=port,audioPort=audio!!.port,pairingUri="")
        watchNetwork()
        reconnectJob?.cancel()
        val ws=RoomClient(URI("ws://$host:$port"),roomId);client=ws
        val connected=runCatching { ws.connectBlocking(8,TimeUnit.SECONDS) }.getOrDefault(false)
        if(!connected) {
            if(client===ws) client=null
            mutableState.value=mutableState.value.copy(status="Reconnecting",error="Room connection lost")
            startReconnect(roomId)
        } else {
            // A WebSocket handshake only proves that a socket opened. The host must send a
            // room snapshot before this phone is shown as joined.
            scope.launch {
                delay(6000)
                if(client===ws && mutableState.value.roomId==roomId && mutableState.value.status=="Confirming room pairing") {
                    mutableState.value=mutableState.value.copy(status="Pairing not confirmed",error="The host did not confirm this room. Connect both phones to the same Wi-Fi or hotspot, then use a fresh pairing link.")
                    ws.closeAfterPairingFailure()
                }
            }
        }
    }

    suspend fun joinRoom(value:String) {
        val uri=Uri.parse(value.trim())
        require(uri.scheme=="afterhours" && uri.host=="party") { "Scan an AfterHours room QR code or paste its pairing link." }
        joinRoom(uri.getQueryParameter("host") ?: error("Pairing link has no host"),
            uri.getQueryParameter("port")?.toIntOrNull() ?: error("Pairing link has no port"),
            uri.getQueryParameter("token") ?: error("Pairing link has no token"),
            uri.getQueryParameter("room") ?: error("Pairing link has no room ID"))
    }

    fun addTrack(track:TrackEntity) {
        if(!track.offline || track.localUri.isBlank()) { mutableState.value=mutableState.value.copy(error="Party Mode shares music available on this device. Save or import the audio first."); return }
        val room=mutableState.value
        if(!room.isHost && room.status!="Connected to room") { mutableState.value=room.copy(error="Join the host first before adding a song."); return }
        val audioServer=audio ?: return
        val advertisedHost=if(room.isHost) room.address else localAddress()
        if(advertisedHost.isNullOrBlank()) { mutableState.value=room.copy(error="Could not find this phone's Wi-Fi address for audio sharing."); return }
        val url=runCatching { audioServer.share(track,advertisedHost) }.getOrElse { mutableState.value=room.copy(error=it.message ?: "Could not share this audio"); return }
        val artwork=track.artwork.takeIf { it.startsWith("https://") }
            ?: track.artwork.takeIf { it.startsWith("file:") }?.let { runCatching { audioServer.shareArtwork(it,advertisedHost) }.getOrNull() }.orEmpty()
        val shared=PartyTrack(track.id,track.title.take(180),track.artist.take(180),track.album.take(180),track.durationMs,
            artwork,track.mimeType.take(80),selfId,deviceName(),url)
        if(mutableState.value.isHost) hostCommand("add",track=shared)
        else send(PartyWire(type="add",token=token,sender=selfId,name=deviceName(),commandId=token(12),track=shared))
    }
    fun play() = command("play")
    fun pause(positionMs:Long=mutableState.value.positionMs) = command("pause",positionMs=positionMs)
    fun next() = command("next")
    fun previous() = command("previous")
    fun seek(positionMs:Long) = command("seek",positionMs=positionMs.coerceAtLeast(0))
    fun reportPlaybackError(message:String) {
        mutableState.value=mutableState.value.copy(error="Party playback failed: ${message.take(180)}")
    }
    fun localSelect(index:Int,positionMs:Long,playing:Boolean) {
        val state=mutableState.value
        if(state.roomId.isBlank() || index !in state.queue.indices || index==state.currentIndex) return
        if(state.isHost) hostCommand("select",index=index,positionMs=positionMs)
        else send(PartyWire(type="select",token=token,sender=selfId,commandId=token(12),index=index,positionMs=positionMs))
    }
    fun localPlaying(playing:Boolean,positionMs:Long) {
        val state=mutableState.value
        if(state.roomId.isBlank() || state.playing==playing) return
        if(state.isHost) hostCommand(if(playing) "play" else "pause",positionMs=positionMs)
        else send(PartyWire(type=if(playing) "play" else "pause",token=token,sender=selfId,commandId=token(12),positionMs=positionMs))
    }
    fun localSeek(positionMs:Long) {
        if(mutableState.value.roomId.isNotBlank()) command("seek",positionMs=positionMs.coerceAtLeast(0))
    }
    fun remove(index:Int) = command("remove",index=index)
    fun move(from:Int,to:Int) = command("move",index=from,offsetMs=to.toLong())
    fun leaveRoom() {
        reconnectJob?.cancel();reconnectJob=null
        unwatchNetwork()
        stopDiscovery()
        client?.close(); client=null
        server?.let { runCatching { it.stop(500) } }; server=null
        registration?.let { listener -> nsd?.let { m->runCatching { m.unregisterService(listener) } } }; registration=null
        audio?.close();audio=null
        hostPeers.clear();heartbeats.clear()
        token="";serverPort=0;hostAddress="";revision=0;playbackRevision=0;clockSamples=emptyList()
        mutableState.value=PartyUiState(selfId=selfId)
        scope.launch { runCatching { dao.deleteTemporaryPartyTracks() } }
    }

    @Synchronized fun publishProgress(positionMs:Long,playing:Boolean,currentIndex:Int=mutableState.value.currentIndex) {
        if(!mutableState.value.isHost || mutableState.value.queue.isEmpty()) return
        val old=mutableState.value
        val changed=currentIndex!=old.currentIndex || playing!=old.playing
        if(changed) revision++
        mutableState.value=old.copy(positionMs=positionMs.coerceAtLeast(0),playing=playing,currentIndex=currentIndex.coerceIn(0,old.queue.lastIndex),
            revision=revision,playbackRevision=playbackRevision,hostElapsedMs=SystemClock.elapsedRealtime())
        broadcast(PartyWire(type=if(changed) "snapshot" else "tick"))
    }

    private fun command(type:String,index:Int=0,positionMs:Long=0,offsetMs:Long=0) {
        if(mutableState.value.roomId.isBlank()) return
        if(mutableState.value.isHost) hostCommand(type,index=index,positionMs=positionMs,offsetMs=offsetMs)
        else send(PartyWire(type=type,token=token,sender=selfId,commandId=token(12),index=index,positionMs=positionMs,offsetMs=offsetMs))
    }

    @Synchronized private fun hostCommand(type:String,index:Int=0,positionMs:Long=0,offsetMs:Long=0,track:PartyTrack?=null) {
        val old=mutableState.value
        var queue=old.queue; var selected=old.currentIndex; var pos=old.positionMs; var playing=old.playing
        var startAt=0L
        when(type) {
            "add" -> if(track!=null && queue.none { it.ownerId==track.ownerId && it.id==track.id }) { queue=queue+track; if(queue.size==1) selected=0 }
            "play" -> { if(queue.isEmpty()) return; if(selected !in queue.indices) selected=0; playing=true; startAt=SystemClock.elapsedRealtime()+2500 }
            "pause" -> { if(positionMs>0) pos=positionMs;playing=false }
            "next" -> { if(queue.isNotEmpty()) { selected=(selected+1).coerceAtMost(queue.lastIndex); pos=0; playing=true; startAt=SystemClock.elapsedRealtime()+2500 } }
            "previous" -> { if(queue.isNotEmpty()) { selected=(selected-1).coerceAtLeast(0); pos=0; playing=true; startAt=SystemClock.elapsedRealtime()+2500 } }
            "seek" -> { pos=positionMs; startAt=if(playing) SystemClock.elapsedRealtime()+800 else 0 }
            "select" -> { if(index in queue.indices) { selected=index;pos=positionMs;playing=true;startAt=SystemClock.elapsedRealtime()+900 } }
            "remove" -> { if(index in queue.indices) { queue=queue.toMutableList().also { it.removeAt(index) }; selected=selected.coerceIn(0,(queue.size-1).coerceAtLeast(0)); pos=0; if(queue.isEmpty()) playing=false; startAt=if(playing) SystemClock.elapsedRealtime()+1800 else 0 } }
            "move" -> { val to=offsetMs.toInt(); if(index in queue.indices && to in queue.indices) { val list=queue.toMutableList(); val moved=list.removeAt(index);list.add(to,moved);queue=list; selected=queue.indexOfFirst { it.ownerId==old.queue.getOrNull(old.currentIndex)?.ownerId && it.id==old.queue.getOrNull(old.currentIndex)?.id }.coerceAtLeast(0) } }
            else -> return
        }
        revision++
        if(type!="add") playbackRevision++
        mutableState.value=old.copy(queue=queue,currentIndex=selected,positionMs=pos,playing=playing,
            revision=revision,playbackRevision=playbackRevision,hostElapsedMs=SystemClock.elapsedRealtime(),startAtHostElapsedMs=startAt,
            status=if(hostPeers.isEmpty()) "Waiting for another listener" else "Connected · ${hostPeers.size+1} listeners",error="")
        broadcast(PartyWire(type="snapshot",startAtHostElapsedMs=startAt))
    }

    private fun handleHostMessage(conn:WebSocket,raw:String) {
        val message=decode(raw) ?: return
        if(message.type=="join") {
            val reason=when {
                SystemClock.elapsedRealtime()>roomTokenExpiresAt -> "Pairing link expired. Create a new room link."
                message.token!=token -> "Pairing token does not match this room."
                message.roomId!=mutableState.value.roomId -> "This pairing link belongs to a different room."
                hostPeers.isNotEmpty() -> "This room already has a guest connected."
                !message.sender.matches(Regex("[A-Fa-f0-9]{12,32}")) -> "The joining device ID is invalid."
                else -> ""
            }
            if(reason.isNotBlank()) { conn.send(gson.toJson(PartyWire(type="rejected",reason=reason)));conn.close(1008,reason);return }
            hostPeers[conn]=message.name.take(32).ifBlank { "Listener" };heartbeats[message.sender]=SystemClock.elapsedRealtime()
            refreshParticipants()
            conn.send(envelope("snapshot").copy(startAtHostElapsedMs=0).let(gson::toJson))
            return
        }
        val peer=hostPeers[conn] ?: return
        if(message.token!=token || message.sender.isBlank()) return
        heartbeats[message.sender]=SystemClock.elapsedRealtime()
        if(message.type=="ping") {
            val receive=SystemClock.elapsedRealtime();conn.send(gson.toJson(PartyWire(type="pong",pingSentAt=message.pingSentAt,hostReceivedAt=receive,hostSentAt=SystemClock.elapsedRealtime())))
            return
        }
        if(message.commandId.isBlank() || message.commandId.length>80) return
        val fresh=synchronized(seenCommands) {
            if(message.commandId in seenCommands) false else {
                seenCommands.add(message.commandId)
                if(seenCommands.size>512) seenCommands.firstOrNull()?.let(seenCommands::remove)
                true
            }
        }
        if(fresh) {
            if(message.type=="add") {
                val track=message.track ?: return
                if(!validTrack(message.sender,track)) return
                hostCommand("add",track=track.copy(ownerId=message.sender,ownerName=peer))
            } else hostCommand(message.type,message.index,message.positionMs,message.offsetMs)
        }
    }

    private fun validTrack(sender:String,track:PartyTrack):Boolean {
        val uri=runCatching { Uri.parse(track.streamUrl) }.getOrNull() ?: return false
        val host=uri.host ?: return false
        val pathToken=uri.lastPathSegment ?: return false
        return sender.matches(Regex("[A-Fa-f0-9]{12,32}")) && track.id.length in 1..200 &&
            track.title.isNotBlank() && track.title.length<=180 && track.artist.length<=180 &&
            uri.scheme=="http" && uri.port in 1024..65535 && isLocalHost(host) &&
            uri.path=="/audio/$pathToken" && pathToken.matches(Regex("[A-Fa-f0-9]{48,80}"))
    }

    private fun broadcast(base:PartyWire) {
        if(!mutableState.value.isHost) return
        val message=gson.toJson(envelope(base.type).copy(startAtHostElapsedMs=base.startAtHostElapsedMs))
        hostPeers.keys.toList().forEach { peer -> runCatching { if(peer.isOpen) peer.send(message) else hostPeers.remove(peer) } }
    }
    private fun envelope(type:String)=mutableState.value.let { s->PartyWire(type=type,roomId=s.roomId,revision=s.revision,playbackRevision=s.playbackRevision,
        queue=s.queue,currentIndex=s.currentIndex,playing=s.playing,positionMs=s.positionMs,hostElapsedMs=s.hostElapsedMs,
        participants=s.participants) }
    private fun send(message:PartyWire) { runCatching { client?.takeIf { it.isOpen }?.send(gson.toJson(message)) }.onFailure { mutableState.value=mutableState.value.copy(error="Room connection lost") } }
    private fun decode(raw:String):PartyWire? = if(raw.length>128_000) null else runCatching { gson.fromJson(raw,PartyWire::class.java) }.getOrNull()

    private fun handleClientMessage(message:PartyWire) {
        if(message.type in setOf("snapshot","tick") && message.roomId!=mutableState.value.roomId) return
        when(message.type) {
            "snapshot","tick" -> {
                val old=mutableState.value
                if(message.type=="snapshot" && message.revision<old.revision) return
                mutableState.value=old.copy(status="Connected to room",queue=message.queue,currentIndex=message.currentIndex.coerceIn(0,(message.queue.size-1).coerceAtLeast(0)),
                    playing=message.playing,positionMs=message.positionMs,revision=message.revision,playbackRevision=message.playbackRevision,
                    hostElapsedMs=message.hostElapsedMs,startAtHostElapsedMs=message.startAtHostElapsedMs,participants=message.participants,error="")
            }
            "pong" -> {
                val now=SystemClock.elapsedRealtime();val rtt=(now-message.pingSentAt-(message.hostSentAt-message.hostReceivedAt)).coerceAtLeast(0)
                if(rtt<1200) {
                    val offset=((message.hostReceivedAt-message.pingSentAt)+(message.hostSentAt-now))/2
                    clockSamples+=rtt to offset
                    clockSamples=clockSamples.sortedBy { it.first }.take(7)
                    val best=clockSamples.map { it.second }.sorted()
                    mutableState.value=mutableState.value.copy(roundTripMs=rtt,clockOffsetMs=best.getOrNull(best.size/2) ?: offset)
                }
            }
            "rejected" -> mutableState.value=mutableState.value.copy(status="Pairing expired",error="Create a new room QR code and reconnect.")
        }
    }

    private fun refreshParticipants() {
        val list=(listOf(deviceName())+hostPeers.values.toList()).distinct()
        val status=if(hostPeers.isEmpty()) "Waiting for another listener" else "Connected · ${list.size} listeners"
        mutableState.value=mutableState.value.copy(participants=list,status=status)
        broadcast(PartyWire(type="snapshot"))
    }

    private fun publishService(roomId:String,port:Int) {
        val manager=context.getSystemService(Context.NSD_SERVICE) as NsdManager; nsd=manager
        val info=NsdServiceInfo().apply { serviceName="AfterHours $roomId";serviceType="_afterhours._tcp.";setPort(port);setAttribute("room",roomId);setAttribute("pair",token);setAttribute("v","1") }
        val listener=object:NsdManager.RegistrationListener {
            override fun onRegistrationFailed(serviceInfo:NsdServiceInfo,errorCode:Int) { mutableState.value=mutableState.value.copy(error="Room is running, but automatic discovery failed. Share the QR code or IP address.") }
            override fun onUnregistrationFailed(serviceInfo:NsdServiceInfo,errorCode:Int) { }
            override fun onServiceRegistered(serviceInfo:NsdServiceInfo) { }
            override fun onServiceUnregistered(serviceInfo:NsdServiceInfo) {
                if(pendingServiceUpdate && mutableState.value.isHost && mutableState.value.roomId==roomId) {
                    pendingServiceUpdate=false;registration=null;publishService(roomId,serverPort)
                }
            }
        }
        registration=listener;runCatching { manager.registerService(info,NsdManager.PROTOCOL_DNS_SD,listener) }
            .onFailure { mutableState.value=mutableState.value.copy(error="Room is running, but automatic discovery failed. Share the QR code or IP address.") }
    }

    private fun watchNetwork() {
        if(networkCallback!=null) return
        val manager=context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback=object:ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network:Network) { scope.launch { delay(700);refreshRoomAddress() } }
            override fun onLost(network:Network) {
                if(!mutableState.value.isHost && mutableState.value.roomId.isNotBlank()) {
                    mutableState.value=mutableState.value.copy(status="Reconnecting",error="Local network connection lost")
                    startDiscovery()
                }
            }
        }
        networkCallback=callback
        runCatching { manager.registerDefaultNetworkCallback(callback) }.onFailure { networkCallback=null }
    }

    private fun unwatchNetwork() {
        val callback=networkCallback ?: return
        val manager=context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        runCatching { manager.unregisterNetworkCallback(callback) };networkCallback=null
    }

    private fun refreshRoomAddress() {
        val old=mutableState.value
        if(!old.isHost || old.roomId.isBlank()) return
        val address=localAddress() ?: return
        if(address==hostAddress) return
        hostAddress=address
        val pairing=Uri.Builder().scheme("afterhours").authority("party").appendQueryParameter("host",hostAddress)
            .appendQueryParameter("port",serverPort.toString()).appendQueryParameter("token",token)
            .appendQueryParameter("room",old.roomId).build().toString()
        mutableState.value=old.copy(address=hostAddress,pairingUri=pairing,status="Room address changed · updating discovery",error="")
        val listener=registration
        if(listener!=null) { pendingServiceUpdate=true;runCatching { nsd?.unregisterService(listener) }.onFailure { pendingServiceUpdate=false } }
        else publishService(old.roomId,serverPort)
    }

    private inner class RoomClient(uri:URI,private val roomId:String):WebSocketClient(uri) {
        private var pairingRejected=false
        fun closeAfterPairingFailure() { pairingRejected=true;close(1008,"Room pairing was not confirmed") }
        override fun onOpen(handshakedata:ServerHandshake) {
            mutableState.value=mutableState.value.copy(status="Confirming room pairing",error="")
            stopDiscovery()
            send(gson.toJson(PartyWire(type="join",token=token,sender=selfId,name=deviceName(),roomId=roomId)))
            scope.launch { while(isActive && isOpen) { val now=SystemClock.elapsedRealtime(); send(gson.toJson(PartyWire(type="ping",token=token,sender=selfId,pingSentAt=now))); delay(5000) } }
        }
        override fun onMessage(message:String) {
            val wire=decode(message) ?: return
            if(wire.type=="rejected") {
                pairingRejected=true;reconnectJob?.cancel()
                mutableState.value=mutableState.value.copy(status="Pairing rejected",error=wire.reason.ifBlank { "The host rejected this pairing. Create a new room QR code and reconnect." })
                close(1000,"Pairing rejected");return
            }
            handleClientMessage(wire)
        }
        override fun onClose(code:Int,reason:String,remote:Boolean) {
            if(client===this && mutableState.value.roomId==roomId) {
                if(pairingRejected) return
                mutableState.value=mutableState.value.copy(status="Reconnecting",error=reason)
                startDiscovery()
                startReconnect(roomId)
            }
        }
        override fun onError(ex:Exception) { mutableState.value=mutableState.value.copy(error="Room connection: ${ex.message}") }
    }

    private fun startReconnect(roomId:String) {
        if(reconnectJob?.isActive==true || mutableState.value.isHost || mutableState.value.roomId!=roomId || mutableState.value.status=="Pairing expired") return
        reconnectJob=scope.launch {
            for(attempt in 0 until 10) {
                if(mutableState.value.roomId!=roomId || mutableState.value.isHost) return@launch
                if(attempt>0) delay((1000L shl (attempt-1).coerceAtMost(4)).coerceAtMost(15000L))
                mutableState.value.rooms.firstOrNull { it.roomId==roomId }?.let { room ->
                    hostAddress=room.host;serverPort=room.port;token=room.token
                }
                val ws=RoomClient(URI("ws://$hostAddress:$serverPort"),roomId);client=ws
                val ok=runCatching { ws.connectBlocking(8,TimeUnit.SECONDS) }.getOrDefault(false)
                if(ok) return@launch
                if(client===ws) client=null
            }
            if(mutableState.value.roomId==roomId) mutableState.value=mutableState.value.copy(status="Disconnected",error="Could not reconnect. Check both phones are on the same Wi-Fi or hotspot.")
        }
    }

    private fun deviceName() = android.os.Build.MODEL?.take(32)?.ifBlank { "AfterHours listener" } ?: "AfterHours listener"
    private fun token(bytes:Int)=ByteArray(bytes).also(random::nextBytes).joinToString("") { "%02x".format(it) }
    private fun isLocalHost(host:String):Boolean {
        val addresses=runCatching { InetAddress.getAllByName(host) }.getOrNull() ?: return false
        return addresses.isNotEmpty() && addresses.all { it.isSiteLocalAddress || it.isLinkLocalAddress }
    }
    private fun localAddress():String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .sortedBy { network ->
                val name=network.name.lowercase()
                when { "wlan" in name || "wifi" in name || name.startsWith("ap") -> 0; "tun" in name || "vpn" in name -> 2; else -> 1 }
            }.flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()

    override fun close() { leaveRoom();scope.cancel() }
}

/** Serves only explicit tracks with unguessable room-scoped paths and supports HTTP byte ranges. */
private data class ArtworkSource(val uri:Uri?=null,val assetPath:String?=null)

private class RangeAudioServer(private val context:Context):Closeable {
    private val running=AtomicBoolean(false)
    private val tracks=ConcurrentHashMap<String,TrackEntity>()
    private val artworkUris=ConcurrentHashMap<String,ArtworkSource>()
    private val clients=java.util.concurrent.Semaphore(2)
    private var socket:ServerSocket?=null
    private var acceptThread:Thread?=null
    val port:Int get()=socket?.localPort ?: 0
    fun start() {
        socket=ServerSocket(0,8,InetAddress.getByName("0.0.0.0")).also { it.soTimeout=1000 }
        running.set(true)
        acceptThread=Thread { while(running.get()) try { val client=socket!!.accept(); if(clients.tryAcquire()) Thread { try { serve(client) } finally { clients.release() } }.apply { isDaemon=true;start() } else client.close() } catch (_:Exception) { if(!running.get()) break } }.apply { name="AfterHours-audio";isDaemon=true;start() }
    }
    fun share(track:TrackEntity,advertisedHost:String):String {
        require(track.offline && track.localUri.isNotBlank()) { "Only music available on this device can be shared." }
        require(isLocalAddress(advertisedHost)) { "The selected audio address is not a local Wi-Fi address." }
        val id=ByteArray(24).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        tracks[id]=track
        return "http://$advertisedHost:$port/audio/$id"
    }
    fun shareArtwork(rawUri:String,advertisedHost:String):String {
        val uri=Uri.parse(rawUri)
        require(isLocalAddress(advertisedHost)) { "The selected artwork address is not a local Wi-Fi address." }
        val assetPath=uri.path?.removePrefix("/android_asset/")?.takeIf { uri.scheme=="file" && uri.path?.startsWith("/android_asset/")==true }
        require(uri.scheme in listOf("file","content") && (assetPath==null || assetPath.matches(Regex("artwork/[A-Za-z0-9_.-]{1,120}")))) { "Artwork is not stored on this device" }
        val id=ByteArray(24).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        artworkUris[id]=ArtworkSource(uri.takeUnless { assetPath!=null },assetPath)
        return "http://$advertisedHost:$port/art/$id"
    }
    private fun isLocalAddress(host:String)=runCatching { InetAddress.getByName(host).let { it is Inet4Address && (it.isSiteLocalAddress || it.isLinkLocalAddress) } }.getOrDefault(false)
    private fun serve(client:Socket) {
        client.use { connection ->
            runCatching {
                connection.soTimeout=7000
                val reader=connection.getInputStream().bufferedReader(Charsets.US_ASCII)
                val request=reader.readLine()?.split(' ') ?: return
                if(request.size<2 || request[0]!="GET") return
                val headers=mutableMapOf<String,String>()
                while(true) { val line=reader.readLine() ?: break; if(line.isEmpty()) break; val colon=line.indexOf(':');if(colon>0) headers[line.substring(0,colon).trim().lowercase()]=line.substring(colon+1).trim() }
                val artMatch=Regex("/art/([A-Fa-f0-9]{48})").matchEntire(request[1])
                if(artMatch!=null) {
                    val source=artworkUris[artMatch.groupValues[1]] ?: return response(connection,404,"Not Found",emptyMap(),ByteArray(0))
                    val bytes=(source.assetPath?.let { context.assets.open(it) } ?: source.uri?.let { context.contentResolver.openInputStream(it) })?.use { input ->
                        val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(32*1024);var total=0
                        while(total<=8*1024*1024) { val n=input.read(buffer,0,minOf(buffer.size,8*1024*1024+1-total));if(n<0) break;out.write(buffer,0,n);total+=n }
                        out.toByteArray()
                    } ?: return response(connection,404,"Not Found",emptyMap(),ByteArray(0))
                    if(bytes.size>8*1024*1024) return response(connection,413,"Too Large",emptyMap(),ByteArray(0))
                    val mime=source.uri?.let { context.contentResolver.getType(it) }
                        ?: if(source.assetPath?.endsWith(".png",true)==true) "image/png" else "image/jpeg"
                    val out=connection.getOutputStream();out.write("HTTP/1.1 200 OK\r\nContent-Type: $mime\r\nContent-Length: ${bytes.size}\r\nCache-Control: private, max-age=3600\r\nConnection: close\r\n\r\n".toByteArray());out.write(bytes);return
                }
                val match=Regex("/audio/([A-Fa-f0-9]{48})").matchEntire(request[1]) ?: return
                val track=tracks[match.groupValues[1]] ?: return response(connection,404,"Not Found",emptyMap(),ByteArray(0))
                val uri=Uri.parse(track.localUri)
                val fd=context.contentResolver.openFileDescriptor(uri,"r") ?: return response(connection,404,"Not Found",emptyMap(),ByteArray(0))
                fd.use {
                    val size=fd.statSize
                    if(size<=0) return response(connection,416,"Range Not Satisfiable",mapOf("Content-Range" to "bytes */0"),ByteArray(0))
                    val range=headers["range"]?.let { raw->Regex("bytes=(\\d+)-(\\d*)").matchEntire(raw)?.let { m->m.groupValues[1].toLongOrNull()?.let { start->start to (m.groupValues[2].toLongOrNull() ?: size-1) } } }
                    val start=range?.first ?: 0L;val end=(range?.second ?: (size-1)).coerceAtMost(size-1)
                    if(start>=size || start>end) return response(connection,416,"Range Not Satisfiable",mapOf("Content-Range" to "bytes */$size"),ByteArray(0))
                    val length=end-start+1
                    val mime=track.mimeType.takeIf { it.contains('/') } ?: context.contentResolver.getType(uri) ?: when(uri.lastPathSegment?.substringAfterLast('.',"")?.lowercase()) {
                        "mp3"->"audio/mpeg";"m4a","mp4"->"audio/mp4";"aac"->"audio/aac";"wav"->"audio/wav"
                        "flac"->"audio/flac";"ogg","opus"->"audio/ogg";"webm"->"audio/webm";else->"application/octet-stream"
                    }
                    val headersOut=mutableMapOf("Content-Type" to mime,"Accept-Ranges" to "bytes","Content-Length" to length.toString())
                    if(range!=null) headersOut["Content-Range"]="bytes $start-$end/$size"
                    val out=connection.getOutputStream();out.write("HTTP/1.1 ${if(range!=null) "206 Partial Content" else "200 OK"}\r\n".toByteArray())
                    (headersOut+mapOf("Connection" to "close","Cache-Control" to "no-store")).forEach { (k,v)->out.write("$k: $v\r\n".toByteArray()) };out.write("\r\n".toByteArray())
                    FileInputStream(fd.fileDescriptor).use { input ->
                        input.channel.position(start)
                        val buffer=ByteArray(48*1024);var remaining=length
                        while(remaining>0) { val n=input.read(buffer,0,minOf(buffer.size.toLong(),remaining).toInt());if(n<0) break;out.write(buffer,0,n);remaining-=n }
                    }
                }
            }
        }
    }
    private fun response(socket:Socket,code:Int,status:String,headers:Map<String,String>,body:ByteArray) {
        val out=socket.getOutputStream();out.write("HTTP/1.1 $code $status\r\nContent-Length: ${body.size}\r\nConnection: close\r\n".toByteArray())
        headers.forEach { (k,v)->out.write("$k: $v\r\n".toByteArray()) };out.write("\r\n".toByteArray());out.write(body)
    }
    override fun close() { running.set(false);runCatching { socket?.close() };tracks.clear();artworkUris.clear();acceptThread?.join(500) }
}

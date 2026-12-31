package app.afterhours.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.afterhours.data.TrackEntity
import app.afterhours.party.PartyRoom
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@Composable fun PartyScreen(vm:AppViewModel,library:List<TrackEntity>) {
    val state by vm.party.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val context=LocalContext.current
    var joinLink by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var roomId by remember { mutableStateOf("") }
    var roomName by remember { mutableStateOf("AfterHours room") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp)) {
        Eyebrow("OFFLINE LISTENING")
        Text("Party Mode",style=MaterialTheme.typography.headlineLarge)
        Text("Two phones, one shared queue, two independent audio outputs.",Modifier.padding(top=6.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        SectionTitle("Room status",state.status)
        state.error.takeIf { it.isNotBlank() }?.let { Hint(it,Icons.Rounded.ErrorOutline) }
        if(state.roomId.isBlank()) {
            OutlinedTextField(roomName,{ roomName=it.take(48) },label={ Text("Room name") },singleLine=true,modifier=Modifier.fillMaxWidth())
            Button(onClick={ vm.partyCreate(roomName) },modifier=Modifier.fillMaxWidth().padding(top=8.dp)) {
                Icon(Icons.Rounded.AddLink,null);Text("Create Room",Modifier.padding(start=8.dp))
            }
            Text("Keep AfterHours open while the room is waiting. Playback continues in the media service once a shared song starts.",Modifier.padding(top=8.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick=vm::partyDiscover,modifier=Modifier.fillMaxWidth()) { Icon(Icons.Rounded.WifiFind,null);Text("Find Available Rooms",Modifier.padding(start=8.dp)) }
            if(state.rooms.isNotEmpty()) {
                SectionTitle("Available rooms")
                state.rooms.forEach { room -> RoomRow(room) { vm.partyJoin(room.host,room.port,room.token,room.roomId) } }
            }
            SectionTitle("Join with a QR link")
            OutlinedTextField(joinLink,{ joinLink=it.take(600) },label={ Text("Paste an AfterHours pairing link") },singleLine=true,modifier=Modifier.fillMaxWidth())
            Button(onClick={ vm.partyJoin(joinLink) },enabled=joinLink.startsWith("afterhours://party"),modifier=Modifier.fillMaxWidth()) { Text("Join Room") }
            Text("Scan the host’s QR code with your phone camera. If scanning is unavailable, paste its link above or enter the local IP details below.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            SectionTitle("Manual IP fallback")
            OutlinedTextField(host,{ host=it.take(80) },label={ Text("Host IP (for example 192.168.1.20)") },singleLine=true,modifier=Modifier.fillMaxWidth())
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(port,{ port=it.filter(Char::isDigit).take(5) },label={ Text("Port") },singleLine=true,modifier=Modifier.weight(.7f))
                OutlinedTextField(roomId,{ roomId=it.take(24) },label={ Text("Room ID") },singleLine=true,modifier=Modifier.weight(1f))
            }
            OutlinedTextField(token,{ token=it.filter { c->c.isDigit() || c.lowercaseChar() in 'a'..'f' }.take(80) },label={ Text("Temporary pairing token") },singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedButton(onClick={ vm.partyJoin(host,port.toIntOrNull() ?: 0,token,roomId) },enabled=host.isNotBlank() && port.toIntOrNull()!=null && token.isNotBlank() && roomId.isNotBlank(),modifier=Modifier.fillMaxWidth()) { Text("Join by IP") }
            OutlinedButton(onClick={ runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } },modifier=Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Wifi,null);Text("Wi-Fi and hotspot settings",Modifier.padding(start=8.dp))
            }
            Text("If there’s no shared Wi-Fi, enable a hotspot manually in Android Settings, then connect the other phone. AfterHours does not silently turn on a system hotspot. mDNS discovery may be blocked by some hotspots; use the QR or IP fallback.",Modifier.padding(top=8.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick=vm::partyLeave,modifier=Modifier.weight(1f)) { Icon(Icons.Rounded.ExitToApp,null);Text("Leave Room") }
            }
            if(state.isHost) {
                SectionTitle("Pair another phone","Room ID ${state.roomId} • ${state.address}:${state.controlPort}")
                state.pairingUri.takeIf { it.isNotBlank() }?.let { link ->
                    QrCode(link,Modifier.align(Alignment.CenterHorizontally).padding(vertical=8.dp))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
                        TextButton(onClick={
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("AfterHours room",link))
                        }) { Icon(Icons.Rounded.ContentCopy,null);Text("Copy pairing link",Modifier.padding(start=6.dp)) }
                        TextButton(onClick={
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,link),"Share room link"))
                        }) { Icon(Icons.Rounded.Share,null);Text("Share link",Modifier.padding(start=6.dp)) }
                    }
                    Text("This temporary pairing link expires in about an hour. Anyone who can join this Wi-Fi and has the link can enter the room.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            SectionTitle("Connected participants")
            state.participants.forEach { Text("• $it",Modifier.padding(vertical=3.dp),style=MaterialTheme.typography.bodyMedium) }
            if(!state.isHost && state.status in setOf("Reconnecting","Disconnected") && state.queue.getOrNull(state.currentIndex)?.ownerId!=state.selfId)
                Hint("The current song is served by the disconnected phone. Playback will resume when the room reconnects and that phone is reachable again.",Icons.Rounded.CloudOff)
            if(!state.isHost) Text("Clock estimate: ${state.roundTripMs} ms round trip · ${state.clockOffsetMs} ms offset",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            SectionTitle("Party player",state.queue.getOrNull(state.currentIndex)?.let { "${it.title} • ${it.artist}" } ?: "Add an offline song to begin")
            var seeking by remember(state.roomId) { mutableStateOf(false) }
            var seekFraction by remember(state.roomId) { mutableFloatStateOf(0f) }
            LaunchedEffect(playback.position,playback.duration,seeking) { if(!seeking && playback.duration>0) seekFraction=(playback.position.toFloat()/playback.duration).coerceIn(0f,1f) }
            Slider(value=seekFraction,onValueChange={ seeking=true;seekFraction=it },onValueChangeFinished={ if(playback.duration>0) vm.partySeek((seekFraction*playback.duration).toLong());seeking=false },enabled=state.queue.isNotEmpty())
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=vm::partyPrevious,enabled=state.currentIndex>0) { Icon(Icons.Rounded.SkipPrevious,"Previous shared song") }
                FilledIconButton(onClick=if(state.playing) vm::partyPause else vm::partyPlay,enabled=state.queue.isNotEmpty()) { Icon(if(state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(state.playing) "Pause shared playback" else "Play shared queue") }
                IconButton(onClick=vm::partyNext,enabled=state.currentIndex<state.queue.lastIndex) { Icon(Icons.Rounded.SkipNext,"Next shared song") }
            }
            Text("Your phone volume stays independent. A positive output-latency correction advances this device’s player position to compensate for slower Bluetooth audio.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            var offset by remember(state.roomId) { mutableFloatStateOf(vm.settings.value.partySyncOffsetMs.toFloat()) }
            Text("Audio output offset • ${offset.toInt()} ms",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodyMedium)
            Slider(value=offset,onValueChange={ offset=it },valueRange=-500f..500f,onValueChangeFinished={ vm.set("partySyncOffsetMs",offset.toLong()) })
            SectionTitle("Shared queue","Tracks are streamed from the participant who added them.")
            state.queue.forEachIndexed { index,item ->
                Row(Modifier.fillMaxWidth().background(if(index==state.currentIndex) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent).padding(horizontal=8.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.title,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyLarge)
                        Text("${item.artist} · from ${item.ownerName}",maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick={ vm.partyMove(index,(index-1).coerceAtLeast(0)) },enabled=index>0) { Icon(Icons.Rounded.KeyboardArrowUp,"Move up") }
                    IconButton(onClick={ vm.partyMove(index,(index+1).coerceAtMost(state.queue.lastIndex)) },enabled=index<state.queue.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown,"Move down") }
                    IconButton(onClick={ vm.partyRemove(index) }) { Icon(Icons.Rounded.Close,"Remove from shared queue") }
                }
            }
            SectionTitle("Add music from this phone","Only downloaded/imported files in your app library are shared.")
            val local=library.filter { it.offline }.take(100)
            if(local.isEmpty()) Text("Import a local audio file in Library before adding it to the room.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            local.forEach { track ->
                Row(Modifier.fillMaxWidth().padding(vertical=3.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(track.title,maxLines=1,overflow=TextOverflow.Ellipsis);Text(track.artist,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                    TextButton(onClick={ vm.partyAdd(track) }) { Icon(Icons.Rounded.Add,null);Text("Add") }
                }
            }
        }
    }
}

@Composable private fun RoomRow(room:PartyRoom,onJoin:()->Unit) {
    OutlinedButton(onClick=onJoin,modifier=Modifier.fillMaxWidth().padding(vertical=3.dp)) {
        Column(Modifier.weight(1f),horizontalAlignment=Alignment.Start) {
            Text(room.name,maxLines=1,overflow=TextOverflow.Ellipsis)
            Text("${room.host} • room ${room.roomId}",style=MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.Rounded.Link,"Join room")
    }
}

@Composable private fun QrCode(value:String,modifier:Modifier=Modifier) {
    val bitmap=remember(value) { runCatching {
        val matrix=QRCodeWriter().encode(value,BarcodeFormat.QR_CODE,320,320)
        Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888).also { image ->
            for(y in 0 until 320) for(x in 0 until 320) image.setPixel(x,y,if(matrix[x,y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }.getOrNull() }
    if(bitmap!=null) androidx.compose.foundation.Image(bitmap.asImageBitmap(),contentDescription="Scan this temporary AfterHours room pairing QR code",modifier=modifier.size(240.dp))
}

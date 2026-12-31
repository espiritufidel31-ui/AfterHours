package app.afterhours.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import app.afterhours.data.TrackEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun NowPlayingScreen(vm:AppViewModel,onClose:()->Unit,onSkater:()->Unit,onMore:(TrackEntity)->Unit,onImportLyrics:(TrackEntity)->Unit) {
    val p by vm.playback.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val partyCurrent by vm.partyCurrentTrack.collectAsStateWithLifecycle()
    val output by vm.output.collectAsStateWithLifecycle()
    val achievement by vm.achievementEvent.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val lyrics by vm.lyrics.collectAsStateWithLifecycle()
    val lyricsLoading by vm.lyricsLoading.collectAsStateWithLifecycle()
    val activeLyric by vm.activeLyricIndex.collectAsStateWithLifecycle()
    val audioSessionId by vm.visualizerAudioSession.collectAsStateWithLifecycle()
    val current=library.firstOrNull { it.id==p.id } ?: partyCurrent?.takeIf { it.id==p.id }
    val context=LocalContext.current
    var queue by rememberSaveable { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    var lyricsShown by rememberSaveable { mutableStateOf(false) }
    var visualizerShown by rememberSaveable { mutableStateOf(false) }
    var drag by remember(p.id) { mutableStateOf<Float?>(null) }
    val v=LocalVisual.current
    var albumColor by remember(p.id) { mutableStateOf(v.accent) }
    val ivory=v.theme=="Minimalist Ivory"
    LaunchedEffect(current?.id) { vm.lyrics.value=null; current?.let(vm::loadLyrics) }
    val lyricPosition by produceState(initialValue=p.position,key1=p.id,key2=lyricsShown) {
        var sampled=vm.playback.value.position
        var observedAt=android.os.SystemClock.elapsedRealtime()
        while(lyricsShown) {
            val state=vm.playback.value
            val now=android.os.SystemClock.elapsedRealtime()
            if(state.position!=sampled || !state.playing) { sampled=state.position; observedAt=now }
            value=if(state.playing) sampled+(now-observedAt) else sampled
            kotlinx.coroutines.delay(33L)
        }
    }
    Box(Modifier.fillMaxSize().background(v.background)) {
        // Art-derived atmosphere, subtle enough to preserve contrast in every existing theme.
        Box(Modifier.fillMaxWidth().fillMaxHeight(.70f).background(Brush.verticalGradient(listOf(
            albumColor.copy(alpha=if(ivory) .17f else .36f),
            albumColor.copy(alpha=if(ivory) .06f else .12f),Color.Transparent
        ))))
        Atmosphere(p.id)
        if(!lyricsShown) Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal=24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(top=8.dp),verticalAlignment=Alignment.CenterVertically) {
                ActionIcon(Icons.Rounded.KeyboardArrowDown,"Close now playing",onClose)
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("NOW PLAYING",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurface,fontWeight=FontWeight.SemiBold,letterSpacing=1.sp)
                    Text(when { current?.source=="PARTY" -> "In your party"; current?.offline==true -> "From your downloads"; else -> "From your listening queue" },style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(current?.source!="PARTY") ActionIcon(Icons.Rounded.MoreHoriz,"Song options",{ if(current!=null) onMore(current) }) else Spacer(Modifier.size(48.dp))
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth().padding(bottom=9.dp),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={ lyricsShown=true },enabled=current!=null) {
                    Icon(Icons.Rounded.Mic,null,Modifier.size(18.dp))
                    Text("Lyrics",Modifier.padding(start=7.dp))
                }
                ActionIcon(if(visualizerShown) Icons.Rounded.GraphicEq else Icons.Rounded.Equalizer,
                    if(visualizerShown) "Show album artwork" else "Show visualizer",
                    { visualizerShown=!visualizerShown },enabled=current!=null)
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical=6.dp),contentAlignment=Alignment.Center) {
                val size=minOf(maxWidth,360.dp)
                if(visualizerShown) {
                    Surface(Modifier.size(size),shape=MaterialTheme.shapes.large,color=v.surface) {
                        Column(Modifier.fillMaxSize().padding(14.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceAround) {
                            Text("NEXTGEN / ${settings.visualizerMode.uppercase()}",style=MaterialTheme.typography.labelSmall,color=v.accent)
                            NextGenVisualizerPanel(audioSessionId,p.playing,settings.visualizerMode,settings.theme,Modifier.fillMaxWidth().height(225.dp))
                            Text("Music-reactive spectrum",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else AnimatedContent(targetState=Triple(p.id,p.artwork,p.title),modifier=Modifier.shadow(22.dp,RoundedCornerShape(22.dp),ambientColor=Color.Black.copy(alpha=.4f),spotColor=Color.Black.copy(alpha=.45f)),label="Artwork",transitionSpec={ if(v.motion) fadeIn() togetherWith fadeOut() else EnterTransition.None togetherWith ExitTransition.None }) { frame ->
                    Art(frame.second,frame.third,Modifier.size(size),large=true,trackId=frame.first,colorize=true,onColor={ if(frame.first==p.id) albumColor=it })
                }
            }
            Row(Modifier.fillMaxWidth().padding(top=28.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { GlitchText(p.title.ifBlank { "Choose a song" },style=MaterialTheme.typography.headlineMedium); Text(p.artist,style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=5.dp)) }
                ActionIcon(if(current?.liked==true) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,"Like song",vm::likeCurrent,active=current?.liked==true,enabled=current?.source!="PARTY")
            }
            Slider(value=drag ?: if(p.duration>0) (p.position.toFloat()/p.duration).coerceIn(0f,1f) else 0f,onValueChange={ drag=it },onValueChangeFinished={ drag?.let { vm.seek((it*p.duration).toLong()) }; drag=null },enabled=p.duration>0,modifier=Modifier.fillMaxWidth().padding(top=11.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Text(clock(drag?.times(p.duration)?.toLong() ?: p.position),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if(p.buffering) "Buffering…" else clock(p.duration),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().padding(top=10.dp,bottom=24.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                ActionIcon(Icons.Rounded.Shuffle,"Shuffle",vm::shuffle,active=p.shuffle)
                ActionIcon(Icons.Rounded.SkipPrevious,"Previous song",vm::previous,Modifier.size(56.dp),enabled=p.index>0 || p.shuffle || p.repeat!=0)
                FilledIconButton(onClick=vm::toggle,modifier=Modifier.size(80.dp),shape=CircleShape) {
                    if(p.buffering) CircularProgressIndicator(Modifier.size(30.dp),strokeWidth=2.dp,color=MaterialTheme.colorScheme.onPrimary) else Icon(if(p.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(p.playing) "Pause" else "Play",Modifier.size(40.dp))
                }
                ActionIcon(Icons.Rounded.SkipNext,"Next song",vm::next,Modifier.size(56.dp),enabled=p.index<p.queue.lastIndex || p.shuffle || p.repeat!=0)
                ActionIcon(if(p.repeat==Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,"Repeat ${when(p.repeat) { 1->"one"; 2->"all"; else->"off" }}",vm::repeat,active=p.repeat!=0)
            }
            if(settings.smartAutoplay && current?.source!="PARTY") {
                val upcoming=p.queue.getOrNull(p.index+1)
                Surface(onClick={ queue=true },shape=MaterialTheme.shapes.medium,
                    color=v.surface.copy(alpha=.55f),
                    modifier=Modifier.fillMaxWidth().padding(bottom=12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome,"SmartPlay",tint=v.accent,modifier=Modifier.size(25.dp))
                        Column(Modifier.weight(1f).padding(start=12.dp)) {
                            Text("SMARTPLAY  /  ON YOUR FREQUENCY",style=MaterialTheme.typography.labelSmall,color=v.accent,letterSpacing=.8.sp)
                            Text(when {
                                upcoming?.smartReason?.isNotBlank()==true -> "Up next: ${upcoming.title}"
                                upcoming!=null -> "Your queued songs play first"
                                else -> "Only connected songs. No random fillers."
                            },style=MaterialTheme.typography.bodyMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
                            if(upcoming?.smartReason?.isNotBlank()==true)
                                Text(upcoming.smartReason,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.ChevronRight,null,tint=v.second)
                    }
                }
            }
            p.error?.let { message -> Hint(message,Icons.Rounded.ErrorOutline); TextButton(onClick=vm::toggle) { Text("Retry playback") } }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                ActionIcon(Icons.Rounded.Timer,"Sleep timer",{ timer=true })
                ActionIcon(Icons.Rounded.Skateboarding,"Skater Mode",onSkater)
                ActionIcon(Icons.Rounded.PlaylistAdd,"Add to playlist",{ if(current!=null && current.source!="PARTY") onMore(current) },enabled=current?.source!="PARTY")
                ActionIcon(Icons.Rounded.QueueMusic,"Playback queue",{ queue=true })
            }
            TextButton(onClick={ context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) },modifier=Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Speaker,null,Modifier.size(15.dp),tint=v.second)
                Text(output,Modifier.padding(start=8.dp),style=MaterialTheme.typography.labelMedium,color=v.second,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            if(current!=null && current.source!="LOCAL") Text("${current.license} • ${current.artist}",Modifier.padding(bottom=22.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
        }
        if(lyricsShown) ImmersiveLyrics(
            vm=vm, track=current, title=p.title, artist=p.artist, artwork=p.artwork, trackId=p.id,
            positionMs=lyricPosition, durationMs=p.duration, playing=p.playing, buffering=p.buffering,
            canPrevious=p.index>0 || p.shuffle || p.repeat!=0,
            canNext=p.index<p.queue.lastIndex || p.shuffle || p.repeat!=0,
            lyrics=lyrics, loading=lyricsLoading, activeIndex=activeLyric,
            offsetMs=settings.lyricsOffsetMs, albumColor=albumColor,
            onBack={ lyricsShown=false }, onImport=onImportLyrics
        )
        AnimatedVisibility(visible=achievement!=null && settings.effects,enter=if(v.motion) slideInVertically { -it }+fadeIn() else EnterTransition.None,exit=if(v.motion) fadeOut() else ExitTransition.None,modifier=Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp)) {
            achievement?.let { AchievementBanner(it) }
        }
        CyberpunkGlitchOverlay(enabled=!lyricsShown)
    }
    if(queue) ModalBottomSheet(onDismissRequest={ queue=false }) {
        Column(Modifier.fillMaxWidth().padding(horizontal=22.dp)) {
            SectionTitle("Your listening queue","${p.queue.size} tracks • manual picks before SmartPlay")
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=520.dp),contentPadding=PaddingValues(bottom=28.dp)) {
                itemsIndexed(p.queue,key={ i,t->"$i:${t.id}" }) { i,t ->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { vm.queueJump(i) }.padding(vertical=16.dp)) {
                            Text(t.title,color=if(i==p.index) v.accent else MaterialTheme.colorScheme.onSurface,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text(t.artist,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1)
                            if(t.smartReason.isNotBlank()) Text("✦ SmartPlay • ${t.smartReason}",style=MaterialTheme.typography.labelSmall,color=v.accent,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                        ActionIcon(Icons.Rounded.KeyboardArrowUp,"Move ${t.title} up",{ vm.queueMove(i,i-1) },enabled=i>0)
                        ActionIcon(Icons.Rounded.Close,"Remove ${t.title} from queue",{ vm.queueRemove(i) })
                    }
                }
            }
        }
    }
    if(timer) AlertDialog(onDismissRequest={ timer=false },title={ Text("Let the night end softly.") },text={ Column { listOf(15,30,45,60,90,120).forEach { m->TextButton(onClick={ vm.sleep(m); timer=false },modifier=Modifier.fillMaxWidth()) { Text("Pause in $m minutes") } } } },confirmButton={ TextButton(onClick={ vm.sleep(0); timer=false }) { Text("Cancel timer") } },dismissButton={ TextButton(onClick={ timer=false }) { Text("Close") } })
}

@Composable fun SkaterScreen(vm:AppViewModel,onClose:()->Unit) {
    val p by vm.playback.collectAsStateWithLifecycle()
    val v=LocalVisual.current
    Column(Modifier.fillMaxSize().background(v.background).systemBarsPadding().padding(22.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) { Eyebrow("SKATER MODE / LESS TO THINK ABOUT"); Spacer(Modifier.weight(1f)); ActionIcon(Icons.Rounded.Close,"Close Skater Mode",onClose) }
        Column(horizontalAlignment=Alignment.CenterHorizontally) {
            Art(p.artwork,p.title,Modifier.size(140.dp),large=true,trackId=p.id)
            Text(p.title.ifBlank { "Pick a song in your library" },Modifier.padding(top=22.dp),style=MaterialTheme.typography.headlineMedium,textAlign=TextAlign.Center,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text(p.artist,Modifier.padding(top=8.dp),color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center)
        }
        FilledIconButton(onClick=vm::toggle,enabled=p.id.isNotEmpty(),modifier=Modifier.size(158.dp),shape=CircleShape) { Icon(if(p.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(p.playing) "Pause music" else "Play music",Modifier.size(84.dp)) }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
            FilledTonalIconButton(onClick=vm::previous,modifier=Modifier.size(92.dp),enabled=p.index>0 || p.shuffle || p.repeat!=0) { Icon(Icons.Rounded.SkipPrevious,"Previous song",Modifier.size(42.dp)) }
            FilledTonalIconButton(onClick=vm::next,modifier=Modifier.size(92.dp),enabled=p.index<p.queue.lastIndex || p.shuffle || p.repeat!=0) { Icon(Icons.Rounded.SkipNext,"Next song",Modifier.size(42.dp)) }
        }
        Text("${clock(p.position)} / ${clock(p.duration)}",style=MaterialTheme.typography.labelLarge,color=v.accent,modifier=Modifier.padding(bottom=16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun TrackActions(vm:AppViewModel,track:TrackEntity,onDismiss:()->Unit,onBrowse:(String,String)->Unit,onExport:(TrackEntity)->Unit) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val selected by vm.selectedPlaylist.collectAsStateWithLifecycle()
    var mode by remember(track.id) { mutableStateOf("options") }
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var playlistName by remember { mutableStateOf("") }
    val uri=LocalUriHandler.current
    fun open(url:String) { runCatching { uri.openUri(url) }.onFailure { vm.messages.tryEmit("No application could open this link") } }
    ModalBottomSheet(onDismissRequest=onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start=22.dp,end=22.dp,bottom=30.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Art(track.artwork,track.title,Modifier.size(72.dp),trackId=track.id)
                Column(Modifier.weight(1f).padding(start=16.dp)) { Text(track.title,style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis); Text(track.artist,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,maxLines=2) }
            }
            HorizontalDivider(Modifier.padding(vertical=16.dp))
            when(mode) {
                "playlist" -> {
                    SectionTitle("Add to playlist")
                    playlists.forEach { p-> TextButton(onClick={ vm.addToPlaylist(track,p.id); onDismiss() },modifier=Modifier.fillMaxWidth()) { Icon(Icons.Rounded.QueueMusic,null); Text(p.name,Modifier.weight(1f).padding(start=12.dp),textAlign=TextAlign.Start) } }
                    if(playlists.isEmpty()) Text("Create a playlist first, then tap it here.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(playlistName,{ playlistName=it },label={ Text("New playlist name") },singleLine=true,modifier=Modifier.fillMaxWidth())
                    TextButton(onClick={ vm.newPlaylist(playlistName); playlistName="" },enabled=playlistName.isNotBlank()) { Text("Create playlist") }
                    TextButton(onClick={ mode="options" }) { Text("Back") }
                }
                "edit" -> {
                    SectionTitle("Edit library metadata","Changes stay in AfterHours. Original file tags are preserved.")
                    OutlinedTextField(title,{ title=it },label={ Text("Title") },modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(artist,{ artist=it },label={ Text("Artist") },modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                    OutlinedTextField(album,{ album=it },label={ Text("Album") },modifier=Modifier.fillMaxWidth().padding(top=8.dp))
                    Button(onClick={ vm.editMetadata(track,title,artist,album); onDismiss() },enabled=title.isNotBlank(),modifier=Modifier.fillMaxWidth().padding(top=16.dp)) { Text("Save metadata") }
                }
                "remove" -> {
                    SectionTitle("Remove this offline copy?")
                    Text("Only the private AfterHours copy will be removed. Your original file and listening history are kept. A provider recording can be downloaded again if permission remains available.",color=MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick={ vm.removeOffline(track); onDismiss() }) { Text("Remove offline copy",color=MaterialTheme.colorScheme.error) }
                    TextButton(onClick={ mode="options" }) { Text("Keep it") }
                }
                else -> {
                    @Composable fun Item(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,action:()->Unit) {
                        TextButton(onClick=action,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Icon(icon,null,Modifier.size(21.dp)); Text(label,Modifier.weight(1f).padding(start=16.dp),textAlign=TextAlign.Start,color=MaterialTheme.colorScheme.onSurface) }
                    }
                    if(track.playable) Item("Play",Icons.Rounded.PlayArrow) { vm.play(track); onDismiss() }
                    Item(if(track.liked) "Remove from liked songs" else "Like this song",if(track.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) { vm.like(track); onDismiss() }
                    if(!track.inLibrary) Item("Save to library",Icons.Rounded.LibraryAdd) { vm.save(track); onDismiss() }
                    Item("Add to playlist",Icons.Rounded.PlaylistAdd) { mode="playlist" }
                    if(track.playable) Item("Add to queue",Icons.Rounded.QueueMusic) { vm.enqueue(track); onDismiss() }
                    if(track.source=="COMMONS" && app.afterhours.data.SourcePolicy.canSave(track) && !track.offline) Item("Keep offline / Download",Icons.Rounded.DownloadForOffline) { vm.download(track); onDismiss() }
                    if(track.offline && app.afterhours.data.SourcePolicy.canSave(track)) Item("Save audio file…",Icons.Rounded.SaveAlt) { onExport(track) }
                    Item("More from ${track.artist.take(30)}",Icons.Rounded.Person) { vm.save(track); onBrowse("artist",track.artist) }
                    if(track.album.isNotBlank()) Item("View album",Icons.Rounded.Album) { vm.save(track); onBrowse("album",track.album) }
                    if(selected!=null) Item("Remove from current playlist",Icons.Rounded.PlaylistRemove) { vm.removeFromPlaylist(track,selected!!); onDismiss() }
                    if(track.inLibrary) Item("Edit library metadata",Icons.Rounded.Edit) { mode="edit" }
                    if(track.sourceUrl.isNotBlank()) Item("Open ${track.source.lowercase()} source",Icons.Rounded.OpenInNew) { open(track.sourceUrl) }
                    if(!track.playable) Item("Find in Spotify",Icons.Rounded.Search) { open("https://open.spotify.com/search/"+android.net.Uri.encode("${track.title} ${track.artist}")) }
                    if(track.offline && track.source!="ORIGINAL") Item("Remove offline copy…",Icons.Rounded.DeleteOutline) { mode="remove" }
                    HorizontalDivider(Modifier.padding(vertical=10.dp))
                    Text("${track.source} • ${if(track.offline) "Available offline" else if(track.playable) "Online audio" else "Metadata only"}",style=MaterialTheme.typography.labelMedium,color=LocalVisual.current.accent)
                    Text("${track.license}\n${track.artist}",Modifier.padding(top=8.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(app.afterhours.data.SourcePolicy.capability(track).note,Modifier.padding(top=8.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(track.licenseUrl.isNotBlank()) TextButton(onClick={ open(track.licenseUrl) }) { Text("Read the recording license") }
                    if(track.source=="COMMONS") Text("Attribution and original source accompany this recording in your library and exported backup. Sharing or adapting the recording must follow its license.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

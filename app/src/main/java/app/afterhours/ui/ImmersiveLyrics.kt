package app.afterhours.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.media3.common.Player
import app.afterhours.data.TrackEntity
import app.afterhours.lyrics.LyricsDocument

/** A full-height lyrics experience. Timing/import actions only appear from the three-dot menu. */
@Composable
fun ImmersiveLyrics(
    vm: AppViewModel,
    track: TrackEntity?,
    title: String,
    artist: String,
    artwork: String,
    trackId: String,
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    buffering: Boolean,
    canPrevious: Boolean,
    canNext: Boolean,
    lyrics: LyricsDocument?,
    loading: Boolean,
    activeIndex: Int,
    offsetMs: Long,
    albumColor: Color,
    onBack: () -> Unit,
    onImport: (TrackEntity) -> Unit
) {
    val midnight = Color(0xFF100B13)
    val pale = Color(0xFFF7E5EB)
    val soft = Color(0xFFCAB4BE)
    val state = rememberLazyListState()
    var menu by remember { mutableStateOf(false) }
    val hasWords = lyrics?.lines?.any { !it.words.isNullOrEmpty() } == true
    LaunchedEffect(activeIndex, lyrics?.lines?.size) {
        if (activeIndex >= 0) state.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
    }
    Box(Modifier.fillMaxSize().background(midnight)) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(.78f)
            .background(Brush.verticalGradient(listOf(albumColor.copy(alpha=.47f), albumColor.copy(alpha=.14f), Color.Transparent))))
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start=16.dp, end=8.dp, top=8.dp), verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=onBack) { Icon(Icons.Rounded.KeyboardArrowDown, "Back to player",tint=pale) }
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("LYRICS",style=MaterialTheme.typography.labelMedium,fontWeight=FontWeight.Bold,letterSpacing=1.sp,color=pale)
                    Text(when { hasWords -> "Word-synced karaoke"; lyrics?.synchronized==true -> "Line-synced lyrics"; else -> "Now playing" },
                        style=MaterialTheme.typography.labelSmall,color=soft)
                }
                Box {
                    IconButton(onClick={ menu=true }) { Icon(Icons.Rounded.MoreHoriz,"Lyrics options",tint=pale) }
                    DropdownMenu(expanded=menu,onDismissRequest={ menu=false }) {
                        Text("LYRICS OPTIONS",Modifier.padding(horizontal=16.dp,vertical=8.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        DropdownMenuItem(text={ Text("Lyrics 100 ms earlier") },leadingIcon={ Icon(Icons.Rounded.Remove,null) },onClick={ vm.set("lyricsOffsetMs",(offsetMs+100L).coerceIn(-5000L,5000L));menu=false })
                        DropdownMenuItem(text={ Text("Lyrics 100 ms later") },leadingIcon={ Icon(Icons.Rounded.Add,null) },onClick={ vm.set("lyricsOffsetMs",(offsetMs-100L).coerceIn(-5000L,5000L));menu=false })
                        DropdownMenuItem(text={ Text("Reset timing ($offsetMs ms)") },onClick={ vm.set("lyricsOffsetMs",0L);menu=false })
                        HorizontalDivider()
                        DropdownMenuItem(text={ Text("Import lyrics file") },leadingIcon={ Icon(Icons.Rounded.FileOpen,null) },enabled=track!=null,onClick={ menu=false;track?.let(onImport) })
                        DropdownMenuItem(text={ Text("Retry lyrics lookup") },leadingIcon={ Icon(Icons.Rounded.Refresh,null) },enabled=track!=null,onClick={ menu=false;track?.let(vm::retryLyrics) })
                        lyrics?.let { doc -> DropdownMenuItem(text={ Text("Source: ${doc.source}") },enabled=false,onClick={}) }
                    }
                }
            }
            when {
                loading -> Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center) { CircularProgressIndicator() }
                lyrics==null -> Column(Modifier.weight(1f).fillMaxWidth().padding(26.dp),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally) {
                    Text("Lyrics unavailable",style=MaterialTheme.typography.headlineSmall,color=pale)
                    Text("Try the lyric options to import a file or retry online.",Modifier.padding(top=10.dp),style=MaterialTheme.typography.bodyMedium,color=soft)
                }
                else -> LazyColumn(state=state,modifier=Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(start=28.dp,end=28.dp,top=110.dp,bottom=120.dp),verticalArrangement=Arrangement.spacedBy(26.dp)) {
                    itemsIndexed(lyrics.lines) { index,line ->
                        Box(Modifier.fillMaxWidth().clickable(enabled=line.timeMs!=null) {
                            line.timeMs?.let { vm.seek((it-offsetMs).coerceAtLeast(0)) }
                        }) {
                            KaraokeLine(line,index==activeIndex,index<activeIndex,positionMs+offsetMs,fullscreen=true)
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent,midnight.copy(alpha=.95f),midnight))).padding(horizontal=22.dp,vertical=12.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Art(artwork,title,Modifier.size(52.dp),trackId=trackId)
                    Column(Modifier.weight(1f).padding(start=12.dp)) {
                        Text(title.ifBlank { "Now playing" },maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold,color=pale)
                        Text(artist,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=soft)
                    }
                    IconButton(onClick=vm::previous,enabled=canPrevious) {
                        Icon(Icons.Rounded.SkipPrevious,"Previous",tint=pale.copy(alpha=if(canPrevious) 1f else .28f))
                    }
                    FilledIconButton(onClick=vm::toggle,modifier=Modifier.size(52.dp),shape=CircleShape,
                        colors=IconButtonDefaults.filledIconButtonColors(containerColor=pale,contentColor=midnight)) {
                        if(buffering) CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp,color=midnight)
                        else Icon(if(playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(playing) "Pause" else "Play")
                    }
                    IconButton(onClick=vm::next,enabled=canNext) {
                        Icon(Icons.Rounded.SkipNext,"Next",tint=pale.copy(alpha=if(canNext) 1f else .28f))
                    }
                }
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress={ if(durationMs>0) (positionMs.toFloat()/durationMs).coerceIn(0f,1f) else 0f },
                    modifier=Modifier.fillMaxWidth().height(3.dp),color=pale,trackColor=Color.White.copy(alpha=.17f))
                Row(Modifier.fillMaxWidth().padding(top=5.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text(clock(positionMs),style=MaterialTheme.typography.labelSmall,color=soft)
                    Text(clock(durationMs),style=MaterialTheme.typography.labelSmall,color=soft)
                }
            }
        }
    }
}

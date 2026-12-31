package app.afterhours.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import app.afterhours.data.TrackEntity
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import kotlin.math.*
import app.afterhours.playback.CacheSnapshot
import android.graphics.drawable.BitmapDrawable

val LocalAudioCache=staticCompositionLocalOf { CacheSnapshot() }

@Composable fun SectionTitle(title:String,subtitle:String?=null,action:String?=null,onAction:()->Unit={}) {
    Row(Modifier.fillMaxWidth().padding(top=16.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
            if(subtitle!=null) Text(subtitle,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=4.dp)) }
        if(action!=null) TextButton(onClick=onAction) { Text(action) }
    }
}
@Composable fun Eyebrow(text:String) { Text(text.uppercase(),style=MaterialTheme.typography.labelSmall,color=LocalVisual.current.accent,modifier=Modifier.padding(bottom=10.dp)) }
@Composable fun GlitchText(text:String,style:TextStyle,modifier:Modifier=Modifier,maxLines:Int=2) {
    val v=LocalVisual.current
    val split=remember { Animatable(0f) }
    LaunchedEffect(text,v.theme,v.motion) { if(v.theme=="Cyberpunk" && v.motion) { split.snapTo(v.intensity); split.animateTo(0f,tween(380)) } else split.snapTo(0f) }
    Box(modifier) {
        if(split.value>0) {
            Text(text,Modifier.offset { IntOffset((-5*split.value).dp.roundToPx(),0) }.clearAndSetSemantics {},style=style,color=Color(0xFF6AABB8).copy(alpha=.5f*split.value),maxLines=maxLines,overflow=TextOverflow.Ellipsis)
            Text(text,Modifier.offset { IntOffset((5*split.value).dp.roundToPx(),split.value.dp.roundToPx()) }.clearAndSetSemantics {},style=style,color=Color(0xFFB65D79).copy(alpha=.5f*split.value),maxLines=maxLines,overflow=TextOverflow.Ellipsis)
        }
        Text(text,style=style,maxLines=maxLines,overflow=TextOverflow.Ellipsis)
    }
}
@Composable fun Hint(text:String,icon:ImageVector=Icons.Rounded.Info) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).padding(16.dp),verticalAlignment=Alignment.CenterVertically) {
        Icon(icon,null,Modifier.size(20.dp),tint=LocalVisual.current.accent)
        Text(text,Modifier.padding(start=12.dp).weight(1f),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable fun EmptyState(title:String,body:String,icon:ImageVector=Icons.Rounded.NightsStay,action:String?=null,onClick:()->Unit={}) {
    Column(Modifier.fillMaxWidth().padding(28.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Icon(icon,null,Modifier.size(42.dp),tint=LocalVisual.current.accent)
        Text(title,style=MaterialTheme.typography.titleLarge)
        Text(body,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=androidx.compose.ui.text.style.TextAlign.Center)
        if(action!=null) FilledTonalButton(onClick=onClick) { Text(action) }
    }
}
/** Picks a restrained tint from the actual downloaded cover; no extra network request. */
private fun coverTint(drawable:android.graphics.drawable.Drawable):Color? {
    val bitmap=(drawable as? BitmapDrawable)?.bitmap ?: return null
    if(bitmap.isRecycled || bitmap.width<1 || bitmap.height<1) return null
    var red=0L; var green=0L; var blue=0L; var total=0L
    // A few samples are cheap enough on the main thread and ignore near-white/black borders.
    for(y in 1..5) for(x in 1..5) {
        val pixel=bitmap.getPixel((bitmap.width*x/6).coerceAtMost(bitmap.width-1),(bitmap.height*y/6).coerceAtMost(bitmap.height-1))
        val r=android.graphics.Color.red(pixel); val g=android.graphics.Color.green(pixel); val b=android.graphics.Color.blue(pixel)
        val brightness=(r+g+b)/3
        if(brightness in 32..222) { red+=r; green+=g; blue+=b; total++ }
    }
    if(total==0L) return null
    return Color((red/total).toInt(),(green/total).toInt(),(blue/total).toInt())
}

@Composable fun Art(artwork:String,title:String,modifier:Modifier=Modifier,large:Boolean=false,trackId:String="",colorize:Boolean=false,onColor:(Color)->Unit={}) {
    val v=LocalVisual.current
    val allowOnline=LocalAllowOnlineArtwork.current
    val context=LocalContext.current
    val candidates=remember(artwork,trackId) { ArtworkSources.candidates(artwork,trackId) }
    var candidateIndex by remember(artwork,trackId) { mutableIntStateOf(0) }
    Box(modifier.clip(if(large) MaterialTheme.shapes.large else MaterialTheme.shapes.small).background(v.surface)) {
        Canvas(Modifier.matchParentSize()) {
            val hash=title.hashCode().toUInt().toLong(); val x=(hash%100)/100f
            drawRect(Brush.linearGradient(listOf(v.surface,v.accent.copy(alpha=.20f),v.surface),Offset(0f,size.height),Offset(size.width,0f)))
            drawCircle(v.accent.copy(alpha=.5f),size.minDimension*.28f,Offset(size.width*(.4f+x*.3f),size.height*.44f))
            drawCircle(v.surface,size.minDimension*.24f,Offset(size.width*(.48f+x*.3f),size.height*.36f))
            for(i in 0..8) drawLine(v.accent.copy(alpha=.16f),Offset(0f,size.height*(.62f+i*.045f)),Offset(size.width,size.height*(.48f+i*.045f)),1f)
        }
        val image=candidates.getOrNull(candidateIndex)
        if(image!=null && (allowOnline || !image.startsWith("https://"))) {
            val request=remember(image,large,colorize) { ImageRequest.Builder(context).data(image)
                .size(if(large) 1200 else 192,if(large) 1200 else 192)
                .allowHardware(!colorize)
                .apply { if(image.startsWith("http://")) addHeader("X-AfterHours-Party","1") }
                .crossfade(true).build() }
            AsyncImage(model=request,contentDescription="Cover for $title",modifier=Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop,
                onError={ if(candidateIndex<candidates.lastIndex) candidateIndex++ },
                onSuccess={ state ->
                    val drawable=state.result.drawable
                    if(drawable.intrinsicWidth < (if(large) 500 else 180) && candidateIndex<candidates.lastIndex) candidateIndex++
                    else if(colorize) coverTint(drawable)?.let(onColor)
                },
                colorFilter=if(v.monochrome && v.theme=="Tokyo Ghoul") ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null)
        }
    }
}
@Composable fun ActionIcon(icon:ImageVector,label:String,onClick:()->Unit,modifier:Modifier=Modifier,active:Boolean=false,enabled:Boolean=true) {
    IconButton(onClick=onClick,enabled=enabled,modifier=modifier.sizeIn(minWidth=48.dp,minHeight=48.dp)) { Icon(icon,label,tint=if(active) LocalVisual.current.accent else MaterialTheme.colorScheme.onSurface.copy(alpha=if(enabled) 1f else .35f)) }
}
@Composable fun TrackRow(track:TrackEntity,playingId:String,onPlay:()->Unit,onMore:()->Unit,modifier:Modifier=Modifier) {
    val v=LocalVisual.current
    val cached=LocalAudioCache.current.entries.filter { it.asset.trackId==track.id }
    val complete=cached.any { it.complete }
    Row(modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick=if(track.playable) onPlay else onMore).padding(vertical=if(v.compact) 5.dp else 9.dp),verticalAlignment=Alignment.CenterVertically) {
        Box { Art(track.artwork,track.title,Modifier.size(if(v.compact) 48.dp else 58.dp),trackId=track.id)
            if(track.id==playingId) Icon(Icons.Rounded.GraphicEq,"Current song",Modifier.align(Alignment.BottomEnd).background(v.background.copy(alpha=.85f),CircleShape).padding(4.dp).size(18.dp),tint=v.accent)
        }
        Column(Modifier.weight(1f).padding(start=12.dp)) {
            Text(track.title,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyLarge,fontWeight=if(track.id==playingId) FontWeight.Bold else FontWeight.Medium,color=if(track.id==playingId) v.accent else MaterialTheme.colorScheme.onSurface)
            Text(track.artist,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if(track.source in listOf("YOUTUBE","AUDIUS")) Text(track.versionLabel+if(track.uploaderVerified) " · verified channel" else " · uploader",maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,fontSize=9.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                if(track.offline || complete) Icon(Icons.Rounded.OfflinePin,"Available offline",Modifier.size(12.dp),tint=v.second)
                Text(if(track.offline) "ON DEVICE" else if(complete) "FULLY CACHED · OFFLINE READY" else if(cached.isNotEmpty()) "PARTIALLY CACHED" else if(!track.playable) "METADATA ONLY" else "${track.source} · ONLINE",style=MaterialTheme.typography.labelSmall,fontSize=9.sp,color=v.second)
                if(track.durationMs>0) Text("· ${clock(track.durationMs)}",style=MaterialTheme.typography.labelSmall,fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if(track.liked) Icon(Icons.Rounded.Favorite,"Liked",Modifier.size(14.dp).padding(end=2.dp),tint=v.accent)
        ActionIcon(Icons.Rounded.MoreHoriz,"Options for ${track.title}",onMore)
    }
}
@Composable fun StatTile(label:String,value:String,modifier:Modifier=Modifier,icon:ImageVector=Icons.Rounded.GraphicEq) {
    Column(modifier.clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Icon(icon,null,Modifier.size(20.dp),tint=LocalVisual.current.accent)
        Text(value,style=MaterialTheme.typography.headlineMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable fun MiniPlayer(p:PlaybackUi,onOpen:()->Unit,vm:AppViewModel) {
    val v=LocalVisual.current
    val miniShape=RoundedCornerShape(18.dp)
    Surface(color=v.surface,shadowElevation=10.dp,shape=miniShape,border=androidx.compose.foundation.BorderStroke(.5.dp,v.accent.copy(alpha=.18f)),modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=6.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(v.accent.copy(alpha=.08f),v.surface))).clickable(onClick=onOpen).padding(start=9.dp,top=8.dp,bottom=8.dp,end=3.dp),verticalAlignment=Alignment.CenterVertically) {
                Art(p.artwork,p.title,Modifier.size(51.dp),trackId=p.id)
                Column(Modifier.weight(1f).padding(horizontal=10.dp)) {
                    Text(p.title,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold)
                    Text(if(p.buffering) "Buffering…" else p.artist,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ActionIcon(if(p.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(p.playing) "Pause" else "Play",vm::toggle)
                ActionIcon(Icons.Rounded.SkipNext,"Next song",vm::next,enabled=p.index<p.queue.lastIndex || p.shuffle || p.repeat!=0)
            }
            LinearProgressIndicator(progress={ if(p.duration>0) (p.position.toFloat()/p.duration).coerceIn(0f,1f) else 0f },modifier=Modifier.fillMaxWidth().height(2.dp),trackColor=v.accent.copy(alpha=.10f),drawStopIndicator={})
        }
    }
}
fun clock(ms:Long):String { val s=ms.coerceAtLeast(0)/1000; return "%d:%02d".format(s/60,s%60) }
fun listeningTime(ms:Long):String { val m=ms/60_000; return if(m>=60) "${m/60}h ${m%60}m" else "${m}m" }
fun bytes(size:Long):String = if(size>=1024L*1024*1024) "%.2f GB".format(size.toDouble()/(1024*1024*1024)) else "%.1f MB".format(size.toDouble()/(1024*1024))

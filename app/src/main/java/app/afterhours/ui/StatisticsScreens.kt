package app.afterhours.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.afterhours.achievements.*
import app.afterhours.data.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

@Composable fun AchievementBanner(a:Achievement) {
    val v=LocalVisual.current
    Surface(color=v.surface,shape=MaterialTheme.shapes.medium,border=BorderStroke(1.dp,v.accent.copy(alpha=.5f)),shadowElevation=12.dp) {
        Box {
            if(v.theme!="Minimalist") Atmosphere(a.id,Modifier.height(90.dp))
            Row(Modifier.fillMaxWidth().padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Rounded.EmojiEvents,null,Modifier.size(32.dp),tint=v.accent)
                Column(Modifier.padding(start=14.dp)) {
                    Text(if(v.theme=="Cyberpunk") "MILESTONE_UNLOCKED //" else if(v.theme=="Tokyo Ghoul") "A mark on the night." else "Achievement unlocked",style=MaterialTheme.typography.labelSmall,color=v.accent)
                    GlitchText(a.title,style=MaterialTheme.typography.titleMedium.copy(fontWeight=FontWeight.Bold))
                }
            }
        }
    }
}

@Composable fun AchievementsScreen(vm:AppViewModel) {
    val unlocks by vm.unlocks.collectAsStateWithLifecycle()
    val counters by vm.counters.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("All") }
    val all=AchievementCatalog.all
    val unlocked=unlocks.associateBy { it.id }
    val percent=unlocks.size.toFloat()/all.size
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=22.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Rounded.EmojiEvents,null,Modifier.size(32.dp),tint=LocalVisual.current.accent); Text("${(percent*100).toInt()}% complete",Modifier.padding(start=14.dp),style=MaterialTheme.typography.headlineMedium) }
            LinearProgressIndicator(progress={ percent },modifier=Modifier.fillMaxWidth())
            Text("${unlocks.size} of ${all.size} milestones earned • every real listen counts",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        } } }
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("All","Unlocked","Locked").forEach { f->FilterChip(selected=filter==f,onClick={ filter=f },label={ Text(f) }) } } }
        items(all.filter { filter=="All" || (filter=="Unlocked")==unlocked.containsKey(it.id) },key={ it.id }) { a ->
            val earned=unlocked[a.id]
            val value=a.value(counters).coerceAtMost(a.target)
            val progress=(value.toFloat()/a.target).coerceIn(0f,1f)
            OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(MaterialTheme.shapes.small).background(LocalVisual.current.accent.copy(alpha=if(earned!=null) .18f else .06f)),contentAlignment=Alignment.Center) {
                        if(earned!=null) Text(a.icon,fontSize=25.sp,color=LocalVisual.current.accent) else Icon(Icons.Rounded.Lock,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f).padding(start=12.dp)) { Text(a.title,style=MaterialTheme.typography.titleMedium); Text(a.rarity.uppercase(),style=MaterialTheme.typography.labelSmall,color=when(a.rarity) { "Legendary"->Color(0xFFE3C18D); "Epic"->Color(0xFFC0A8DA); else->LocalVisual.current.second }) }
                    if(earned!=null) Icon(Icons.Rounded.CheckCircle,"Unlocked",tint=LocalVisual.current.accent)
                }
                Text(a.description,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(progress={ if(earned!=null) 1f else progress },modifier=Modifier.fillMaxWidth().height(4.dp),drawStopIndicator={})
                Text(if(earned!=null) "Unlocked ${Instant.ofEpochMilli(earned.unlockedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy • HH:mm"))}" else if(a.id in listOf("marathon","thousand")) "${listeningTime(value)} / ${listeningTime(a.target)}" else "${"%,d".format(value)} / ${"%,d".format(a.target)}",style=MaterialTheme.typography.labelMedium,color=LocalVisual.current.second)
            } }
        }
        item { Hint("A completed play requires 50% of a track or 30 seconds, whichever is greater, capped at its duration. Pauses, buffering, and seek jumps earn no listening credit.") }
    }
}

@Composable fun StatisticsScreen(vm:AppViewModel) {
    val totals by vm.totals.collectAsStateWithLifecycle()
    val time by vm.time.collectAsStateWithLifecycle()
    val songs by vm.topSongs.collectAsStateWithLifecycle()
    val artists by vm.topArtists.collectAsStateWithLifecycle()
    val daily by vm.daily.collectAsStateWithLifecycle()
    val hours by vm.hours.collectAsStateWithLifecycle()
    val longest by vm.longestSession.collectAsStateWithLifecycle()
    val unlocks by vm.unlocks.collectAsStateWithLifecycle()
    var period by rememberSaveable { mutableStateOf("Day") }
    val bars=remember(daily,period) { activityBars(daily,period) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=22.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { StatTile("completed plays","%,d".format(totals.plays),Modifier.weight(1f),Icons.Rounded.Headphones); StatTile("listening time",listeningTime(time),Modifier.weight(1f),Icons.Rounded.Schedule) } }
        item { Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) { StatTile("current streak","${currentStreak(daily)} days",Modifier.weight(1f),Icons.Rounded.LocalFireDepartment); StatTile("longest session",listeningTime(longest),Modifier.weight(1f),Icons.Rounded.AllInclusive) } }
        item { SectionTitle("Your listening rhythm","Real listening time, grouped by $period".lowercase())
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Day","Week","Month").forEach { p->FilterChip(selected=period==p,onClick={ period=p },label={ Text(p) }) } }
            ActivityChart(bars)
        }
        item { SectionTitle("When the world gets quiet",if(hours.isEmpty()) "Your favorite listening hours will appear here" else "Favorite hour: ${"%02d:00".format(hours.maxBy { it.listenedMs }.hour)}")
            HourChart(hours)
        }
        item { SectionTitle("Connected or disconnected")
            val ratio=if(totals.plays>0) totals.offline.toFloat()/totals.plays else 0f
            LinearProgressIndicator(progress={ ratio },modifier=Modifier.fillMaxWidth().height(10.dp),trackColor=LocalVisual.current.second.copy(alpha=.3f),drawStopIndicator={})
            Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.SpaceBetween) { Text("${totals.offline} fully offline plays",style=MaterialTheme.typography.bodySmall); Text("${totals.plays-totals.offline} connected plays",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        item { SectionTitle("Songs that stayed") }
        items(songs,key={ "song:${it.name}:${it.artist}" }) { RankedRow(it,songs.maxOfOrNull { s->s.plays } ?: 1L) }
        if(songs.isEmpty()) item { Hint("No completed plays yet. Listen to an original track for at least half its duration to begin.",Icons.Rounded.MusicNote) }
        item { SectionTitle("Artists in your orbit") }
        items(artists,key={ "artist:${it.name}" }) { RankedRow(it,artists.maxOfOrNull { a->a.plays } ?: 1L) }
        item { Hint("${unlocks.size} achievements unlocked. Sessions end after 30 minutes without listening. Statistics stay on this device unless you export them.",Icons.Rounded.EmojiEvents) }
    }
}
@Composable private fun RankedRow(r:Ranked,max:Long) {
    Column(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row { Column(Modifier.weight(1f)) { Text(r.name,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis); if(r.artist.isNotBlank()) Text(r.artist,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1) }; Text("${r.plays} plays",style=MaterialTheme.typography.labelMedium,color=LocalVisual.current.accent) }
        LinearProgressIndicator(progress={ r.plays.toFloat()/max.coerceAtLeast(1) },modifier=Modifier.fillMaxWidth().height(3.dp),drawStopIndicator={})
    }
}
@Composable private fun ActivityChart(values:List<Pair<String,Long>>) {
    val max=values.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1L
    val v=LocalVisual.current
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(v.surface).padding(12.dp).height(174.dp),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.Bottom) {
        values.forEach { (label,value) -> Column(Modifier.weight(1f).semantics(mergeDescendants=true) { contentDescription="$label: ${listeningTime(value)}" },horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Bottom) {
            Box(Modifier.widthIn(min=5.dp).fillMaxWidth().height((130f*value/max).coerceAtLeast(3f).dp).clip(MaterialTheme.shapes.extraSmall).background(Brush.verticalGradient(listOf(v.accent,v.accent.copy(alpha=.30f)))))
            Text(label,Modifier.padding(top=8.dp),style=MaterialTheme.typography.labelSmall,fontSize=9.sp,maxLines=1,color=MaterialTheme.colorScheme.onSurfaceVariant)
        } }
    }
}
@Composable private fun HourChart(values:List<HourActivity>) {
    val max=values.maxOfOrNull { it.listenedMs }?.coerceAtLeast(1) ?: 1L
    val v=LocalVisual.current
    Row(Modifier.fillMaxWidth().height(94.dp).semantics { contentDescription=values.joinToString { "${it.hour} hours: ${listeningTime(it.listenedMs)}" }.ifEmpty { "No listening hours yet" } },horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.Bottom) {
        for(hour in 0..23) { val value=values.firstOrNull { it.hour==hour }?.listenedMs ?: 0L
            Box(Modifier.weight(1f).height((80f*value/max).coerceAtLeast(3f).dp).background(if(hour<5) v.accent else v.second.copy(alpha=.65f),MaterialTheme.shapes.extraSmall))
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { listOf("00:00","06:00","12:00","18:00","23:00").forEach { Text(it,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant) } }
}
private fun activityBars(days:List<DailyActivity>,period:String):List<Pair<String,Long>> {
    val map=days.associate { LocalDate.parse(it.day) to it.listenedMs }; val now=LocalDate.now()
    return when(period) {
        "Week" -> (7 downTo 0).map { n -> val start=now.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(n.toLong()); start.format(DateTimeFormatter.ofPattern("M/d")) to (0..6).sumOf { map[start.plusDays(it.toLong())] ?: 0L } }
        "Month" -> (5 downTo 0).map { n -> val month=YearMonth.from(now).minusMonths(n.toLong()); month.format(DateTimeFormatter.ofPattern("MMM")) to map.filterKeys { YearMonth.from(it)==month }.values.sum() }
        else -> (6 downTo 0).map { n->val day=now.minusDays(n.toLong()); day.format(DateTimeFormatter.ofPattern("EEE")) to (map[day] ?: 0L) }
    }
}

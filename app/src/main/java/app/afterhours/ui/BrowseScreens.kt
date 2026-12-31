package app.afterhours.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.afterhours.data.*
import java.time.LocalTime
import app.afterhours.BuildConfig

@Composable fun HomeScreen(vm:AppViewModel,onImport:()->Unit,onSearch:()->Unit,onAchievements:()->Unit,onSkater:()->Unit,onPlay:(TrackEntity,List<TrackEntity>)->Unit,onMore:(TrackEntity)->Unit) {
    val library by vm.library.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    val totals by vm.totals.collectAsStateWithLifecycle()
    val time by vm.time.collectAsStateWithLifecycle()
    val unlocks by vm.unlocks.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val v=LocalVisual.current
    val hour=LocalTime.now().hour
    var featureColor by remember(playback.id) { mutableStateOf(v.accent) }
    val recommended=remember(library,recent) { val artists=recent.take(5).map { it.artist }.toSet(); library.filter { it.artist in artists && it.id !in recent.take(3).map { t->t.id } }.ifEmpty { library.filter { it.offline } }.take(8) }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=20.dp,bottom=24.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Eyebrow("AFTERHOURS  •  YOUR MUSIC")
                    Text(when(hour) { in 5..11->"Good morning."; in 12..17->"Good afternoon."; else->"Good evening." },style=MaterialTheme.typography.headlineLarge)
                    Text("Find your next favorite sound.",Modifier.padding(top=6.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Rounded.NightsStay,null,Modifier.size(30.dp),tint=v.accent)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(top=15.dp).clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(featureColor.copy(alpha=if(v.theme=="Minimalist Ivory") .22f else .44f),v.surface,v.surface)))
                .border(.6.dp,v.accent.copy(alpha=.13f),RoundedCornerShape(24.dp)).padding(18.dp)) {
                Text(if(playback.id.isNotEmpty()) "PICK UP WHERE YOU LEFT OFF" else "LISTEN TO SOMETHING NEW",
                    style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold,color=v.accent,letterSpacing=.8.sp)
                Spacer(Modifier.height(14.dp))
                if(playback.id.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Art(playback.artwork,playback.title,Modifier.size(126.dp),large=true,trackId=playback.id,colorize=true,onColor={ featureColor=it })
                        Column(Modifier.weight(1f).padding(start=16.dp)) {
                            Text(playback.title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold,maxLines=3,overflow=TextOverflow.Ellipsis)
                            Text(playback.artist,Modifier.padding(top=5.dp),color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium,maxLines=1)
                            Text(if(playback.playing) "●  LISTENING NOW" else "PAUSED",Modifier.padding(top=13.dp),color=v.accent,style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Bold)
                        }
                    }
                } else Text("Great music starts with one play.",style=MaterialTheme.typography.headlineMedium)
                Row(Modifier.fillMaxWidth().padding(top=17.dp),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                    Button(onClick=onSearch) { Icon(Icons.Rounded.Search,null,Modifier.size(18.dp)); Text("Explore music",Modifier.padding(start=7.dp)) }
                    OutlinedButton(onClick=onImport) { Icon(Icons.Rounded.AudioFile,null,Modifier.size(18.dp)); Text("Import",Modifier.padding(start=7.dp)) }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top=6.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick=onSearch,label={ Text("Discover") },leadingIcon={ Icon(Icons.Rounded.TravelExplore,null,Modifier.size(18.dp)) })
                AssistChip(onClick=onImport,label={ Text("Local music") },leadingIcon={ Icon(Icons.Rounded.OfflinePin,null,Modifier.size(18.dp)) })
                AssistChip(onClick=onSkater,enabled=playback.id.isNotEmpty(),label={ Text("Skater mode") },leadingIcon={ Icon(Icons.Rounded.Skateboarding,null,Modifier.size(18.dp)) })
            }
        }
        item { SectionTitle(if(recent.isEmpty()) "Ready when you are" else "Recently played",if(recent.isEmpty()) "Start with the tracks on your device" else "Back to the songs you love") }
        items(recent.take(5).ifEmpty { library.takeLast(2) },key={ "recent:${it.id}" }) { t-> TrackRow(t,playback.id,{ onPlay(t,recent.ifEmpty { library }) },{ onMore(t) }) }
        if(recommended.isNotEmpty()) {
            item { SectionTitle("Made for this hour","More music from your favorite artists") }
            item { LazyRow(horizontalArrangement=Arrangement.spacedBy(14.dp),modifier=Modifier.fillMaxWidth()) {
                items(recommended,key={ it.id }) { t -> Column(Modifier.width(146.dp).clickable { onPlay(t,recommended) }) {
                    Art(t.artwork,t.title,Modifier.size(146.dp),large=true,trackId=t.id)
                    Text(t.title,Modifier.padding(top=9.dp),style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Text(t.artist,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                } }
            } }
        }
        item { Row(Modifier.padding(top=14.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            StatTile("songs played","%,d".format(totals.plays),Modifier.weight(1f),Icons.Rounded.Headphones)
            StatTile("listening time",listeningTime(time),Modifier.weight(1f),Icons.Rounded.Schedule)
        } }
        item { SectionTitle("Make the hours count")
            OutlinedCard(onClick=onAchievements,Modifier.fillMaxWidth()) { Row(Modifier.padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                Icon(Icons.Rounded.EmojiEvents,null,Modifier.size(32.dp),tint=v.accent)
                Column(Modifier.weight(1f).padding(horizontal=14.dp)) { Text("AfterHours Milestones",style=MaterialTheme.typography.titleMedium); Text("${unlocks.size} / 22 unlocked • earned by listening",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
                Icon(Icons.Rounded.ChevronRight,null)
            } }
        }
        if(settings.showcase && unlocks.isNotEmpty()) item { val a=app.afterhours.achievements.AchievementCatalog.all.firstOrNull { it.id==unlocks.first().id }; if(a!=null) Hint("Latest milestone: ${a.title}",Icons.Rounded.AutoAwesome) }
        item { TextButton(onClick=onSkater,enabled=playback.id.isNotEmpty(),modifier=Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Skateboarding,null); Text("Open Skater Mode",Modifier.padding(start=8.dp)) } }
    }
}

@Composable fun SearchScreen(vm:AppViewModel,onPlay:(TrackEntity,List<TrackEntity>)->Unit,onMore:(TrackEntity)->Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("YouTube (unofficial)") }
    var kind by rememberSaveable { mutableStateOf("Songs") }
    var sourceMenu by remember { mutableStateOf(false) }
    var kindMenu by remember { mutableStateOf(false) }
    var selectedCollection by remember { mutableStateOf<CatalogCollection?>(null) }
    val state by vm.search.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val cache by vm.cache.collectAsStateWithLifecycle()
    val uri=LocalUriHandler.current
    val meaningful=query.trim().length>=2
    val offlineIds=remember(cache) { cache.entries.filter { it.complete }.map { it.asset.trackId }.toSet() }
    val localMatches=remember(query,library,offlineIds) {
        if (!meaningful) emptyList() else library
            .filter { SearchPriority.score(query,it)>0 && (it.offline || it.id in offlineIds || it.playable) }
            .sortedByDescending { SearchPriority.score(query,it) }.take(20)
    }
    val onlineMatches=remember(query,state.results.tracks) {
        if (!meaningful) emptyList() else state.results.tracks
            .filter { SearchPriority.score(query,it)>0 }
            .sortedByDescending { SearchPriority.score(query,it) }
    }
    LaunchedEffect(query,source,kind,settings.offlineOnly) {
        if(meaningful && online && !settings.offlineOnly) {
            kotlinx.coroutines.delay(550)
            selectedCollection=null
            vm.search(query,source,kind)
        }
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=22.dp,end=22.dp,top=20.dp,bottom=28.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        item {
            Eyebrow("AFTERHOURS • DISCOVER")
            Text("Search",style=MaterialTheme.typography.headlineLarge)
        }
        item {
            OutlinedTextField(value=query,onValueChange={ query=it; selectedCollection=null },
                placeholder={ Text("Songs, artists, albums…") },leadingIcon={ Icon(Icons.Rounded.Search,null) },
                trailingIcon={
                    Box {
                        IconButton(onClick={ sourceMenu=true }) { Icon(Icons.Rounded.Tune,"Search providers and options") }
                        DropdownMenu(expanded=sourceMenu,onDismissRequest={sourceMenu=false}) {
                            Text("SEARCH SOURCE",Modifier.padding(horizontal=16.dp,vertical=8.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            listOf("YouTube (unofficial)","Audius","Commons").forEach { name ->
                                DropdownMenuItem(text={Text(if(name=="YouTube (unofficial)") "YouTube" else name)},
                                    trailingIcon=if(source==name) ({ Icon(Icons.Rounded.Check,null) }) else null,
                                    onClick={source=name;if(name!="YouTube (unofficial)") kind="Songs";sourceMenu=false})
                            }
                        }
                    }
                },singleLine=true,modifier=Modifier.fillMaxWidth(),
                keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(imeAction=androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions=androidx.compose.foundation.text.KeyboardActions(onSearch={
                    if(meaningful && online && !settings.offlineOnly) {selectedCollection=null;vm.search(query,source,kind)}
                }))
        }
        item {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                Text("Searching ${if(source=="YouTube (unofficial)") "YouTube" else source}",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                if(source=="YouTube (unofficial)") Box {
                    TextButton(onClick={kindMenu=true}) { Text(kind); Icon(Icons.Rounded.ArrowDropDown,null) }
                    DropdownMenu(expanded=kindMenu,onDismissRequest={kindMenu=false}) {
                        listOf("Songs","Artists","Albums","Playlists","Videos").forEach { category ->
                            DropdownMenuItem(text={Text(category)},onClick={kind=category;kindMenu=false})
                        }
                    }
                }
            }
        }
        if(meaningful && localMatches.isNotEmpty()) {
            item { SectionTitle("On your device","Your saved, cached, and library matches") }
            items(localMatches,key={"local:${it.id}"}) { track ->
                TrackRow(track,playback.id,{onPlay(track,localMatches)},{onMore(track)})
            }
        }
        if(meaningful && (!online || settings.offlineOnly)) item {
            Hint("Offline: showing your existing library matches. Online sources are unavailable.",Icons.Rounded.WifiOff)
        }
        if(meaningful && online && !settings.offlineOnly) {
            item { SectionTitle("Online matches","Playable results ranked before metadata-only matches") }
            if(state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if(state.error!=null) item { Hint(state.error!!,Icons.Rounded.ErrorOutline) }
            if(state.results.note.isNotBlank()) item { Hint(state.results.note) }
            selectedCollection?.let { c -> item { SectionTitle(c.title,c.artist.ifBlank { c.type });
                if(c.url.isNotBlank()) TextButton(onClick={runCatching {uri.openUri(c.url)}}) {Text("Open source page")}
            } }
            items(state.results.collections,key={"${it.source}:${it.id}"}) { c ->
                OutlinedCard(onClick={selectedCollection=c;vm.openCollection(c)},modifier=Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Art(c.artwork,c.title,Modifier.size(60.dp),trackId=c.id)
                        Column(Modifier.weight(1f).padding(horizontal=12.dp)) {
                            Text(c.title,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(c.artist.ifBlank {"${c.type} • ${c.source}"},style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.ChevronRight,null)
                    }
                }
            }
            items(onlineMatches,key={"remote:${it.id}"}) { track ->
                TrackRow(track,playback.id,{onPlay(track,onlineMatches)},{onMore(track)})
            }
            if(state.results.nextToken.isNotBlank()) item { OutlinedButton(onClick=vm::loadMore,enabled=!state.loading,modifier=Modifier.fillMaxWidth()) {Text("Load more results")} }
            if(!state.loading && state.error==null && onlineMatches.isEmpty() && state.results.collections.isEmpty() && localMatches.isEmpty()) item {
                EmptyState("No matching songs yet.","Try the song title and artist, or change the search source using the sliders icon.",Icons.Rounded.TravelExplore)
            }
        }
        if(!meaningful) item {
            EmptyState("Find your next favorite.","Search once. Your own music appears first, while more sources stay behind the sliders icon.",Icons.Rounded.Headphones)
        }
    }
}

@Composable fun LibraryScreen(vm:AppViewModel,page:String,onPage:(String)->Unit,browseField:String,browseValue:String,onClearBrowse:()->Unit,onImport:()->Unit,onPlay:(TrackEntity,List<TrackEntity>)->Unit,onMore:(TrackEntity)->Unit) {
    val library by vm.library.collectAsStateWithLifecycle()
    val lists by vm.playlists.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val selected by vm.selectedPlaylist.collectAsStateWithLifecycle()
    val playlistTracks by vm.playlistTracks.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableStateOf("Added") }
    var dialog by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var sortMenu by remember { mutableStateOf(false) }
    val chosen=lists.firstOrNull { it.id==selected }
    val cachedIds=LocalAudioCache.current.entries.filter { it.complete }.map { it.asset.trackId }.toSet()
    val tracks=remember(library,playlistTracks,selected,query,filter,sort,browseField,browseValue,cachedIds) {
        val base=if(selected!=null) playlistTracks else library
        val filtered=base.filter { (filter!="Offline" || it.offline || it.id in cachedIds) && (filter!="Liked" || it.liked) && (query.isBlank() || "${it.title} ${it.artist} ${it.album}".contains(query,true)) && (browseField.isBlank() || (if(browseField=="artist") it.artist else it.album)==browseValue) }
        when(sort) { "Title"->filtered.sortedBy { it.title.lowercase() }; "Artist"->filtered.sortedWith(compareBy({it.artist.lowercase()},{it.title.lowercase()})); "Album"->filtered.sortedWith(compareBy({it.album.lowercase()},{it.title.lowercase()})); else->filtered.sortedByDescending { it.addedAt } }
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start=22.dp,end=22.dp,top=22.dp)) {
            Eyebrow("A COLLECTION OF YOUR OWN")
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(if(selected!=null) chosen?.name ?: "Playlist" else "Your library",Modifier.weight(1f),style=MaterialTheme.typography.headlineLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(selected!=null) ActionIcon(Icons.Rounded.Close,"Close playlist",{ vm.selectedPlaylist.value=null }) else ActionIcon(Icons.Rounded.Add,"Import music",onImport)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Songs","Playlists","Achievements","Statistics").forEach { label-> FilterChip(selected=page==label,onClick={ onPage(label); if(label!="Songs") vm.selectedPlaylist.value=null },label={ Text(label) }) } }
        }
        when(page) {
            "Achievements" -> AchievementsScreen(vm)
            "Statistics" -> StatisticsScreen(vm)
            "Playlists" -> LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=22.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                item { FilledTonalButton(onClick={ name=""; dialog="create" },modifier=Modifier.fillMaxWidth()) { Icon(Icons.Rounded.PlaylistAdd,null); Text("Create playlist",Modifier.padding(start=8.dp)) } }
                items(lists,key={ it.id }) { p -> OutlinedCard(onClick={ vm.selectedPlaylist.value=p.id; onPage("Songs"); onClearBrowse() },modifier=Modifier.fillMaxWidth()) { Row(Modifier.padding(18.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Rounded.QueueMusic,null,Modifier.size(32.dp),tint=LocalVisual.current.accent)
                    Text(p.name,Modifier.weight(1f).padding(horizontal=16.dp),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Rounded.ChevronRight,null)
                } } }
                if(lists.isEmpty()) item { EmptyState("Save a little mood.","Create your first playlist, then add songs from the ••• menu.",Icons.Rounded.QueueMusic) }
            }
            else -> LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=22.dp,vertical=6.dp)) {
                item { OutlinedTextField(query,{ query=it },modifier=Modifier.fillMaxWidth(),label={ Text("Search your library") },singleLine=true,leadingIcon={ Icon(Icons.Rounded.Search,null) }) }
                if(browseField.isNotBlank()) item { InputChip(selected=true,onClick=onClearBrowse,label={ Text(browseValue,maxLines=1,overflow=TextOverflow.Ellipsis) },trailingIcon={ Icon(Icons.Rounded.Close,"Clear filter",Modifier.size(16.dp)) }) }
                item { Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) { listOf("All","Offline","Liked").forEach { f->FilterChip(selected=filter==f,onClick={ filter=f },label={ Text(f) }) } }
                    Box { ActionIcon(Icons.Rounded.Sort,"Sort songs",{ sortMenu=true }); DropdownMenu(expanded=sortMenu,onDismissRequest={ sortMenu=false }) { listOf("Title","Artist","Album","Added").forEach { s->DropdownMenuItem(text={ Text(s) },onClick={ sort=s; sortMenu=false }) } } }
                } }
                if(selected!=null) item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick={ name=chosen?.name.orEmpty(); dialog="rename" }) { Text("Rename") }
                    TextButton(onClick={ dialog="delete" }) { Text("Delete playlist") }
                } }
                item { Text("${tracks.size} songs • sorted by ${sort.lowercase()}",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(vertical=8.dp)) }
                items(tracks,key={ it.id }) { t-> TrackRow(t,playback.id,{ onPlay(t,tracks) },{ onMore(t) }) }
                if(tracks.isEmpty()) item { EmptyState("Room for another song.","Import audio files or save music from Discovery.",Icons.Rounded.LibraryMusic,if(selected==null) "Import music" else null,onImport) }
            }
        }
    }
    if(dialog.isNotBlank()) AlertDialog(onDismissRequest={ dialog="" },title={ Text(when(dialog) { "delete"->"Delete this playlist?"; "rename"->"Rename playlist"; else->"New playlist" }) },text={
        if(dialog=="delete") Text("Your songs and listening history will remain in your library.") else OutlinedTextField(name,{ name=it },label={ Text("Playlist name") },singleLine=true)
    },confirmButton={ TextButton(enabled=dialog=="delete" || name.isNotBlank(),onClick={ when(dialog) { "delete"->selected?.let(vm::deletePlaylist); "rename"->selected?.let { vm.renamePlaylist(it,name) }; else->vm.newPlaylist(name) }; dialog="" }) { Text(if(dialog=="delete") "Delete" else "Save") } },dismissButton={ TextButton(onClick={ dialog="" }) { Text("Cancel") } })
}

@Composable fun DownloadsScreen(vm:AppViewModel,onMore:(TrackEntity)->Unit) {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val cache by vm.cache.collectAsStateWithLifecycle()
    var clearConfirm by remember { mutableStateOf(false) }
    var removeKey by remember { mutableStateOf<String?>(null) }
    val offlineCount=(library.filter { it.offline }.map { it.id }+cache.entries.filter { it.complete }.map { it.asset.trackId }).toSet().size
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(22.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Eyebrow("TAKE THE NIGHT WITH YOU"); Text("Downloads",style=MaterialTheme.typography.headlineLarge) }
        item { Hint("${bytes(storage)} of permanent music • $offlineCount songs available offline. ${if(settings.wifiOnly) "Downloads wait for an unmetered network." else "Mobile data downloads are allowed."}",Icons.Rounded.Storage) }
        item { SettingSwitch("Wi-Fi / unmetered downloads only","Avoid mobile data usage",settings.wifiOnly) { vm.set("wifiOnly",it) } }
        item { SectionTitle("Automatic replay cache","${bytes(cache.bytes)} / ${bytes(cache.limitBytes)} • may be evicted when space is needed") }
        item { Text("Commons and enabled personal YouTube playback retain the audio you actually receive while streaming. Partial songs aren't ready for offline replay. Permanent saves below survive clearing this cache.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { OutlinedButton(onClick={ clearConfirm=true },enabled=cache.bytes>0,modifier=Modifier.fillMaxWidth()) { Text("Clear automatic replay cache…") } }
        items(cache.entries,key={ "cache:${it.asset.cacheKey}" }) { entry ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(entry.track?.title ?: "Cached audio",style=MaterialTheme.typography.titleMedium)
                Text("${if(entry.complete) "Fully cached · available offline" else "Partially cached · needs a connection"} · ${bytes(entry.bytes)}${if(entry.total>0) " / ${bytes(entry.total)}" else ""}",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    if(entry.track!=null) TextButton(onClick={ vm.play(entry.track) },enabled=entry.complete || !settings.offlineOnly) { Text(if(entry.complete) "Replay offline" else "Continue online") }
                    if(entry.complete && entry.track!=null && !entry.track.offline && app.afterhours.data.SourcePolicy.canSave(entry.track)) TextButton(onClick={ vm.download(entry.track) }) { Text("Keep offline") }
                    TextButton(onClick={ removeKey=entry.asset.cacheKey }) { Text("Remove…") }
                }
            } }
        }
        if(cache.entries.isEmpty()) item { Hint("No audio in replay cache yet. Play YouTube with Cache YouTube playback enabled, or a licensed Commons recording. Received audio is cached automatically.",Icons.Rounded.Cached) }
        item { SectionTitle("Permanent saves","Explicit downloads and kept recordings") }
        items(downloads,key={ it.trackId }) { d ->
            val t=library.firstOrNull { it.id==d.trackId }
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) { if(t!=null) Art(t.artwork,t.title,Modifier.size(48.dp),trackId=t.id); Column(Modifier.weight(1f).padding(start=12.dp)) { Text(t?.title ?: "Music download",style=MaterialTheme.typography.titleSmall,maxLines=2); Text(d.status,style=MaterialTheme.typography.bodySmall,color=LocalVisual.current.accent) }; if(t!=null) ActionIcon(Icons.Rounded.MoreHoriz,"Track details",{ onMore(t) }) }
                if(d.status=="Downloading") { if(d.total>0) LinearProgressIndicator(progress={ (d.bytes.toFloat()/d.total).coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth()); Text("${bytes(d.bytes)}${if(d.total>0) " / ${bytes(d.total)}" else ""}",style=MaterialTheme.typography.bodySmall) }
                if(d.error.isNotBlank()) Text(d.error,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    if(d.status.startsWith("Queued") || d.status in listOf("Downloading","Checking permission","Waiting to retry")) TextButton(onClick={ vm.cancelDownload(d.trackId) }) { Text("Cancel") }
                    if(d.status in listOf("Cancelled","Failed","Removed")) TextButton(onClick={ vm.retryDownload(d.trackId) }) { Text("Retry") }
                    if(d.status=="Complete" && t!=null) TextButton(onClick={ vm.play(t) }) { Text("Play offline") }
                }
            } }
        }
        if(downloads.isEmpty()) item { EmptyState("A signal is optional.","Find a permitted recording in Discovery, open its ••• menu, then choose Download. Imported files are already available offline.",Icons.Rounded.DownloadForOffline) }
    }
    if(clearConfirm) AlertDialog(onDismissRequest={ clearConfirm=false },title={ Text("Clear automatic replay cache?") },text={ Text("Playback will stop. Cached songs will need data again. Permanent saves, imported music, playlists, and achievements stay on this device.") },confirmButton={ TextButton(onClick={ clearConfirm=false;vm.clearReplayCache() }) { Text("Clear replay cache") } },dismissButton={ TextButton(onClick={ clearConfirm=false }) { Text("Cancel") } })
    if(removeKey!=null) AlertDialog(onDismissRequest={ removeKey=null },title={ Text("Remove cached audio?") },text={ Text("This removes only the automatic cached representation. A permanent offline copy is preserved.") },confirmButton={ TextButton(onClick={ removeKey?.let(vm::removeCached);removeKey=null }) { Text("Remove") } },dismissButton={ TextButton(onClick={ removeKey=null }) { Text("Cancel") } })
}

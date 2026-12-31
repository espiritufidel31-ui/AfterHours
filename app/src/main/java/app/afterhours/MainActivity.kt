package app.afterhours

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import app.afterhours.data.TrackEntity
import app.afterhours.data.DiscoveryRepository
import app.afterhours.ui.*
import kotlinx.coroutines.delay

class MainActivity:ComponentActivity() {
    private var incomingPairing by mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        incomingPairing=intent?.dataString
        enableEdgeToEdge(statusBarStyle=SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),navigationBarStyle=SystemBarStyle.dark(android.graphics.Color.BLACK))
        setContent { val vm:AppViewModel=viewModel(); val settings by vm.settings.collectAsStateWithLifecycle()
            SideEffect { WindowInsetsControllerCompat(window,window.decorView).isAppearanceLightStatusBars=settings.theme=="Minimalist Ivory" }
            AfterHoursTheme(settings) { AfterHoursRoot(vm,incomingPairing) }
        }
    }
    override fun onNewIntent(intent:android.content.Intent) { super.onNewIntent(intent);setIntent(intent);incomingPairing=intent.dataString }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AfterHoursRoot(vm:AppViewModel,incomingPairing:String?=null) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val event by vm.achievementEvent.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val cache by vm.cache.collectAsStateWithLifecycle()
    var exportingAudio by remember { mutableStateOf<TrackEntity?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showMore by rememberSaveable { mutableStateOf(false) }
    var libraryPage by rememberSaveable { mutableStateOf("Songs") }
    var browseField by rememberSaveable { mutableStateOf("") }
    var browseValue by rememberSaveable { mutableStateOf("") }
    var nowPlaying by rememberSaveable { mutableStateOf(false) }
    var skater by rememberSaveable { mutableStateOf(false) }
    var trackOptions by remember { mutableStateOf<TrackEntity?>(null) }
    var lyricsImportTarget by remember { mutableStateOf<TrackEntity?>(null) }
    val snack=remember { SnackbarHostState() }
    val haptic=LocalHapticFeedback.current
    val visual=LocalVisual.current
    val owner=LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_START) vm.uiActive.value=true else if(event==Lifecycle.Event.ON_STOP) vm.uiActive.value=false }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); vm.uiActive.value=false }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if(it.isNotEmpty()) vm.import(it) }
    val exporter=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { if(it!=null) vm.export(it) }
    val restorer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if(it!=null) vm.restore(it) }
    val lyricsImporter=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val track=lyricsImportTarget
        if(uri!=null && track!=null) vm.importLyrics(track,uri)
        lyricsImportTarget=null
    }
    val audioSaver=rememberLauncherForActivityResult(AudioExportContract()) { result->
        val track=exportingAudio
        if(result!=null && track!=null) vm.exportAudio(track,result)
        exportingAudio=null
    }
    val notifications=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }
    LaunchedEffect(incomingPairing) { incomingPairing?.takeIf { it.startsWith("afterhours://party") }?.let { tab=4;vm.partyJoin(it) } }
    fun importMusic() { importer.launch(arrayOf("audio/*","application/ogg")) }
    fun play(track:TrackEntity,list:List<TrackEntity>) {
        if(settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        vm.play(track,list)
    }
    CompositionLocalProvider(LocalAudioCache provides cache) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Atmosphere("$tab:${playback.id}")
        Scaffold(containerColor=Color.Transparent,snackbarHost={ SnackbarHost(snack) },bottomBar={
            Column {
                if(playback.id.isNotEmpty()) MiniPlayer(playback,{ nowPlaying=true },vm)
                NavigationBar(containerColor=MaterialTheme.colorScheme.background.copy(alpha=.96f),tonalElevation=0.dp) {
                    listOf("Home" to Icons.Rounded.Home,"Search" to Icons.Rounded.Search,"Library" to Icons.Rounded.LibraryMusic).forEachIndexed { i,(label,icon)->
                        NavigationBarItem(selected=tab==i,onClick={tab=i},icon={Icon(icon,label)},label={Text(label,style=MaterialTheme.typography.labelSmall)},alwaysShowLabel=true)
                    }
                    NavigationBarItem(selected=tab>=3,onClick={showMore=true},icon={Icon(Icons.Rounded.MoreHoriz,"More destinations")},
                        label={Text("More",style=MaterialTheme.typography.labelSmall)},alwaysShowLabel=true)
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if(!online || settings.offlineOnly) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal=20.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WifiOff,null,Modifier.size(13.dp),tint=MaterialTheme.colorScheme.secondary)
                    Text(if(settings.offlineOnly) "OFFLINE-ONLY MODE • your music, anywhere" else "NO CONNECTION • saved music is ready",Modifier.padding(start=8.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.secondary)
                }
                if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                when(tab) {
                    0 -> HomeScreen(vm,{ importMusic() },{ tab=1 },{ libraryPage="Achievements"; tab=2 },{ skater=true },{ t,l->play(t,l) },{ trackOptions=it })
                    1 -> SearchScreen(vm,{ t,l->play(t,l) },{ trackOptions=it })
                    2 -> LibraryScreen(vm,libraryPage,{ libraryPage=it },browseField,browseValue,{ browseField=""; browseValue="" },{ importMusic() },{ t,l->play(t,l) },{ trackOptions=it })
                    3 -> DownloadsScreen(vm,{ trackOptions=it })
                    4 -> PartyScreen(vm,library)
                    else -> SettingsScreen(vm,{ importMusic() },{ exporter.launch("AfterHours-backup.json") },{ restorer.launch(arrayOf("application/json","text/plain")) },{
                        if(Build.VERSION.SDK_INT>=33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else vm.messages.tryEmit("This Android version does not require notification permission")
                    })
                }
            }
        }
        AnimatedVisibility(visible=event!=null && settings.effects,enter=if(visual.motion) slideInVertically { -it }+fadeIn() else EnterTransition.None,exit=if(visual.motion) fadeOut() else ExitTransition.None,modifier=Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp)) {
            event?.let { AchievementBanner(it) }
        }
        CyberpunkGlitchOverlay(enabled=!nowPlaying && !skater)
    }
    if(showMore) ModalBottomSheet(onDismissRequest={showMore=false}) {
        Column(Modifier.fillMaxWidth().padding(start=18.dp,end=18.dp,bottom=24.dp)) {
            Text("MORE FROM AFTERHOURS",Modifier.padding(start=12.dp,bottom=10.dp),style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(Triple("Downloads",Icons.Rounded.DownloadForOffline,3),Triple("Music Party",Icons.Rounded.Groups,4),Triple("Settings",Icons.Rounded.Tune,5)).forEach { (name,icon,target) ->
                ListItem(headlineContent={Text(name)},leadingContent={Icon(icon,null)},trailingContent={Icon(Icons.Rounded.ChevronRight,null)},
                    modifier=Modifier.fillMaxWidth().clickable {tab=target;showMore=false})
            }
            if(playback.id.isNotEmpty()) ListItem(headlineContent={Text("Skater Mode")},leadingContent={Icon(Icons.Rounded.Skateboarding,null)},
                trailingContent={Icon(Icons.Rounded.ChevronRight,null)},modifier=Modifier.fillMaxWidth().clickable {showMore=false;skater=true})
        }
    }
    if(nowPlaying || skater) Dialog(onDismissRequest={ nowPlaying=false; skater=false },properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        AfterHoursTheme(settings) {
            Surface(Modifier.fillMaxSize()) {
                if(skater) SkaterScreen(vm,{ skater=false; nowPlaying=true })
                else NowPlayingScreen(vm,{ nowPlaying=false },{ skater=true; nowPlaying=false },{ trackOptions=it },{ track -> lyricsImportTarget=track; lyricsImporter.launch(arrayOf("text/plain","text/yaml","application/x-yaml","application/xml","text/xml","application/octet-stream")) })
            }
        }
    }
    trackOptions?.let { original ->
        val track=library.firstOrNull { it.id==original.id } ?: original
        TrackActions(vm,track,{ trackOptions=null },{ field,value -> browseField=field; browseValue=value; libraryPage="Songs"; tab=2; trackOptions=null; nowPlaying=false },{ t->
            val mime=t.mimeType.ifBlank { DiscoveryRepository.mimeForUrl(t.localUri) }
            val ext=runCatching { DiscoveryRepository.extensionForMime(mime) }.getOrElse { t.localUri.substringAfterLast('.').take(6).ifBlank { "audio" } }
            exportingAudio=t
            audioSaver.launch(AudioExportRequest(t.title.replace(Regex("[^\\p{L}\\p{N} _.-]"),"_").take(100)+".$ext",mime))
            trackOptions=null
        })
    }
    }
}

data class AudioExportRequest(val name:String,val mime:String)
class AudioExportContract:androidx.activity.result.contract.ActivityResultContract<AudioExportRequest,android.net.Uri?>() {
    override fun createIntent(context:android.content.Context,input:AudioExportRequest)=android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT)
        .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType(input.mime).putExtra(android.content.Intent.EXTRA_TITLE,input.name)
    override fun parseResult(resultCode:Int,intent:android.content.Intent?)=intent?.data?.takeIf { resultCode==android.app.Activity.RESULT_OK }
}

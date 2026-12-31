package app.afterhours.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.afterhours.data.UserSettings
import app.afterhours.BuildConfig
import kotlin.math.roundToLong

@Composable fun SettingSwitch(title:String,description:String,checked:Boolean,onChange:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end=16.dp)) { Text(title,style=MaterialTheme.typography.bodyLarge); if(description.isNotBlank()) Text(description,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=4.dp)) }
        Switch(checked=checked,onCheckedChange=onChange)
    }
}
@Composable fun SettingsScreen(vm:AppViewModel,onImport:()->Unit,onExport:()->Unit,onRestore:()->Unit,onNotifications:()->Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val cache by vm.cache.collectAsStateWithLifecycle()
    var clearReplay by remember { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(settings.theme) }
    var intensity by remember(settings.intensity) { mutableFloatStateOf(settings.intensity) }
    var glitchRateMode by rememberSaveable { mutableStateOf("Hz") }
    var glitchRateValue by remember(settings.glitchFrequencyMilliHz,glitchRateMode) {
        mutableFloatStateOf(if(glitchRateMode=="Hz") settings.glitchFrequencyMilliHz/1000f else if(settings.glitchFrequencyMilliHz>0) 1000f/settings.glitchFrequencyMilliHz else 2.7f)
    }
    var glitchDuration by remember(settings.glitchDurationMs) { mutableFloatStateOf(settings.glitchDurationMs.toFloat()) }
    var glitchRandomness by remember(settings.glitchRandomnessPercent) { mutableFloatStateOf(settings.glitchRandomnessPercent.toFloat()) }
    var glitchIntensity by remember(settings.glitchIntensity) { mutableFloatStateOf(settings.glitchIntensity) }
    var provider by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }
    var restoreConfirm by remember { mutableStateOf(false) }
    var customColor by remember { mutableStateOf(false) }
    var hex by remember { mutableStateOf("") }
    var jamendo by remember(settings.jamendoId) { mutableStateOf(settings.jamendoId) }
    var contact by remember(settings.musicBrainzContact) { mutableStateOf(settings.musicBrainzContact) }
    val uri=LocalUriHandler.current
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(22.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        item { Eyebrow("MAKE YOURSELF AT HOME"); Text("Settings",style=MaterialTheme.typography.headlineLarge) }
        item { SectionTitle("A different kind of night","Preview a theme, then make it yours.") }
        item { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Minimalist","Cyberpunk","Tokyo Ghoul","Minimalist Ivory").forEach { name->
            FilterChip(selected=preview==name,onClick={ preview=name },modifier=Modifier.fillMaxWidth(),label={ Text(when(name) { "Minimalist"->"01 / Minimalist — quiet & spacious"; "Cyberpunk"->"02 / Cyberpunk — signal & interference"; "Tokyo Ghoul"->"03 / Tokyo Ghoul inspired — ink & shadow"; else->"04 / Minimalist Ivory — light & refined" }) },leadingIcon={ Icon(when(name) { "Minimalist"->Icons.Rounded.Circle; "Cyberpunk"->Icons.Rounded.Memory; "Minimalist Ivory"->Icons.Rounded.WbSunny; else->Icons.Rounded.DarkMode },null,Modifier.size(18.dp)) })
        } } }
        item { AfterHoursTheme(settings.copy(theme=preview)) {
            Surface(shape=MaterialTheme.shapes.large,color=MaterialTheme.colorScheme.background,border=BorderStroke(1.dp,MaterialTheme.colorScheme.primary.copy(alpha=.35f)),modifier=Modifier.fillMaxWidth()) {
                Box {
                    Atmosphere(preview,Modifier.height(182.dp))
                    Column(Modifier.padding(20.dp)) { Eyebrow("$preview / LIVE PREVIEW"); Text("Stay for one more.",style=MaterialTheme.typography.headlineMedium); Row(Modifier.padding(top=14.dp),verticalAlignment=Alignment.CenterVertically) { Art("","AfterHours",Modifier.size(54.dp)); Column(Modifier.weight(1f).padding(start=14.dp)) { Text("City at 04:17",fontWeight=FontWeight.SemiBold); Text("AfterHours Originals",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }; Icon(Icons.Rounded.GraphicEq,null,tint=MaterialTheme.colorScheme.primary) } }
                }
            }
        } }
        item { Button(onClick={ vm.set("theme",preview) },modifier=Modifier.fillMaxWidth(),enabled=preview!=settings.theme) { Text(if(preview==settings.theme) "$preview is active" else "Apply $preview") } }
        item { SectionTitle("Your accent") }
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Theme" to 0L,"Lilac" to 0xFFCAB9E2L,"Steel" to 0xFF9DBBBEL,"Rose" to 0xFFD899A4L,"Sand" to 0xFFCFBC9FL,"Mint" to 0xFFA7C5B2L).forEach { (name,color)-> FilterChip(selected=settings.accent==color,onClick={ vm.set("accent",color) },label={ Text(name) },leadingIcon={ if(color!=0L) Icon(Icons.Rounded.Circle,null,tint=Color(color.toInt()),modifier=Modifier.size(12.dp)) }) }
        } }
        item { TextButton(onClick={ hex=""; customColor=true }) { Text("Custom accent color…") } }
        item { SettingSwitch("Visual effects","Short, controlled theme effects and achievement banners",settings.effects) { vm.set("effects",it) } }
        item { SectionTitle("Sound-reactive visualizer","NextGenVisualizer • RGB circle, wave and spectrum bars") }
        item { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Circle RGB","Aurora","Bars","Wave").chunked(2).forEach { pair ->
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { pair.forEach { name ->
                    FilterChip(selected=settings.visualizerMode==name,onClick={ vm.set("visualizerMode",name) },label={ Text(name) })
                } }
            }
            Text("Open Now Playing → Visualizer to see the effect. Audio capture is requested only if you enable it; Android requires audio access for this feature.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        } }
        item { Column { Text("Animation intensity • ${(intensity*100).toInt()}%",style=MaterialTheme.typography.bodyMedium); Slider(intensity,{ intensity=it },onValueChangeFinished={ vm.set("intensity",intensity) },enabled=settings.effects) } }
        item { Text("System reduced-motion settings and battery saver suppress decorative animation.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SectionTitle("Cyberpunk signal","Occasional random interference, only while the Cyberpunk theme is active.") }
        item { SettingSwitch("Random glitches","Independent screen-signal effects; audio and touch controls are unaffected.",settings.randomGlitches) { vm.set("randomGlitches",it) } }
        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            FilterChip(selected=glitchRateMode=="Hz" && settings.glitchFrequencyMilliHz>0,onClick={ glitchRateMode="Hz"; if(settings.glitchFrequencyMilliHz==0L) vm.set("glitchFrequencyMilliHz",370L) },label={ Text("Set in Hz") })
            FilterChip(selected=glitchRateMode=="Seconds" && settings.glitchFrequencyMilliHz>0,onClick={ glitchRateMode="Seconds"; if(settings.glitchFrequencyMilliHz==0L) vm.set("glitchFrequencyMilliHz",370L) },label={ Text("Set in seconds") })
            FilterChip(selected=settings.glitchFrequencyMilliHz==0L,onClick={ vm.set("glitchFrequencyMilliHz",0L) },label={ Text("Off") })
        } }
        item {
            val rateHz=if(glitchRateMode=="Hz") glitchRateValue else if(glitchRateValue>0f) 1f/glitchRateValue else 0f
            val averageSeconds=if(rateHz>0f) 1f/rateHz else 0f
            Column {
                Text(if(settings.glitchFrequencyMilliHz==0L) "Frequency • Off" else if(glitchRateMode=="Hz") "Frequency • ${"%.3f".format(java.util.Locale.ROOT,rateHz)} Hz  /  ${"%.2f".format(java.util.Locale.ROOT,averageSeconds)} s average" else "Average interval • ${"%.2f".format(java.util.Locale.ROOT,glitchRateValue)} s  /  ${"%.3f".format(java.util.Locale.ROOT,rateHz)} Hz",style=MaterialTheme.typography.bodyMedium)
                Slider(value=glitchRateValue,onValueChange={ glitchRateValue=it },valueRange=if(glitchRateMode=="Hz") 0f..1.5f else .6667f..1000f,onValueChangeFinished={
                    val hz=if(glitchRateMode=="Hz") glitchRateValue else if(glitchRateValue>0f) 1f/glitchRateValue else 0f
                    vm.set("glitchFrequencyMilliHz",(hz*1000f).roundToLong())
                },enabled=settings.randomGlitches && settings.glitchFrequencyMilliHz>0L)
                Text("100% timing randomness keeps this long-term average while varying the gaps. Zero Hz turns events off.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { Column {
            Text("Effect duration • ${glitchDuration.roundToLong()} ms",style=MaterialTheme.typography.bodyMedium)
            Slider(value=glitchDuration,onValueChange={ glitchDuration=it },valueRange=80f..1500f,onValueChangeFinished={ vm.set("glitchDurationMs",glitchDuration.roundToLong()) },enabled=settings.randomGlitches)
        } }
        item { Column {
            Text("Timing randomness • ${glitchRandomness.toInt()}%",style=MaterialTheme.typography.bodyMedium)
            Slider(value=glitchRandomness,onValueChange={ glitchRandomness=it },valueRange=0f..100f,onValueChangeFinished={ vm.set("glitchRandomnessPercent",glitchRandomness.roundToLong()) },enabled=settings.randomGlitches)
        } }
        item { Column {
            Text("Visual intensity • ${(glitchIntensity*100).toInt()}%",style=MaterialTheme.typography.bodyMedium)
            Slider(value=glitchIntensity,onValueChange={ glitchIntensity=it },onValueChangeFinished={ vm.set("glitchIntensity",glitchIntensity) },enabled=settings.randomGlitches)
        } }
        item { SettingSwitch("Reduced motion","Suppress decorative animation and random glitches",settings.reducedMotion) { vm.set("reducedMotion",it) } }
        item { Text("The scheduler pauses when AfterHours is not visible or the system is in battery saver / reduced-motion mode. Glitches never overlap; very short event gaps shorten the effect to keep the configured average rate.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SectionTitle("SmartPlay radio","A connected music trail: artist, album, your playlists and direct source suggestions.") }
        item { SettingSwitch("SmartPlay","Find a related next song after your manual queue. Online YouTube playback can discover songs beyond your library; offline mode stays local.",settings.smartAutoplay) { vm.set("smartAutoplay",it) } }
        item { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Adventurous","Stay close").forEach { mode ->
                FilterChip(selected=settings.smartPlayMode==mode,onClick={ vm.set("smartPlayMode",mode) },enabled=settings.smartAutoplay,label={ Text(mode) })
            }
        } }
        item { Text(if(settings.smartPlayMode=="Adventurous") "Adventurous: explore the playing source's related-song suggestions, favoring familiar artists." else "Stay close: only tracks with a known artist, album or playlist connection.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SettingSwitch("Avoid recently played","Keep the next choice fresh. SmartPlay stops if no suitable fresh track exists.",settings.avoidRecentlyPlayed) { vm.set("avoidRecentlyPlayed",it) } }
        item { SettingSwitch("Filter unsolicited versions","Skip likely remixes, slowed/sped-up edits, covers, and duplicate titles during autoplay.",settings.avoidUnsolicitedVariants) { vm.set("avoidUnsolicitedVariants",it) } }
        item { Text("SmartPlay doesn't infer musical genre or BPM when metadata is missing. It uses direct source recommendations as an adventurous signal, with same-artist and album matches preferred. It won't invent a related song just to keep playing.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SettingSwitch("Compact layout","Smaller rows with the same accessible controls",settings.compact) { vm.set("compact",it) } }
        item { SettingSwitch("AMOLED black","Use true black backgrounds",settings.amoled) { vm.set("amoled",it) } }
        item { SettingSwitch("Monochrome artwork","Desaturate covers in the Tokyo Ghoul inspired theme",settings.monochrome) { vm.set("monochrome",it) } }
        item { SettingSwitch("Haptic feedback","A small pulse when choosing music",settings.haptics) { vm.set("haptics",it) } }
        item { SettingSwitch("Achievement showcase","Show your latest milestone on Home",settings.showcase) { vm.set("showcase",it) } }
        item { SectionTitle("Data & storage") }
        item { SettingSwitch("Offline-only mode","Block online discovery, streaming, and new downloads",settings.offlineOnly) { vm.set("offlineOnly",it) } }
        item { SettingSwitch("Cache YouTube playback","Automatically keep streamed audio in your private replay cache. Fully cached songs work offline; turning this off stops new caching and keeps existing cache until cleared or evicted.",settings.personalYoutubeCache) { vm.set("personalYoutubeCache",it) } }
        item { SettingSwitch("Wi-Fi / unmetered downloads only","Existing jobs keep the network constraint chosen when queued",settings.wifiOnly) { vm.set("wifiOnly",it) } }
        item { Text("Online audio quality",style=MaterialTheme.typography.titleSmall); Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("Data saver" to "mp31","Higher quality" to "mp32").forEach { (label,value)->FilterChip(selected=settings.quality==value,onClick={ vm.set("quality",value) },label={ Text(label) }) } } }
        item { Hint("Permanent audio: ${bytes(storage)}. Replay cache: ${bytes(cache.bytes)} / ${bytes(cache.limitBytes)}. Artwork is separate, up to 96 MB.",Icons.Rounded.Storage) }
        item { Text("Automatic playback cache limit",style=MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                listOf(128L,256L,512L,1024L,2048L).forEach { mb->FilterChip(selected=settings.cacheLimitMb==mb,onClick={ vm.set("cacheLimitMb",mb) },label={ Text(if(mb>=1024) "${mb/1024} GB" else "$mb MB") }) }
            }
        }
        item { Text("Commons and enabled personal YouTube playback use this replay cache. Cached audio can be evicted at this limit; explicit permanent saves are protected.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { OutlinedButton(onClick={ clearReplay=true },enabled=cache.bytes>0,modifier=Modifier.fillMaxWidth()) { Text("Clear automatic replay cache…") } }
        item { OutlinedButton(onClick=vm::clearCache,modifier=Modifier.fillMaxWidth()) { Text("Clear cached artwork") } }
        item { SectionTitle("Library & backup") }
        item { OutlinedButton(onClick=onImport,modifier=Modifier.fillMaxWidth()) { Icon(Icons.Rounded.AudioFile,null); Text("Import audio files",Modifier.padding(start=10.dp)) } }
        item { OutlinedButton(onClick=onExport,modifier=Modifier.fillMaxWidth()) { Text("Export library, playlists & statistics") } }
        item { OutlinedButton(onClick={ restoreConfirm=true },modifier=Modifier.fillMaxWidth()) { Text("Restore a local backup") } }
        item { Text("Backups contain metadata and listening history, not audio. Keep your music files separately. Repeated restores merge by stable IDs without adding duplicate plays.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SectionTitle("Providers & system") }
        item { OutlinedButton(onClick={ provider=true },modifier=Modifier.fillMaxWidth()) { Text("Music source information") } }
        item { OutlinedButton(onClick=onNotifications,modifier=Modifier.fillMaxWidth()) { Text("Allow download notifications") } }
        item { TextButton(onClick={ about=true },modifier=Modifier.fillMaxWidth()) { Text("About AfterHours • ${BuildConfig.VERSION_NAME}") } }
        item { Text("Your music. Your late nights.\nNo account. No ads. No listening-history uploads.",Modifier.fillMaxWidth().padding(vertical=20.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=androidx.compose.ui.text.style.TextAlign.Center) }
    }
    if(clearReplay) AlertDialog(onDismissRequest={ clearReplay=false },title={ Text("Clear automatic replay cache?") },text={ Text("Playback will stop. Permanent saves, imported audio, playlists, and achievements remain.") },confirmButton={ TextButton(onClick={ clearReplay=false;vm.clearReplayCache() }) { Text("Clear cache") } },dismissButton={ TextButton(onClick={ clearReplay=false }) { Text("Cancel") } })
    if(customColor) AlertDialog(onDismissRequest={ customColor=false },title={ Text("Custom accent") },text={ Column { OutlinedTextField(hex,{ hex=it.filter { c->c.isDigit() || c.lowercaseChar() in 'a'..'f' }.take(6) },label={ Text("Hex color, e.g. C5A9D9") },prefix={ Text("#") },singleLine=true); Text("Dark accents are lightened to keep text readable.",style=MaterialTheme.typography.bodySmall) } },confirmButton={ TextButton(onClick={ vm.set("accent",0xFF000000L+hex.toLong(16)); customColor=false },enabled=hex.length==6) { Text("Apply") } },dismissButton={ TextButton(onClick={ customColor=false }) { Text("Cancel") } })
    if(provider) AlertDialog(onDismissRequest={ provider=false },title={ Text("Online music sources") },text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("YouTube: an unofficial NewPipeExtractor v0.26.5 adapter for public online search and audio. No account, developer key, private credentials, or public proxy instance is required. Availability depends on upstream access.",style=MaterialTheme.typography.bodySmall)
        Text("YouTube replay caching is enabled by default in this personal build and can be changed under Data & storage. This local setting does not establish provider authorization: YouTube's terms restrict retaining content outside authorized features. Permanent saving and file export stay disabled for this source.",style=MaterialTheme.typography.bodySmall)
        Text("Audius: public creator-upload streaming. Gated tracks are excluded. Third-party retained cache/download authorization is unresolved, so it streams only.",style=MaterialTheme.typography.bodySmall)
        Text("Commons: recognized freely licensed recordings. Eligible audio caches automatically; Keep offline creates a separate permanent copy.",style=MaterialTheme.typography.bodySmall)
        TextButton(onClick={ uri.openUri("https://github.com/TeamNewPipe/NewPipeExtractor") }) { Text("Public adapter source & license") }
        TextButton(onClick={ uri.openUri("https://docs.audius.co/api/") }) { Text("Audius documentation") }
    } },confirmButton={ TextButton(onClick={ provider=false }) { Text("Done") } },dismissButton={ TextButton(onClick={ provider=false }) { Text("Cancel") } })
    if(restoreConfirm) AlertDialog(onDismissRequest={ restoreConfirm=false },title={ Text("Restore a backup?") },text={ Text("Playback will pause and the queue will clear before restoring. Your library and statistics will merge with the backup. Audio files are not included.") },confirmButton={ TextButton(onClick={ restoreConfirm=false; onRestore() }) { Text("Choose backup") } },dismissButton={ TextButton(onClick={ restoreConfirm=false }) { Text("Cancel") } })
    if(about) AlertDialog(onDismissRequest={ about=false },title={ Text("AfterHours / ${BuildConfig.VERSION_NAME}") },text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("An independent Android music player with online discovery and eligible automatic replay cache.")
        Text("Original procedural ambient studies: City at 04:17 and Last Train Home, released as CC0. No third-party samples.",style=MaterialTheme.typography.bodySmall)
        Text("GPL-3.0-or-later distribution including NewPipeExtractor. Built with Kotlin, Jetpack Compose, Media3, Room, DataStore, WorkManager, Retrofit, OkHttp, and Coil. Online content belongs to its respective creators. Each recording retains its source and license.",style=MaterialTheme.typography.bodySmall)
        Text("Tokyo Ghoul inspired is an original ink-and-crimson interface. No characters, logos, anime art, or franchise assets are included.",style=MaterialTheme.typography.bodySmall)
        Text("Lyrics use LRCLIB when online and local or imported LRC files offline. Party Mode is direct local-network streaming and needs two-phone testing. Smart Autoplay ranks songs already in your library. Crossfade, embedded file-tag writing, Android Auto browsing, and cloud sync are not included.",style=MaterialTheme.typography.bodySmall)
    } },confirmButton={ TextButton(onClick={ about=false }) { Text("Close") } })
}

package app.afterhours

import android.app.Application
import androidx.room.Room
import app.afterhours.achievements.AchievementEngine
import app.afterhours.data.*
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import app.afterhours.playback.AudioCache
import app.afterhours.catalog.YoutubeMediaTransport
import app.afterhours.lyrics.LyricsRepository
import app.afterhours.party.PartyCoordinator

class AfterHoursApp : Application(), ImageLoaderFactory {
    lateinit var graph: AppGraph; private set
    override fun onCreate() { super.onCreate(); graph=AppGraph(this) }
    override fun newImageLoader() = ImageLoader.Builder(this).okHttpClient(graph.http)
        .diskCache { DiskCache.Builder().directory(File(cacheDir,"covers")).maxSizeBytes(96L*1024*1024).build() }
        .crossfade(180).build()
}
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
class AppGraph(val app: Application,httpOverride:OkHttpClient?=null,databaseName:String="afterhours.db",cacheDirectory:String="replay-cache",testConnection:(()->Boolean)?=null) {
    val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
    val db=Room.databaseBuilder(app,MusicDatabase::class.java,databaseName).addMigrations(MIGRATION_1_2).build()
    val dao=db.dao()
    val settings=SettingsStore(app)
    val network=NetworkMonitor(app,testConnection)
    @Volatile var offlineGate=false
    val http=httpOverride ?: OkHttpClient.Builder().connectTimeout(20,TimeUnit.SECONDS).readTimeout(40,TimeUnit.SECONDS).followSslRedirects(false)
        .addInterceptor { chain ->
            val url=chain.request().url
            val partyArtwork=url.scheme=="http" && chain.request().header("X-AfterHours-Party")=="1" &&
                url.encodedPath.matches(Regex("/art/[A-Fa-f0-9]{48}")) && runCatching {
                    val address=java.net.InetAddress.getByName(url.host)
                    address.isSiteLocalAddress || address.isLinkLocalAddress
                }.getOrDefault(false)
            if(offlineGate && !partyArtwork) throw java.io.IOException("Offline-only mode is enabled")
            require(url.isHttps || partyArtwork) { "Only HTTPS and authenticated local party artwork are allowed" }
            chain.proceed(chain.request().newBuilder().apply { if(chain.request().header("User-Agent")==null) header("User-Agent","AfterHours/${BuildConfig.VERSION_NAME} (Android music player)") }.build())
        }.build()
    val youtubeMediaHttp by lazy { http.newBuilder().addInterceptor(YoutubeMediaTransport()).build() }
    val discovery=DiscoveryRepository(http)
    val repository=MusicRepository(app,db)
    val lyrics=LyricsRepository(app,http)
    val party=PartyCoordinator(app,dao)
    val partyHttp=OkHttpClient.Builder().connectTimeout(4,TimeUnit.SECONDS).readTimeout(0,TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true).build()
    val audioCache=AudioCache(app,dao,scope,cacheDirectory)
    val achievements=AchievementEngine(dao)
    val ready=scope.async { repository.seed(); achievements.evaluate() }
    init { scope.launch { settings.flow.collect { s->offlineGate=s.offlineOnly;audioCache.setLimit(s.cacheLimitMb) } } }
}

package app.afterhours

import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.afterhours.data.*
import app.afterhours.playback.PlaybackDataSource
import app.afterhours.playback.mediaItem
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.*
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Actual Media3 production reader and decoder, against a controlled TLS media endpoint. */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
class YoutubePlaybackTransportTest {
    private lateinit var graph:AppGraph
    private lateinit var app:AfterHoursApp
    private lateinit var server:MockWebServer
    private lateinit var client:OkHttpClient
    private lateinit var track:TrackEntity
    private lateinit var bytes:ByteArray
    private lateinit var name:String
    private var wasOffline=false
    private var wasCache=true
    private val attempts=AtomicInteger()
    @Volatile private var rejectNetwork=false
    @Before fun setup()=runBlocking {
        dismissSlowEmulatorSystemDialog()
        app=ApplicationProvider.getApplicationContext();name="youtube-transport-"+UUID.randomUUID()
        bytes=InstrumentationRegistry.getInstrumentation().context.assets.open("cache-fixture.m4a").use { it.readBytes() }
        val cert=HeldCertificate.Builder().commonName("fixture.googlevideo.com").addSubjectAlternativeName("fixture.googlevideo.com").build()
        val tls=HandshakeCertificates.Builder().heldCertificate(cert).build()
        val trust=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        server=MockWebServer().apply {
            useHttps(tls.sslSocketFactory(),false)
            dispatcher=object:Dispatcher() {
                override fun dispatch(request:RecordedRequest):MockResponse {
                    if(request.method!="POST" || !request.body.readByteArray().contentEquals(byteArrayOf(0x78,0))) return MockResponse().setResponseCode(400)
                    val range=request.getHeader("Range")?.removePrefix("bytes=")?.split('-')
                    val start=range?.getOrNull(0)?.toIntOrNull() ?: 0
                    if(start>=bytes.size) return MockResponse().setResponseCode(416).setHeader("Content-Range","bytes */${bytes.size}")
                    val end=(range?.getOrNull(1)?.toIntOrNull() ?: bytes.lastIndex).coerceAtMost(bytes.lastIndex)
                    return MockResponse().setResponseCode(if(range==null) 200 else 206)
                        .setHeader("Content-Type","audio/mp4").setHeader("Accept-Ranges","bytes")
                        .apply { if(range!=null) setHeader("Content-Range","bytes $start-$end/${bytes.size}") }
                        .setBody(Buffer().write(bytes.copyOfRange(start,end+1)))
                }
            };start()
        }
        client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).dns(object:Dns { override fun lookup(hostname:String)=listOf(InetAddress.getByName("127.0.0.1")) })
            .sslSocketFactory(trust.sslSocketFactory(),trust.trustManager).addInterceptor { chain ->
                attempts.incrementAndGet()
                if(rejectNetwork) throw java.io.IOException("ALL NETWORK REJECTED BY TEST")
                chain.proceed(chain.request())
            }.build()
        graph=AppGraph(app,client,"$name.db",name) { !rejectNetwork }
        val settings=graph.settings.flow.first();wasOffline=settings.offlineOnly;wasCache=settings.personalYoutubeCache
        graph.settings.set("offlineOnly",false);graph.settings.set("personalYoutubeCache",true);graph.ready.await()
        track=TrackEntity("youtube:$name","Original transport test tone",artist="AfterHours fixture",durationMs=6000,source="YOUTUBE",sourceUrl="https://www.youtube.com/watch?v=fixture",cachePermission="RESTRICTED",savePermission="RESTRICTED")
        graph.dao.putTrack(track)
        val url=server.url("/videoplayback?c=WEB").newBuilder().host("fixture.googlevideo.com").build().toString()
        graph.dao.putAsset(AudioAssetEntity(name,track.id,"m4a-128","fixture",url,"audio/mp4","m4a",System.currentTimeMillis()+3600_000,"RESTRICTED","RESTRICTED"))
    }
    @After fun cleanup()=runBlocking {
        graph.settings.set("offlineOnly",wasOffline);graph.settings.set("personalYoutubeCache",wasCache);graph.scope.coroutineContext[Job]?.cancelAndJoin()
        graph.audioCache.cache.release();graph.db.close();app.deleteDatabase("$name.db");File(app.filesDir,name).deleteRecursively()
        server.shutdown();client.connectionPool.evictAll();client.dispatcher.executorService.shutdown()
    }
    private fun read(position:Long,length:Long=androidx.media3.common.C.LENGTH_UNSET.toLong()):ByteArray {
        val source=PlaybackDataSource(graph)
        return try {
            source.open(DataSpec.Builder().setUri(track.mediaItem().localConfiguration!!.uri).setPosition(position).setLength(length).build())
            val out=ByteArrayOutputStream();val buffer=ByteArray(4096)
            while(true) { val n=source.read(buffer,0,buffer.size);if(n<0) break;out.write(buffer,0,n) };out.toByteArray()
        } finally { source.close() }
    }
    private suspend fun reopen() {
        graph.scope.coroutineContext[Job]?.cancelAndJoin();graph.audioCache.cache.release();graph.db.close()
        graph=AppGraph(app,client,"$name.db",name) { !rejectNetwork };graph.ready.await()
    }
    private suspend fun expireRemoteAsset() {
        val a=graph.dao.assets(track.id).first()
        graph.dao.putAsset(a.copy(streamUrl="https://expired.invalid/audio",expiresAt=0))
        track=track.copy(sourceUrl="https://expired.invalid/source")
        graph.dao.putTrack(track)
    }
    @Test fun disabledPersonalCacheKeepsTransportStreamingOnly()=runBlocking {
        graph.settings.set("personalYoutubeCache",false)
        assertArrayEquals(bytes,read(0))
        assertArrayEquals(bytes.copyOfRange(2048,4096),read(2048,2048))
        assertArrayEquals(bytes.takeLast(512).toByteArray(),read(bytes.size-512L))
        val requests=(1..3).map { server.takeRequest(5,TimeUnit.SECONDS) ?: error("Expected uncached media request") }
        assertTrue(requests.all { it.method=="POST" && it.getHeader("Origin")=="https://www.youtube.com" })
        assertEquals("bytes=2048-4095",requests[1].getHeader("Range"))
        assertEquals("bytes=${bytes.size-512}-",requests[2].getHeader("Range"))
        assertNull(graph.audioCache.completeAsset(track.id));assertEquals(0L,graph.audioCache.cache.cacheSpace)
    }
    @Test fun partialRangesStayPartialAndCompleteCacheSurvivesExpiryAndReopenWithoutHttp()=runBlocking {
        assertArrayEquals(bytes.copyOfRange(2048,4096),read(2048,2048))
        assertArrayEquals(bytes.takeLast(512).toByteArray(),read(bytes.size-512L))
        assertNull(graph.audioCache.completeAsset(track.id))
        val first=server.takeRequest(5,TimeUnit.SECONDS)!!;val footer=server.takeRequest(5,TimeUnit.SECONDS)!!
        assertEquals("POST",first.method);assertEquals("bytes=2048-4095",first.getHeader("Range"))
        assertEquals("POST",footer.method);assertEquals("bytes=${bytes.size-512}-",footer.getHeader("Range"))
        rejectNetwork=true;graph.settings.set("offlineOnly",true)
        val partialAttempts=attempts.get()
        try { read(0);fail("Partial audio must fail locally") } catch(e:java.io.IOException) { assertTrue(e.message.orEmpty().contains("fully cached")) }
        assertEquals(partialAttempts,attempts.get())
        rejectNetwork=false;graph.settings.set("offlineOnly",false)
        assertArrayEquals(bytes,read(0));assertNotNull(graph.audioCache.completeAsset(track.id))
        assertEquals(bytes.size.toLong(),graph.audioCache.cache.cacheSpace)
        expireRemoteAsset();graph.settings.set("personalYoutubeCache",false)
        rejectNetwork=true;graph.settings.set("offlineOnly",true)
        val completeAttempts=attempts.get();reopen()
        listOf(0L,bytes.size/2L,bytes.size-512L).forEach { offset -> assertArrayEquals(bytes.copyOfRange(offset.toInt(),bytes.size),read(offset)) }
        assertEquals(completeAttempts,attempts.get())
        assertEquals("RESTRICTED",graph.dao.assets(track.id).first().cachePermission)
    }
    @Test fun productionStreamingThenReopenedPlayerDecodesAndSeeksWithAllNetworkRejected()=runBlocking {
        suspend fun createPlayer()=withContext(Dispatchers.Main) {
            ExoPlayer.Builder(app).setMediaSourceFactory(DefaultMediaSourceFactory(DataSource.Factory { PlaybackDataSource(graph) })).build().apply {
                volume=0f;setMediaItem(track.mediaItem());prepare();play()
            }
        }
        suspend fun ended(player:ExoPlayer) {
            withTimeout(90_000) { while(!withContext(Dispatchers.Main) { player.playbackState==Player.STATE_ENDED }) {
                withContext(Dispatchers.Main) { player.playerError?.let { throw it } };delay(100)
            } }
        }
        var current:ExoPlayer?=null
        try {
            val streamed=createPlayer();current=streamed;ended(streamed)
            assertTrue(withContext(Dispatchers.Main) { (streamed.audioDecoderCounters?.renderedOutputBufferCount ?: 0)>0 })
            assertNotNull(graph.audioCache.completeAsset(track.id));assertTrue(server.requestCount>0)
            withContext(Dispatchers.Main) { streamed.release() };current=null
            expireRemoteAsset();rejectNetwork=true;graph.settings.set("offlineOnly",true)
            val before=attempts.get();reopen()
            val offline=createPlayer();current=offline
            withTimeout(60_000) { while(!withContext(Dispatchers.Main) { offline.isPlaying && offline.currentPosition>200 }) {
                withContext(Dispatchers.Main) { offline.playerError?.let { throw it } };delay(100)
            } }
            withContext(Dispatchers.Main) { offline.seekTo(3000) };ended(offline)
            assertTrue(withContext(Dispatchers.Main) { (offline.audioDecoderCounters?.renderedOutputBufferCount ?: 0)>0 })
            assertEquals(before,attempts.get())
        } finally { current?.let { player -> withContext(Dispatchers.Main) { player.release() } } }
    }
    @Test fun evictionAndClearRemoveYoutubeOfflineAvailability()=runBlocking {
        read(0);assertNotNull(graph.audioCache.completeAsset(track.id))
        val old=track;val asset=graph.dao.assets(track.id).first()
        graph.audioCache.setQuotaBytes(bytes.size+512L)
        track=track.copy(id=track.id+"-second");graph.dao.putTrack(track)
        graph.dao.putAsset(asset.copy(cacheKey=asset.cacheKey+"-second",trackId=track.id))
        read(0);graph.audioCache.refresh()
        assertNull(graph.audioCache.completeAsset(old.id));assertNotNull(graph.audioCache.completeAsset(track.id))
        assertTrue(graph.audioCache.cache.cacheSpace<=bytes.size+512L)
        graph.audioCache.clear();assertNull(graph.audioCache.completeAsset(track.id));assertEquals(0L,graph.audioCache.cache.cacheSpace)
        rejectNetwork=true;graph.settings.set("offlineOnly",true);val before=attempts.get()
        try { read(0);fail("Cleared cache must fail locally") } catch(e:java.io.IOException) { assertTrue(e.message.orEmpty().contains("fully cached")) }
        assertEquals(before,attempts.get())
    }
}

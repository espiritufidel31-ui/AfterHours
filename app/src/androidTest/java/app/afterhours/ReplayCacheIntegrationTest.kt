package app.afterhours

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.datasource.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.*
import androidx.work.testing.TestListenableWorkerBuilder
import app.afterhours.data.*
import app.afterhours.downloads.AudioDownloadWorker
import app.afterhours.playback.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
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
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.net.Proxy
import java.net.InetSocketAddress
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** Real HTTPS ranges + the production Media3 data source/cache, with an original CC0 test tone. */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
class ReplayCacheIntegrationTest {
    private lateinit var app:AfterHoursApp
    private lateinit var graph:AppGraph
    private lateinit var server:MockWebServer
    private lateinit var client:OkHttpClient
    private lateinit var bytes:ByteArray
    private lateinit var track:TrackEntity
    private lateinit var name:String
    private val attempts=AtomicInteger()
    @Volatile private var rejectNetwork=false
    private var oldOffline=false

    @Before fun setup()=runBlocking {
        dismissSlowEmulatorSystemDialog()
        app=ApplicationProvider.getApplicationContext()
        name="replay-test-"+UUID.randomUUID()
        bytes=InstrumentationRegistry.getInstrumentation().context.assets.open("cache-fixture.m4a").use { it.readBytes() }
        val cert=HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost").build()
        val serverCert=HandshakeCertificates.Builder().heldCertificate(cert).build()
        val trust=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        server=MockWebServer().apply {
            useHttps(serverCert.sslSocketFactory(),false)
            dispatcher=object:Dispatcher() {
                override fun dispatch(request:RecordedRequest):MockResponse {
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
        client=OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(),trust.trustManager)
            .addInterceptor { chain->attempts.incrementAndGet();if(rejectNetwork) throw java.io.IOException("NETWORK REJECTED BY TEST");chain.proceed(chain.request().newBuilder().apply { if(chain.request().header("User-Agent")==null) header("User-Agent","AfterHours/0.2 (Android music player)") }.build()) }.build()
        graph=AppGraph(app,client,"$name.db",name) { !rejectNetwork }
        oldOffline=graph.settings.flow.first().offlineOnly
        graph.settings.set("offlineOnly",false);graph.ready.await()
        // Test injection only; no fixture result or test URL is in the production catalog.
        track=TrackEntity("commons:$name","Original CC0 integration tone",artist="AfterHours test fixture",durationMs=6000,streamUrl=server.url("/tone.m4a").toString(),source="COMMONS",license="CC0",licenseUrl="https://creativecommons.org/publicdomain/zero/1.0/",mimeType="audio/mp4",mediaVersion="tone-v1",cachePermission="ALLOWED",savePermission="ALLOWED",downloadAllowed=true,inLibrary=true)
        graph.dao.putTrack(track)
    }
    @After fun cleanup()=runBlocking {
        graph.settings.set("offlineOnly",oldOffline)
        graph.scope.coroutineContext[Job]?.cancelAndJoin()
        graph.audioCache.cache.release();graph.db.close()
        app.deleteDatabase("$name.db");File(app.filesDir,name).deleteRecursively()
        server.shutdown();client.dispatcher.executorService.shutdown()
        val key=java.security.MessageDigest.getInstance("SHA-256").digest(track.id.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
        graph.repository.audioDirectory.listFiles()?.filter { it.name.startsWith("download-$key") }?.forEach { it.delete() }
        Unit
    }
    private fun read(position:Long=0):ByteArray {
        val ds=PlaybackDataSource(graph)
        try {
            ds.open(DataSpec.Builder().setUri(track.mediaItem().localConfiguration!!.uri).setPosition(position).build())
            val output=ByteArrayOutputStream();val buffer=ByteArray(4096)
            while(true) { val n=ds.read(buffer,0,buffer.size);if(n<0) break;output.write(buffer,0,n) }
            return output.toByteArray()
        } finally { ds.close() }
    }
    @Test fun partialAndSeekToEndNeverBecomeOfflineReady()=runBlocking {
        assertArrayEquals(bytes.takeLast(512).toByteArray(),read(bytes.size-512L))
        assertNull(graph.audioCache.completeAsset(track.id))
        rejectNetwork=true;graph.settings.set("offlineOnly",true)
        val before=attempts.get()
        try { read();fail("Partial cache must fail locally") } catch(expected:java.io.IOException) { assertTrue(expected.message.orEmpty().contains("fully cached")) }
        assertEquals(before,attempts.get())
    }
    @Test fun completeReplaySeeksExpiredUrlAndCacheReopenUseZeroNetwork()=runBlocking {
        assertArrayEquals(bytes,read())
        val asset=graph.audioCache.completeAsset(track.id) ?: error("Real byte ranges weren't complete")
        graph.dao.putAsset(asset.copy(streamUrl="https://expired.invalid/audio",expiresAt=0))
        graph.dao.putTrack(track.copy(streamUrl="https://expired.invalid/audio"))
        rejectNetwork=true;graph.settings.set("offlineOnly",true)
        val before=attempts.get()
        listOf(0L,bytes.size/2L,bytes.size-512L,0L).forEach { offset->assertArrayEquals(bytes.copyOfRange(offset.toInt(),bytes.size),read(offset)) }
        graph.scope.coroutineContext[Job]?.cancelAndJoin();graph.audioCache.cache.release();graph.db.close()
        graph=AppGraph(app,client,"$name.db",name) { false };graph.ready.await()
        assertArrayEquals(bytes,read());assertEquals(before,attempts.get())
    }
    @Test fun streamingThenOfflineReplayDecodeThroughProductionDataSource()=runBlocking {
        val player=withContext(Dispatchers.Main) {
            ExoPlayer.Builder(app).setMediaSourceFactory(DefaultMediaSourceFactory(DataSource.Factory { PlaybackDataSource(graph) })).build().apply {
                volume=0f;setMediaItem(track.mediaItem());prepare();play()
            }
        }
        suspend fun ended() { withTimeout(35_000) { while(!withContext(Dispatchers.Main) { player.playbackState==Player.STATE_ENDED }) { withContext(Dispatchers.Main) { player.playerError?.let { throw it } };delay(100) } } }
        try {
            ended()
            assertNotNull(graph.audioCache.completeAsset(track.id))
            rejectNetwork=true;graph.settings.set("offlineOnly",true)
            val before=attempts.get()
            withContext(Dispatchers.Main) { player.seekTo(0);player.prepare();player.play() }
            withTimeout(10_000) { while(!withContext(Dispatchers.Main) { player.isPlaying && player.currentPosition>200 }) delay(100) }
            withContext(Dispatchers.Main) { player.seekTo(3000) }
            ended()
            assertEquals(before,attempts.get())
            assertTrue(withContext(Dispatchers.Main) { (player.audioDecoderCounters?.renderedOutputBufferCount ?: 0)>0 })
        } finally { withContext(Dispatchers.Main) { player.release() } }
    }
    @Test fun permanentPromotionSurvivesCacheClearAndExportsRealM4a()=runBlocking {
        read();assertNotNull(graph.audioCache.completeAsset(track.id))
        rejectNetwork=true;graph.settings.set("offlineOnly",true)
        val before=attempts.get()
        val worker=TestListenableWorkerBuilder<AudioDownloadWorker>(app).setInputData(workDataOf("trackId" to track.id))
            .setWorkerFactory(object:WorkerFactory() {
                override fun createWorker(context:Context,workerClassName:String,workerParameters:WorkerParameters):ListenableWorker = AudioDownloadWorker(context,workerParameters,graph)
            }).build()
        assertEquals(ListenableWorker.Result.success(),worker.doWork())
        val saved=graph.dao.track(track.id)!!
        assertTrue(saved.localUri.endsWith(".m4a"));assertEquals("audio/mp4",saved.mimeType)
        graph.audioCache.clear()
        assertNull(graph.audioCache.completeAsset(track.id));assertArrayEquals(bytes,read())
        val target=File(app.cacheDir,"$name.m4a")
        try { graph.repository.exportAudio(saved,Uri.fromFile(target));assertArrayEquals(bytes,target.readBytes()) } finally { target.delete() }
        assertEquals(before,attempts.get())
    }
    @Test fun evictionUpdatesCompletenessAndProtectsPermanentFiles()=runBlocking {
        read();assertNotNull(graph.audioCache.completeAsset(track.id))
        val kept=File(graph.repository.audioDirectory,"$name.m4a").apply { writeBytes(bytes) }
        try {
            graph.audioCache.setQuotaBytes(bytes.size+512L)
            track=track.copy(id=track.id+"-second",mediaVersion="tone-v2")
            graph.dao.putTrack(track);read();graph.audioCache.refresh()
            assertTrue(graph.audioCache.state.value.bytes<=bytes.size+512L)
            assertTrue(kept.exists());assertArrayEquals(bytes,kept.readBytes())
        } finally { kept.delete() }
    }
    @Test fun liveCommonsSearchStreamingAndNetworkRejectedReplay()=runBlocking {
        val port=InstrumentationRegistry.getArguments().getString("sourceProxyPort")?.toIntOrNull()
        org.junit.Assume.assumeTrue("Live source probe needs an explicitly configured test connection",port!=null)
        graph.scope.coroutineContext[Job]?.cancelAndJoin();graph.audioCache.cache.release();graph.db.close()
        val cert=InstrumentationRegistry.getInstrumentation().context.assets.open("build-proxy-ca.pem").use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }
        val trust=HandshakeCertificates.Builder().addPlatformTrustedCertificates().addTrustedCertificate(cert).build()
        client=OkHttpClient.Builder().proxy(Proxy(Proxy.Type.HTTP,InetSocketAddress("10.0.2.2",port!!)))
            .sslSocketFactory(trust.sslSocketFactory(),trust.trustManager)
            .addInterceptor { chain->attempts.incrementAndGet();if(rejectNetwork) throw java.io.IOException("NETWORK REJECTED BY TEST");chain.proceed(chain.request().newBuilder().apply { if(chain.request().header("User-Agent")==null) header("User-Agent","AfterHours/0.2 (Android music player)") }.build()) }.build()
        graph=AppGraph(app,client,"$name.db",name) { !rejectNetwork };graph.ready.await()
        val publicMusic=graph.discovery.search("Saturn Sleeping At Last","YouTube (unofficial)","Songs",graph.settings.flow.first())
        assertTrue("Public Android catalog search must return the requested title/uploader",publicMusic.tracks.any { it.title.equals("Saturn",true) && it.artist.contains("Sleeping At Last",true) })
        val results=graph.discovery.search("Piano-phrase","Commons","Songs",graph.settings.flow.first())
        track=results.tracks.firstOrNull { it.sourceUrl.contains("Piano-phrase.wav") } ?: error("Expected freely licensed public test recording is unavailable; do not substitute another recording")
        assertTrue(SourcePolicy.canCache(track));graph.dao.putTrack(track)
        val player=withContext(Dispatchers.Main) {
            ExoPlayer.Builder(app).setMediaSourceFactory(DefaultMediaSourceFactory(DataSource.Factory { PlaybackDataSource(graph) })).build().apply {
                volume=0f;setMediaItem(track.mediaItem());prepare();play()
            }
        }
        suspend fun ended() { withTimeout(60_000) { while(!withContext(Dispatchers.Main) { player.playbackState==Player.STATE_ENDED }) { withContext(Dispatchers.Main) { player.playerError?.let { throw it } };delay(100) } } }
        try {
            ended();assertNotNull(graph.audioCache.completeAsset(track.id))
            rejectNetwork=true;graph.settings.set("offlineOnly",true)
            val before=attempts.get()
            withContext(Dispatchers.Main) { player.seekTo(0);player.prepare();player.play() }
            ended();assertEquals(before,attempts.get())
        } finally { withContext(Dispatchers.Main) { player.release() } }
    }
}

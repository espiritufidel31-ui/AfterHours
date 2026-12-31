package app.afterhours

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.afterhours.data.UserSettings
import app.afterhours.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID

/** Optional live check: types the user's title into the production screen with empty ID settings. */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
class YoutubeSearchUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun titleOnlySearchFindsRosaWaltonWithoutDeveloperId()=runBlocking {
        dismissSlowEmulatorSystemDialog()
        val port=InstrumentationRegistry.getArguments().getString("sourceProxyPort")?.toIntOrNull()
        Assume.assumeTrue("Live test requires explicitly supplied network configuration",port!=null)
        val app=ApplicationProvider.getApplicationContext<AfterHoursApp>()
        val cert=InstrumentationRegistry.getInstrumentation().context.assets.open("build-proxy-ca.pem").use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }
        val trust=HandshakeCertificates.Builder().addPlatformTrustedCertificates().addTrustedCertificate(cert).build()
        val client=OkHttpClient.Builder().proxy(Proxy(Proxy.Type.HTTP,InetSocketAddress("10.0.2.2",port!!)))
            .sslSocketFactory(trust.sslSocketFactory(),trust.trustManager)
            .addInterceptor { chain->chain.proceed(chain.request().newBuilder().apply {
                if(chain.request().header("User-Agent")==null) header("User-Agent","AfterHours/${BuildConfig.VERSION_NAME} (Android music player)")
            }.build()) }.build()
        val name="youtube-search-"+UUID.randomUUID()
        val graph=AppGraph(app,client,"$name.db",name) { true }
        val original=graph.settings.flow.first()
        val store=ViewModelStore()
        try {
            graph.settings.set("offlineOnly",false);graph.settings.set("jamendoId","");graph.settings.set("musicBrainzContact","")
            graph.ready.await()
            val vm=withContext(Dispatchers.Main) {
                ViewModelProvider(store,object:ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST") override fun <T:androidx.lifecycle.ViewModel> create(modelClass:Class<T>):T = AppViewModel(app,graph) as T
                })[AppViewModel::class.java]
            }
            compose.setContent {
                AfterHoursTheme(UserSettings(effects=false)) {
                    CompositionLocalProvider(LocalAllowOnlineArtwork provides false) { SearchScreen(vm,{ _,_-> },{}) }
                }
            }
            compose.onNodeWithText("YouTube search needs no account or developer ID.").assertExists()
            compose.onNodeWithText("AFTERHOURS ${BuildConfig.VERSION_NAME}",ignoreCase=true).assertExists()
            compose.onNodeWithText("Songs, artists, albums…").performTextInput("I really want to stay at your house")
            compose.waitUntil(120_000) { vm.search.value.error!=null || vm.search.value.results.tracks.isNotEmpty() }
            val state=vm.search.value
            assertNull("Actual source search error: ${state.error}",state.error)
            val found=state.results.tracks.firstOrNull { it.title.contains("I Really Want to Stay at Your House",true) && it.artist.contains("Rosa Walton",true) }
                ?: error("Requested recording missing: ${state.results.tracks.map { it.title+" / "+it.artist }}")
            assertEquals("YOUTUBE",found.source)
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(found.title))
            compose.onAllNodesWithText(found.title).onFirst().assertIsDisplayed()
            assertTrue(graph.settings.flow.first().jamendoId.isBlank())
            println("LIVE_TITLE_SEARCH_MATCH: ${found.id} | ${found.title} | ${found.artist}")
        } finally {
            withContext(Dispatchers.Main) { store.clear() }
            graph.settings.set("offlineOnly",original.offlineOnly);graph.settings.set("jamendoId",original.jamendoId);graph.settings.set("musicBrainzContact",original.musicBrainzContact)
            graph.scope.coroutineContext[Job]?.cancelAndJoin();graph.audioCache.cache.release();graph.db.close()
            app.deleteDatabase("$name.db");File(app.filesDir,name).deleteRecursively()
            client.connectionPool.evictAll();client.dispatcher.executorService.shutdown()
        }
    }
}

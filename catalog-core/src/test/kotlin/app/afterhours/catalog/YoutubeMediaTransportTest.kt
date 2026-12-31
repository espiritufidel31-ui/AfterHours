package app.afterhours.catalog

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

/** Real TLS requests: transport must preserve Media3 byte offsets and avoid auth retries. */
class YoutubeMediaTransportTest {
    private lateinit var server:MockWebServer
    private lateinit var client:OkHttpClient
    @Before fun setup() {
        val cert=HeldCertificate.Builder().commonName("fixture.googlevideo.com")
            .addSubjectAlternativeName("fixture.googlevideo.com").addSubjectAlternativeName("localhost").build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(cert).build()
        val trust=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        server=MockWebServer().apply { useHttps(serverTls.sslSocketFactory(),false);start() }
        client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .dns(object:Dns { override fun lookup(hostname:String)=listOf(InetAddress.getByName("127.0.0.1")) })
            .sslSocketFactory(trust.sslSocketFactory(),trust.trustManager)
            .callTimeout(5,TimeUnit.SECONDS).addInterceptor(YoutubeMediaTransport()).build()
    }
    @After fun cleanup() { server.shutdown();client.connectionPool.evictAll();client.dispatcher.executorService.shutdown() }
    private fun url(query:String="c=WEB")=server.url("/videoplayback?$query").newBuilder().host("fixture.googlevideo.com").build()
    @Test fun progressiveAudioUsesPostWithUnchangedRangeAndWebHeaders() {
        server.enqueue(MockResponse().setHeader("Content-Type","audio/mp4").setBody("audio"))
        client.newCall(Request.Builder().url(url()).header("Range","bytes=2048-4095").build()).execute().use { assertEquals(200,it.code) }
        val r=server.takeRequest(2,TimeUnit.SECONDS)!!
        assertEquals("POST",r.method);assertArrayEquals(byteArrayOf(0x78,0),r.body.readByteArray())
        assertEquals("bytes=2048-4095",r.getHeader("Range"));assertEquals("identity",r.getHeader("Accept-Encoding"))
        assertEquals("trailers",r.getHeader("TE"));assertEquals("https://www.youtube.com",r.getHeader("Origin"))
        assertEquals("https://www.youtube.com",r.getHeader("Referer"));assertEquals("0",r.requestUrl!!.queryParameter("rn"))
        assertNull(r.getHeader("Authorization"));assertNull(r.getHeader("Cookie"))
    }
    @Test fun requestNumbersAdvanceAndExistingNumberIsPreserved() {
        listOf("c=ANDROID","c=ANDROID","c=ANDROID&rn=47").forEach { q ->
            server.enqueue(MockResponse().setBody("audio"))
            client.newCall(Request.Builder().url(url(q)).build()).execute().close()
        }
        listOf("0","1","47").forEach { n ->
            val r=server.takeRequest(2,TimeUnit.SECONDS)!!
            assertEquals(n,r.requestUrl!!.queryParameter("rn"));assertNull(r.getHeader("Origin"))
        }
    }
    @Test fun otherHostsKeepTheirOriginalGetRequest() {
        server.enqueue(MockResponse().setBody("catalog"))
        client.newCall(Request.Builder().url(server.url("/videoplayback?c=WEB")).header("User-Agent","AfterHours test").build()).execute().close()
        val r=server.takeRequest(2,TimeUnit.SECONDS)!!
        assertEquals("GET",r.method);assertEquals("AfterHours test",r.getHeader("User-Agent"));assertNull(r.requestUrl!!.queryParameter("rn"))
    }
    @Test fun forbiddenResponseNeverChangesMethodOrRetries() {
        server.enqueue(MockResponse().setResponseCode(403).setHeader("Allow","GET"))
        client.newCall(Request.Builder().url(url()).build()).execute().use { assertEquals(403,it.code) }
        assertEquals(1,server.requestCount)
    }
    @Test fun methodFallbackRequiresAnExplicitGetAllowance() {
        server.enqueue(MockResponse().setResponseCode(405))
        client.newCall(Request.Builder().url(url()).build()).execute().use { assertEquals(405,it.code) }
        assertEquals("POST",server.takeRequest(2,TimeUnit.SECONDS)!!.method);assertEquals(1,server.requestCount)
        server.enqueue(MockResponse().setResponseCode(405).setHeader("Allow","GET, HEAD"))
        server.enqueue(MockResponse().setBody("audio"))
        client.newCall(Request.Builder().url(url()).header("Range","bytes=512-").build()).execute().use { assertEquals(200,it.code) }
        assertEquals("POST",server.takeRequest(2,TimeUnit.SECONDS)!!.method)
        val get=server.takeRequest(2,TimeUnit.SECONDS)!!
        assertEquals("GET",get.method);assertEquals("bytes=512-",get.getHeader("Range"));assertEquals(0L,get.bodySize)
        assertEquals(3,server.requestCount)
    }
}

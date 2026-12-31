package app.afterhours.probe

import app.afterhours.catalog.CatalogGateway
import app.afterhours.catalog.YoutubeMediaTransport
import com.google.gson.GsonBuilder
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

fun main(args:Array<String>) {
    val b=OkHttpClient.Builder().callTimeout(45,TimeUnit.SECONDS)
    // Development probe only. The Android app uses its device's ordinary connection.
    System.getenv("HTTPS_PROXY")?.takeIf { it.isNotBlank() }?.let { val u=URI(it); b.proxy(Proxy(Proxy.Type.HTTP,InetSocketAddress(u.host,u.port))) }
    val client=b.build()
    val mediaClient=client.newBuilder().addInterceptor(YoutubeMediaTransport()).build()
    val source=CatalogGateway(client)
    val queries=if(args.isNotEmpty()) args.toList() else listOf("I Really Want to Stay at Your House Rosa Walton Hallie Coggins","Saturn Sleeping At Last","Labour Paris Paloma","Self Respect Bleachers","Please Don't Go Mike Posner","Magbalik Callalily")
    val result=queries.map { query ->
        val record=linkedMapOf<String,Any>("query" to query,"time" to Instant.now().toString(),"adapter" to "NewPipeExtractor v0.26.5","countryPreference" to "PH","environment" to "cloud JVM, not a Philippines phone")
        try {
            val p=source.search(query)
            record["results"]=p.items.take(5); record["nextPage"]=p.nextToken.isNotBlank()
            p.items.firstOrNull()?.let { t ->
                try { val audio=source.resolve(t.url)
                    // Save rendition facts, not a transient signed media URL or copyrighted audio.
                    record["resolution"]=mapOf("mime" to audio.mime,"rendition" to audio.rendition,"duration" to audio.durationSeconds,"licenseText" to audio.license,"urlResolved" to true)
                    try {
                        mediaClient.newCall(okhttp3.Request.Builder().url(audio.url).header("Range","bytes=0-1023").build()).execute().use { r ->
                            val header=ByteArray(1024)
                            val n=if(r.isSuccessful) r.body?.byteStream()?.read(header) ?: 0 else 0
                            record["mediaProbe"]=mapOf("method" to r.request.method,"status" to r.code,"contentType" to r.header("Content-Type").orEmpty(),"contentRange" to r.header("Content-Range").orEmpty(),"headerBytesRead" to n,"hasMp4Ftyp" to (n>0 && String(header,0,n,Charsets.ISO_8859_1).contains("ftyp")),"fullAudioPlayed" to false)
                        }
                    } catch(e:Exception) { record["mediaProbeError"]="${e.javaClass.simpleName}: ${e.message}" }

                } catch(e:Exception) { record["resolutionError"]="${e.javaClass.simpleName}: ${e.message}" }
            }
        } catch(e:Exception) { record["searchError"]="${e.javaClass.simpleName}: ${e.message}" }
        println("PROBE ${query}: ${record["searchError"] ?: "${(record["results"] as? List<*>)?.size} results; ${record["resolutionError"] ?: "resolved"}"}")
        record
    }
    val output=File(System.getProperty("afterhours.probeOutput","source-probe-results.json"))
    output.writeText(GsonBuilder().setPrettyPrinting().create().toJson(result))
    println("Saved ${output.absolutePath}")
}

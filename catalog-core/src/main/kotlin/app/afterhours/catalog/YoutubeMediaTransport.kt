package app.afterhours.catalog

import okhttp3.Interceptor
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.util.concurrent.atomic.AtomicLong

/**
 * Public progressive-media transport, separate from catalog JSON requests.
 * Adapted from TeamNewPipe/NewPipe YoutubeHttpDataSource at
 * b541f120fb069845030cea23c3b6c2b3a81b72ce (GPL-3.0-or-later).
 * Retains Media3's HTTP Range and upstream's media POST body. No account credentials,
 * private tokens, alternate proxies, client rotation or geographic bypass.
 */
class YoutubeMediaTransport:Interceptor {
    private val requestNumber=AtomicLong()
    override fun intercept(chain:Interceptor.Chain):Response {
        val input=chain.request()
        val host=input.url.host
        if(input.url.scheme!="https" || !(host=="googlevideo.com" || host.endsWith(".googlevideo.com")) || input.url.encodedPath!="/videoplayback") return chain.proceed(input)
        val url=input.url.newBuilder().apply {
            if(input.url.queryParameter("rn")==null) addQueryParameter("rn",requestNumber.getAndIncrement().toString())
        }.build()
        val mediaClient=input.url.queryParameter("c").orEmpty()
        val agent=if(mediaClient=="VISIONOS") YoutubeParsingHelper.getVisionOsUserAgent(null) else MEDIA_USER_AGENT
        val request=input.newBuilder().url(url).header("User-Agent",agent)
            .header("Accept-Encoding","identity").header("TE","trailers")
            .post(byteArrayOf(0x78,0).toRequestBody()).apply {
                if(mediaClient.startsWith("WEB")) {
                    header("Origin","https://www.youtube.com");header("Referer","https://www.youtube.com")
                    header("Sec-Fetch-Dest","empty");header("Sec-Fetch-Mode","cors");header("Sec-Fetch-Site","cross-site")
                }
            }.build()
        val response=chain.proceed(request)
        // One protocol fallback only when the endpoint explicitly advertises GET. A 401/403,
        // sign-in wall, rate limit or territorial denial never changes the access method.
        if(response.code==405 && response.header("Allow").orEmpty().split(',').any { it.trim().equals("GET",true) }) {
            response.close()
            return chain.proceed(request.newBuilder().get().build())
        }
        return response
    }
    companion object {
        const val MEDIA_USER_AGENT="Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}

package app.afterhours.downloads

import android.app.*
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import app.afterhours.AfterHoursApp
import app.afterhours.R
import app.afterhours.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.Request
import java.io.File

@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
class AudioDownloadWorker @JvmOverloads constructor(context:Context,params:WorkerParameters,
    private val graph:app.afterhours.AppGraph=(context.applicationContext as AfterHoursApp).graph):CoroutineWorker(context,params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id=inputData.getString("trackId") ?: return@withContext Result.failure()
        val track=graph.dao.track(id) ?: return@withContext Result.failure()
        val fileKey=java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
        val part=File(graph.repository.audioDirectory,"download-$fileKey.part")
        try {
            val settings=graph.settings.flow.first()
            require(SourcePolicy.canSave(track)) { "This source doesn't permit a permanent offline copy." }
            val cached=graph.audioCache.completeAsset(id)
            require(!settings.offlineOnly || cached!=null) { "Offline-only mode: this song isn't fully cached." }
            if(cached==null && settings.wifiOnly) {
                val cm=applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
                if(cm.isActiveNetworkMetered) return@withContext Result.retry()
            }
            setForeground(foreground(track.title))
            graph.dao.putDownload(DownloadEntity(id,if(cached!=null) "Keeping cached audio" else "Checking permission"))
            var fresh=track
            var contentType=""
            suspend fun write(input:java.io.InputStream,total:Long,type:String) {
                contentType=type
                DiscoveryRepository.extensionForMime(type)
                if(total>0) require(graph.repository.audioDirectory.usableSpace>total+8L*1024*1024) { "Not enough storage" }
                var downloaded=0L;var update=0L
                java.io.FileOutputStream(part).use { output ->
                    val buffer=ByteArray(64*1024)
                    while(true) {
                        currentCoroutineContext().ensureActive()
                        val read=input.read(buffer);if(read<0) break
                        output.write(buffer,0,read);downloaded+=read
                        if(System.currentTimeMillis()-update>500) {
                            require(graph.repository.audioDirectory.usableSpace>8L*1024*1024) { "Not enough storage" }
                            graph.dao.putDownload(DownloadEntity(id,"Downloading",downloaded,total));update=System.currentTimeMillis()
                        }
                    }
                    output.fd.sync()
                }
                require(total<0 || downloaded==total) { "Transfer was interrupted" }
                require(downloaded>0) { "Empty audio file" }
            }
            if(cached!=null) {
                graph.audioCache.retain(cached.cacheKey)
                val reader=graph.audioCache.reader()
                try {
                    require(graph.audioCache.complete(cached,track)) { "Replay cache changed. Retry with a connection." }
                    val length=reader.open(graph.audioCache.cachedSpec(cached))
                    run {
                        val input=object:java.io.InputStream() {
                            override fun read():Int { val b=ByteArray(1);return if(reader.read(b,0,1)<0) -1 else b[0].toInt() and 255 }
                            override fun read(b:ByteArray,off:Int,len:Int)=reader.read(b,off,len)
                        }
                        write(input,length,cached.mimeType)
                    }
                } finally { reader.close();graph.audioCache.release(cached.cacheKey) }
            } else {
                fresh=graph.discovery.refreshDownload(track,settings)
                require(fresh.downloadAllowed && fresh.downloadUrl.startsWith("https://")) { "Downloads aren't available for this recording." }
                val call=graph.http.newCall(Request.Builder().url(fresh.downloadUrl).build())
                val job=currentCoroutineContext()[Job]!!
                val handle=job.invokeOnCompletion { if(job.isCancelled) call.cancel() }
                try { call.execute().use { response ->
                    require(response.code!=429) { "Source rate limit. Retry after ${response.header("Retry-After") ?: "30"} seconds." }
                    require(response.isSuccessful) { "Source returned ${response.code}. Try again later." }
                    val body=response.body ?: error("Empty response")
                    body.byteStream().use { write(it,body.contentLength(),body.contentType()?.toString().orEmpty()) }
                } } finally { handle.dispose() }
            }
            val extension=DiscoveryRepository.extensionForMime(contentType)
            val file=File(graph.repository.audioDirectory,"download-$fileKey.$extension")
            val retriever=android.media.MediaMetadataRetriever()
            val duration=try {
                retriever.setDataSource(part.path)
                retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it>0 }
                    ?: error("Downloaded audio has no readable finite duration")
            } finally { retriever.release() }
            check(part.renameTo(file)) { "Could not commit the offline copy" }
            val current=graph.dao.track(id) ?: track
            graph.dao.putTrack(fresh.copy(localUri=Uri.fromFile(file).toString(),mimeType=contentType.substringBefore(';'),durationMs=duration,inLibrary=true,liked=current.liked,addedAt=current.addedAt))
            graph.dao.putDownload(DownloadEntity(id,"Complete",file.length(),file.length()))
            graph.achievements.evaluate()
            Result.success()
        } catch(e:CancellationException) {
            withContext(NonCancellable) { graph.dao.putDownload((graph.dao.download(id) ?: DownloadEntity(id)).copy(status="Cancelled",error="Tap Retry to restart this transfer")) }
            throw e
        } catch(e:Exception) {
            val retry=e is java.io.IOException && runAttemptCount<4
            graph.dao.putDownload((graph.dao.download(id) ?: DownloadEntity(id)).copy(status=if(retry) "Waiting to retry" else "Failed",error=e.message.orEmpty().take(240)))
            if(retry) Result.retry() else Result.failure()
        } finally { part.delete() }
    }
    private fun foreground(title:String):ForegroundInfo {
        val manager=applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("downloads","Music downloads",NotificationManager.IMPORTANCE_LOW))
        val cancel=WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notification=NotificationCompat.Builder(applicationContext,"downloads").setSmallIcon(R.drawable.ic_afterhours).setContentTitle("Saving for after hours").setContentText(title).setOngoing(true).addAction(0,"Cancel",cancel).build()
        return if(Build.VERSION.SDK_INT>=29) ForegroundInfo(id.hashCode(),notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(id.hashCode(),notification)
    }
    companion object {
        fun enqueue(context:Context,id:String,wifiOnly:Boolean,fromCache:Boolean=false) {
            val request=OneTimeWorkRequestBuilder<AudioDownloadWorker>().setInputData(workDataOf("trackId" to id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if(fromCache) NetworkType.NOT_REQUIRED else if(wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,java.util.concurrent.TimeUnit.SECONDS).addTag("audio-download").build()
            WorkManager.getInstance(context).enqueueUniqueWork("download:$id",ExistingWorkPolicy.KEEP,request)
        }
        fun cancel(context:Context,id:String) { WorkManager.getInstance(context).cancelUniqueWork("download:$id") }
    }
}

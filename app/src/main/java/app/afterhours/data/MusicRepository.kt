package app.afterhours.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

data class BackupBundle(val version: Int=1, val createdAt: Long=System.currentTimeMillis(), val tracks: List<TrackEntity>,val playlists:List<PlaylistEntity>,val entries:List<PlaylistTrackEntity>,val attempts:List<AttemptEntity>,val sessions:List<SessionEntity>,val buckets:List<ListeningBucket>,val unlocks:List<UnlockEntity>)

class MusicRepository(private val context: Context, private val db: MusicDatabase) {
    val dao=db.dao()
    private val gson=Gson()
    val audioDirectory = File(context.filesDir,"music").apply { mkdirs() }
    private val artDirectory = File(context.filesDir,"artwork").apply { mkdirs() }
    suspend fun seed() = withContext(Dispatchers.IO) {
        listOf(Triple("city_at_0417","City at 04:17","AfterHours Originals"),Triple("last_train","Last Train Home","AfterHours Originals")).forEach { (key,title,artist) ->
            val id="original:$key"
            if(dao.track(id)==null) {
                val file=File(audioDirectory,"$key.m4a")
                context.assets.open("music/$key.m4a").use { input -> file.outputStream().use { input.copyTo(it) } }
                dao.putTrack(TrackEntity(id=id,title=title,artist=artist,album="The Night Shift • Original ambient studies",durationMs=duration(file),localUri=Uri.fromFile(file).toString(),artwork="file:///android_asset/artwork/$key.png",source="ORIGINAL",license="CC0 • original procedural composition",licenseUrl="https://creativecommons.org/publicdomain/zero/1.0/",downloadAllowed=false))
            }
        }
    }
    private fun duration(file:File): Long {
        val r=MediaMetadataRetriever()
        return try { r.setDataSource(file.path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0 } finally { r.release() }
    }
    suspend fun importAudio(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        var count=0
        for(uri in uris) {
            var name="Imported audio"
            context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if(c.moveToFirst()) name=c.getString(0) ?: name }
            val temp=File(audioDirectory,"import-${UUID.randomUUID()}.part")
            try {
                val digest=MessageDigest.getInstance("SHA-256")
                context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { output ->
                    val buffer=ByteArray(64*1024)
                    while(true) { val n=input.read(buffer); if(n<0) break; digest.update(buffer,0,n); output.write(buffer,0,n) }
                } } ?: error("Cannot read $name")
                val hash=digest.digest().joinToString("") { "%02x".format(it) }
                val id="local:$hash"
                val existing=dao.track(id)
                if(existing?.localUri?.let { Uri.parse(it).path?.let(::File)?.exists() }==true) { temp.delete(); continue }
                val extension=name.substringAfterLast('.',"audio").lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,6}")) } ?: "audio"
                val file=File(audioDirectory,"$hash.$extension")
                check(temp.renameTo(file)) { "Could not store $name" }
                val r=MediaMetadataRetriever()
                try {
                    r.setDataSource(file.path)
                    val artwork=r.embeddedPicture?.let { bytes -> File(artDirectory,"$hash.jpg").also { it.writeBytes(bytes) }.let { Uri.fromFile(it).toString() } }.orEmpty()
                    dao.putTrack(TrackEntity(id=id,title=existing?.title ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.ifBlank { null } ?: name.substringBeforeLast('.'),artist=existing?.artist ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.ifBlank { null } ?: "Unknown artist",album=existing?.album ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty(),durationMs=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,localUri=Uri.fromFile(file).toString(),artwork=artwork,liked=existing?.liked ?: false,addedAt=existing?.addedAt ?: System.currentTimeMillis()))
                    count++
                } catch(e:Exception) { file.delete(); throw IllegalArgumentException("$name is not readable audio: ${e.message}",e) }
                finally { r.release() }
            } finally { temp.delete() }
        }
        count
    }
    suspend fun save(track: TrackEntity) {
        val old=dao.track(track.id)
        dao.putTrack(track.copy(inLibrary=true,liked=old?.liked ?: track.liked,localUri=old?.localUri?.ifBlank { track.localUri } ?: track.localUri,addedAt=old?.addedAt ?: track.addedAt))
    }
    suspend fun addToPlaylist(track:TrackEntity,playlist:String) = db.withTransaction {
        save(track)
        val existing=dao.entriesOnce().firstOrNull { it.playlistId==playlist && it.trackId==track.id }
        if(existing==null) dao.putEntry(PlaylistTrackEntity(playlist,track.id,dao.nextPosition(playlist)))
    }
    suspend fun removeOfflineCopy(track:TrackEntity) = withContext(Dispatchers.IO) {
        // Only our own copies can be removed; never mutate a user-selected original file.
        val file=Uri.parse(track.localUri).path?.let(::File)
        if(file!=null && file.canonicalPath.startsWith(audioDirectory.canonicalPath+File.separator)) {
            check(!file.exists() || file.delete()) { "Could not remove the offline copy" }
            dao.setLocal(track.id,"")
            dao.putDownload(DownloadEntity(track.id,"Removed"))
        }
    }
    fun storageBytes(): Long = audioDirectory.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    suspend fun exportAudio(track:TrackEntity,uri:Uri)=withContext(Dispatchers.IO) {
        require(SourcePolicy.canSave(track)) { "This source doesn't permit audio export." }
        val current=dao.track(track.id) ?: track
        val source=Uri.parse(current.localUri)
        require(current.localUri.isNotBlank()) { "Keep this song offline first, then save the audio file." }
        context.contentResolver.openInputStream(source)?.use { input ->
            context.contentResolver.openOutputStream(uri,"wt")?.use { output->input.copyTo(output) } ?: error("Cannot write the selected file")
        } ?: error("The saved audio file is no longer available")
    }
    suspend fun exportBackup(uri:Uri) = withContext(Dispatchers.IO) {
        val bundle=db.withTransaction { BackupBundle(tracks=dao.allTracks().filter { it.source!="PARTY" },playlists=dao.playlistsOnce(),entries=dao.entriesOnce().filter { entry->dao.track(entry.trackId)?.source!="PARTY" },attempts=dao.allAttempts().filter { attempt->dao.track(attempt.trackId)?.source!="PARTY" },sessions=dao.allSessions(),buckets=dao.allBuckets(),unlocks=dao.unlocksOnce()) }
        context.contentResolver.openOutputStream(uri,"wt")?.bufferedWriter()?.use { gson.toJson(bundle,it) } ?: error("Cannot write backup")
    }
    suspend fun restoreBackup(uri:Uri) = withContext(Dispatchers.IO) {
        val text=context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val text=reader.readText(); require(text.length<=24*1024*1024) { "Backup exceeds 24 MB" }; text
        } ?: error("Cannot read backup")
        val json=com.google.gson.JsonParser.parseString(text).asJsonObject
        json.getAsJsonArray("tracks")?.forEach { entry ->
            val t=entry.asJsonObject
            mapOf("versionLabel" to "Version unverified","cachePermission" to "UNKNOWN","savePermission" to "UNKNOWN","mimeType" to "","mediaVersion" to "").forEach { (key,value)->if(!t.has(key) || t.get(key).isJsonNull) t.addProperty(key,value) }
            if(!t.has("uploaderVerified")) t.addProperty("uploaderVerified",false)
        }
        val b=gson.fromJson(json,BackupBundle::class.java)
        require(b.version==1 && b.tracks.size<=100_000 && b.attempts.size<=500_000) { "Unsupported backup" }
        db.withTransaction {
            b.tracks.forEach { t ->
                require(t.id.isNotBlank() && t.title.isNotBlank()) { "Invalid track" }
                val old=dao.track(t.id)
                // Audio is never in a metadata backup. Keep only copies present on this install.
                val local=old?.localUri?.takeIf { Uri.parse(it).path?.let(::File)?.exists()==true }.orEmpty()
                val validSource=t.source in setOf("LOCAL","ORIGINAL","COMMONS","JAMENDO","MUSICBRAINZ","SPOTIFY","YOUTUBE","AUDIUS")
                require(validSource) { "Unrecognized source" }
                val stream=t.streamUrl.takeIf { it.startsWith("https://") && (t.source=="COMMONS" && it.startsWith("https://upload.wikimedia.org/") || t.source=="JAMENDO" && Uri.parse(it).host?.let { h -> h=="jamendo.com" || h.endsWith(".jamendo.com") }==true) }.orEmpty()
                dao.putTrack(t.copy(localUri=local,streamUrl=stream,downloadUrl="",downloadAllowed=false,cachePermission=SourcePolicy.capability(t).retainedCache.name,savePermission=SourcePolicy.capability(t).permanentSave.name,artwork=t.artwork.takeIf { it.startsWith("https://") || it.startsWith("file:///android_asset/") }.orEmpty()))
            }
            b.playlists.forEach { dao.putPlaylist(it) }
            b.entries.filter { dao.track(it.trackId)!=null }.forEach { dao.putEntry(it) }
            b.attempts.forEach { incoming -> val old=dao.attempt(incoming.id)
                if(old==null || incoming.listenedMs>old.listenedMs) dao.putAttempt(incoming.copy(ended=true))
            }
            // Sessions and buckets use stable IDs; max, rather than addition, makes restore idempotent.
            val existingSessions=dao.allSessions().associateBy { it.id }
            b.sessions.forEach { incoming -> val old=existingSessions[incoming.id]; if(old==null || incoming.listenedMs>old.listenedMs) dao.putSession(incoming) }
            b.buckets.forEach { incoming -> val old=dao.bucket(incoming.id); if(old==null || incoming.listenedMs>old.listenedMs) dao.putBucket(incoming) }
            b.unlocks.filter { it.id in app.afterhours.achievements.AchievementCatalog.all.map { a->a.id } }.forEach { dao.unlock(it) }
        }
    }
}

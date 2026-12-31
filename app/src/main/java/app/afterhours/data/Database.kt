package app.afterhours.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String = "Unknown artist",
    val album: String = "",
    val durationMs: Long = 0,
    val localUri: String = "",
    val streamUrl: String = "",
    val artwork: String = "",
    val source: String = "LOCAL",
    val sourceUrl: String = "",
    val license: String = "Personal file",
    val licenseUrl: String = "",
    val downloadUrl: String = "",
    val downloadAllowed: Boolean = false,
    val inLibrary: Boolean = true,
    val liked: Boolean = false,
    val addedAt: Long = System.currentTimeMillis(),
    val artistId: String = "",
    val albumId: String = "",
    @ColumnInfo(defaultValue="'Version unverified'") val versionLabel:String="Version unverified",
    @ColumnInfo(defaultValue="0") val uploaderVerified:Boolean=false,
    @ColumnInfo(defaultValue="'UNKNOWN'") val cachePermission:String="UNKNOWN",
    @ColumnInfo(defaultValue="'UNKNOWN'") val savePermission:String="UNKNOWN",
    @ColumnInfo(defaultValue="''") val mimeType:String="",
    @ColumnInfo(defaultValue="''") val mediaVersion:String=""
) {
    val playable: Boolean get() = localUri.isNotEmpty() || streamUrl.startsWith("https://") || source in setOf("YOUTUBE","AUDIUS") || source=="PARTY" && streamUrl.startsWith("http://")
    val offline: Boolean get() = localUri.isNotEmpty()
}

@Entity(tableName = "playlists")
data class PlaylistEntity(@PrimaryKey val id: String = UUID.randomUUID().toString(), val name: String, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TrackEntity::class, parentColumns = ["id"], childColumns = ["trackId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("trackId")])
data class PlaylistTrackEntity(val playlistId: String, val trackId: String, val position: Int)

@Entity(tableName = "attempts", indices = [Index("trackId"), Index("sessionId"), Index("startedAt")])
data class AttemptEntity(
    @PrimaryKey val id: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val sessionId: String,
    val startedAt: Long,
    val durationMs: Long = 0,
    val listenedMs: Long = 0,
    val ranges: String = "",
    val completed: Boolean = false,
    val ended: Boolean = false,
    val offline: Boolean = true,
    val day: String = "",
    val hour: Int = 0,
    val weekend: Boolean = false
)

@Entity(tableName = "sessions")
data class SessionEntity(@PrimaryKey val id: String, val startedAt: Long, val lastActiveAt: Long, val listenedMs: Long = 0, val plays: Int = 0)

@Entity(tableName = "buckets")
data class ListeningBucket(@PrimaryKey val id: String, val day: String, val hour: Int, val offline: Boolean, val listenedMs: Long)

@Entity(tableName = "achievements")
data class UnlockEntity(@PrimaryKey val id: String, val unlockedAt: Long = System.currentTimeMillis())

@Entity(tableName = "downloads")
data class DownloadEntity(@PrimaryKey val trackId: String, val status: String = "Queued", val bytes: Long = 0, val total: Long = -1, val error: String = "")

@Entity(tableName = "state")
data class StateEntity(@PrimaryKey val key: String, val value: String)

@Entity(tableName="audio_assets",indices=[Index("trackId")])
data class AudioAssetEntity(@PrimaryKey val cacheKey:String,val trackId:String,val rendition:String,
    val mediaVersion:String,val streamUrl:String,val mimeType:String,val extension:String,val expiresAt:Long,
    val cachePermission:String,val savePermission:String,val createdAt:Long=System.currentTimeMillis())

data class Ranked(val name: String, val artist: String, val plays: Long)
data class DailyActivity(val day: String, val listenedMs: Long)
data class HourActivity(val hour: Int, val listenedMs: Long)
data class Totals(val plays: Long, val night: Long, val weekend: Long, val offline: Long)
data class Counters(val total: Long, val night: Long, val weekend: Long, val offline: Long, val maxSong: Long, val maxArtist: Long, val timeMs: Long, val maxSessionPlays: Long, val library: Long, val playlists: Long)

@Dao
interface MusicDao {
    @Query("SELECT * FROM tracks WHERE inLibrary=1 ORDER BY addedAt DESC") fun library(): Flow<List<TrackEntity>>
    @Query("SELECT * FROM tracks WHERE inLibrary=1 ORDER BY addedAt DESC") suspend fun libraryOnce(): List<TrackEntity>
    @Query("SELECT * FROM tracks WHERE id=:id") suspend fun track(id: String): TrackEntity?
    @Query("DELETE FROM tracks WHERE source='PARTY' AND inLibrary=0") suspend fun deleteTemporaryPartyTracks()
    @Query("SELECT trackId FROM attempts WHERE listenedMs>0 ORDER BY startedAt DESC LIMIT :limit") suspend fun recentTrackIds(limit:Int):List<String>
    @Upsert suspend fun putTrack(track: TrackEntity)
    @Upsert suspend fun putTracks(tracks: List<TrackEntity>)
    @Query("UPDATE tracks SET liked=NOT liked, inLibrary=1 WHERE id=:id") suspend fun like(id: String)
    @Query("UPDATE tracks SET localUri=:uri, inLibrary=1 WHERE id=:id") suspend fun setLocal(id: String, uri: String)
    @Query("SELECT COUNT(*) FROM tracks WHERE inLibrary=1") suspend fun libraryCount(): Long
    @Query("SELECT * FROM playlists ORDER BY createdAt") fun playlists(): Flow<List<PlaylistEntity>>
    @Query("SELECT * FROM playlists ORDER BY createdAt") suspend fun playlistsOnce(): List<PlaylistEntity>
    @Upsert suspend fun putPlaylist(playlist: PlaylistEntity)
    @Query("UPDATE playlists SET name=:name WHERE id=:id") suspend fun renamePlaylist(id: String, name: String)
    @Query("DELETE FROM playlists WHERE id=:id") suspend fun deletePlaylist(id: String)
    @Query("SELECT COUNT(*) FROM playlists") suspend fun playlistCount(): Long
    @Upsert suspend fun putEntry(entry: PlaylistTrackEntity)
    @Query("DELETE FROM playlist_tracks WHERE playlistId=:playlist AND trackId=:track") suspend fun removeEntry(playlist: String, track: String)
    @Query("SELECT COALESCE(MAX(position),-1)+1 FROM playlist_tracks WHERE playlistId=:playlist") suspend fun nextPosition(playlist: String): Int
    @Query("SELECT t.* FROM tracks t INNER JOIN playlist_tracks p ON t.id=p.trackId WHERE p.playlistId=:playlist ORDER BY p.position") fun playlistTracks(playlist: String): Flow<List<TrackEntity>>
    @Query("SELECT * FROM playlist_tracks") suspend fun entriesOnce(): List<PlaylistTrackEntity>
    @Query("SELECT t.* FROM tracks t INNER JOIN attempts a ON t.id=a.trackId WHERE a.listenedMs>0 GROUP BY t.id ORDER BY MAX(a.startedAt) DESC LIMIT 30") fun recent(): Flow<List<TrackEntity>>
    @Query("SELECT * FROM attempts WHERE id=:id") suspend fun attempt(id: String): AttemptEntity?
    @Upsert suspend fun putAttempt(attempt: AttemptEntity)
    @Query("SELECT * FROM attempts WHERE trackId=:id AND ended=0 ORDER BY startedAt DESC LIMIT 1") suspend fun unfinished(id: String): AttemptEntity?
    @Query("SELECT * FROM sessions ORDER BY lastActiveAt DESC LIMIT 1") suspend fun lastSession(): SessionEntity?
    @Upsert suspend fun putSession(session: SessionEntity)
    @Query("SELECT * FROM buckets WHERE id=:id") suspend fun bucket(id: String): ListeningBucket?
    @Upsert suspend fun putBucket(bucket: ListeningBucket)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun unlock(unlock: UnlockEntity): Long
    @Query("SELECT * FROM achievements ORDER BY unlockedAt DESC") fun unlocks(): Flow<List<UnlockEntity>>
    @Query("SELECT * FROM achievements") suspend fun unlocksOnce(): List<UnlockEntity>
    @Query("SELECT COUNT(*) AS plays, COALESCE(SUM(CASE WHEN hour<5 THEN 1 ELSE 0 END),0) AS night, COALESCE(SUM(weekend),0) AS weekend, COALESCE(SUM(offline),0) AS offline FROM attempts WHERE completed=1") suspend fun totalsOnce(): Totals
    @Query("SELECT COUNT(*) AS plays, COALESCE(SUM(CASE WHEN hour<5 THEN 1 ELSE 0 END),0) AS night, COALESCE(SUM(weekend),0) AS weekend, COALESCE(SUM(offline),0) AS offline FROM attempts WHERE completed=1") fun totals(): Flow<Totals>
    @Query("SELECT COALESCE(MAX(n),0) FROM (SELECT COUNT(*) n FROM attempts WHERE completed=1 GROUP BY trackId)") suspend fun maxSong(): Long
    @Query("SELECT COALESCE(MAX(n),0) FROM (SELECT COUNT(*) n FROM attempts WHERE completed=1 GROUP BY LOWER(TRIM(artist)))") suspend fun maxArtist(): Long
    @Query("SELECT COALESCE(SUM(listenedMs),0) FROM buckets") suspend fun timeOnce(): Long
    @Query("SELECT COALESCE(SUM(listenedMs),0) FROM buckets") fun time(): Flow<Long>
    @Query("SELECT COALESCE(MAX(plays),0) FROM sessions") suspend fun maxSessionPlays(): Long
    @Query("SELECT COALESCE(MAX(listenedMs),0) FROM sessions") fun longestSession(): Flow<Long>
    @Query("SELECT title AS name, artist, COUNT(*) AS plays FROM attempts WHERE completed=1 GROUP BY trackId ORDER BY plays DESC LIMIT 10") fun topSongs(): Flow<List<Ranked>>
    @Query("SELECT artist AS name, '' AS artist, COUNT(*) AS plays FROM attempts WHERE completed=1 GROUP BY LOWER(TRIM(artist)) ORDER BY plays DESC LIMIT 10") fun topArtists(): Flow<List<Ranked>>
    @Query("SELECT day, SUM(listenedMs) AS listenedMs FROM buckets GROUP BY day ORDER BY day DESC") fun daily(): Flow<List<DailyActivity>>
    @Query("SELECT hour, SUM(listenedMs) AS listenedMs FROM buckets GROUP BY hour ORDER BY hour") fun hours(): Flow<List<HourActivity>>
    @Query("SELECT * FROM downloads") fun downloads(): Flow<List<DownloadEntity>>
    @Query("SELECT * FROM downloads WHERE trackId=:id") suspend fun download(id: String): DownloadEntity?
    @Upsert suspend fun putDownload(download: DownloadEntity)
    @Query("SELECT value FROM state WHERE `key`=:key") suspend fun state(key: String): String?
    @Query("DELETE FROM state WHERE `key`=:key") suspend fun deleteState(key: String)
    @Upsert suspend fun putState(state: StateEntity)
    @Query("SELECT * FROM tracks") suspend fun allTracks(): List<TrackEntity>
    @Query("SELECT * FROM audio_assets WHERE trackId=:id ORDER BY createdAt DESC") suspend fun assets(id:String):List<AudioAssetEntity>
    @Query("SELECT * FROM audio_assets") suspend fun allAssets():List<AudioAssetEntity>
    @Upsert suspend fun putAsset(asset:AudioAssetEntity)
    @Query("DELETE FROM audio_assets WHERE cacheKey=:key") suspend fun deleteAsset(key:String)
    @Query("SELECT * FROM attempts") suspend fun allAttempts(): List<AttemptEntity>
    @Query("SELECT * FROM sessions") suspend fun allSessions(): List<SessionEntity>
    @Query("SELECT * FROM buckets") suspend fun allBuckets(): List<ListeningBucket>
}

@Database(entities = [TrackEntity::class, PlaylistEntity::class, PlaylistTrackEntity::class, AttemptEntity::class, SessionEntity::class, ListeningBucket::class, UnlockEntity::class, DownloadEntity::class, StateEntity::class,AudioAssetEntity::class], version = 2, exportSchema = true)
abstract class MusicDatabase : RoomDatabase() { abstract fun dao(): MusicDao }

val MIGRATION_1_2=object:androidx.room.migration.Migration(1,2) {
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tracks ADD COLUMN versionLabel TEXT NOT NULL DEFAULT 'Version unverified'")
        db.execSQL("ALTER TABLE tracks ADD COLUMN uploaderVerified INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE tracks ADD COLUMN cachePermission TEXT NOT NULL DEFAULT 'UNKNOWN'")
        db.execSQL("ALTER TABLE tracks ADD COLUMN savePermission TEXT NOT NULL DEFAULT 'UNKNOWN'")
        db.execSQL("ALTER TABLE tracks ADD COLUMN mimeType TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tracks ADD COLUMN mediaVersion TEXT NOT NULL DEFAULT ''")
        db.execSQL("UPDATE tracks SET cachePermission='ALLOWED',savePermission='ALLOWED' WHERE source='COMMONS' AND downloadAllowed=1")
        db.execSQL("UPDATE tracks SET savePermission='ALLOWED' WHERE source IN ('LOCAL','ORIGINAL')")
        db.execSQL("UPDATE tracks SET downloadAllowed=0,cachePermission='RESTRICTED',savePermission='RESTRICTED' WHERE source='JAMENDO'")
        db.execSQL("CREATE TABLE IF NOT EXISTS audio_assets (cacheKey TEXT NOT NULL PRIMARY KEY, trackId TEXT NOT NULL, rendition TEXT NOT NULL, mediaVersion TEXT NOT NULL, streamUrl TEXT NOT NULL, mimeType TEXT NOT NULL, extension TEXT NOT NULL, expiresAt INTEGER NOT NULL, cachePermission TEXT NOT NULL, savePermission TEXT NOT NULL, createdAt INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_audio_assets_trackId ON audio_assets(trackId)")
    }
}

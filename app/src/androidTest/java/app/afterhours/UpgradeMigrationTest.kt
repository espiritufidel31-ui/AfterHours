package app.afterhours

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.afterhours.data.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Builds the original exported v1 schema, stores real rows, then opens through Room's migration. */
@RunWith(AndroidJUnit4::class)
class UpgradeMigrationTest {
    @Test fun v1LibraryPlaylistsListeningAndAchievementsSurvive()=runBlocking {
        val app=ApplicationProvider.getApplicationContext<AfterHoursApp>()
        val name="migration-"+UUID.randomUUID()+".db"
        val path=app.getDatabasePath(name).apply { parentFile?.mkdirs() }
        val text=InstrumentationRegistry.getInstrumentation().context.assets.open("app.afterhours.data.MusicDatabase/1.json").bufferedReader().use { it.readText() }
        val schema=JSONObject(text).getJSONObject("database")
        val db=SQLiteDatabase.openOrCreateDatabase(path,null)
        try {
            val entities=schema.getJSONArray("entities")
            for(i in 0 until entities.length()) {
                val e=entities.getJSONObject(i);val table=e.getString("tableName")
                db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}",table))
                val indices=e.getJSONArray("indices")
                for(j in 0 until indices.length()) db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}",table))
            }
            val setup=schema.getJSONArray("setupQueries")
            for(i in 0 until setup.length()) db.execSQL(setup.getString(i))
            fun insert(table:String,overrides:Map<String,String>) {
                val e=(0 until entities.length()).map { entities.getJSONObject(it) }.first { it.getString("tableName")==table }
                val values=ContentValues();val fields=e.getJSONArray("fields")
                for(i in 0 until fields.length()) {
                    val f=fields.getJSONObject(i);val column=f.getString("columnName")
                    if(f.getString("affinity")=="INTEGER") values.put(column,(overrides[column] ?: "0").toLong()) else values.put(column,overrides[column] ?: "")
                }
                db.insertOrThrow(table,null,values)
            }
            insert("tracks",mapOf("id" to "legacy-track","title" to "Kept title","artist" to "Kept artist","source" to "LOCAL","inLibrary" to "1","liked" to "1"))
            insert("playlists",mapOf("id" to "legacy-list","name" to "Our late nights"))
            insert("playlist_tracks",mapOf("playlistId" to "legacy-list","trackId" to "legacy-track","position" to "4"))
            insert("attempts",mapOf("id" to "legacy-attempt","trackId" to "legacy-track","sessionId" to "legacy-session","title" to "Kept title","artist" to "Kept artist","completed" to "1","listenedMs" to "32000","durationMs" to "64000"))
            insert("achievements",mapOf("id" to "legacy-unlock","unlockedAt" to "123456"))
            db.version=1
        } finally { db.close() }
        val migrated=Room.databaseBuilder(app,MusicDatabase::class.java,name).addMigrations(MIGRATION_1_2).build()
        try {
            val dao=migrated.dao()
            val track=dao.track("legacy-track")!!
            assertEquals("Kept title",track.title);assertTrue(track.liked);assertTrue(track.inLibrary)
            assertEquals("ALLOWED",track.savePermission)
            assertEquals("Our late nights",dao.playlistsOnce().single().name)
            assertEquals(4,dao.entriesOnce().single().position)
            assertEquals(1L,dao.totalsOnce().plays)
            assertEquals(32000L,dao.attempt("legacy-attempt")!!.listenedMs)
            assertEquals(123456L,dao.unlocksOnce().single().unlockedAt)
            assertTrue(dao.allAssets().isEmpty())
        } finally { migrated.close();app.deleteDatabase(name) }
    }
}

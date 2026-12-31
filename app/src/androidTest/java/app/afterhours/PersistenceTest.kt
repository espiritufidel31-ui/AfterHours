package app.afterhours

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.afterhours.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    @Test fun playlistsAndUnlockUniquenessSurviveDatabaseReopen() = runBlocking {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val name="persistence-${System.currentTimeMillis()}.db"
        var db=Room.databaseBuilder(context,MusicDatabase::class.java,name).build()
        try {
            db.dao().putTrack(TrackEntity("test","Stored song"))
            db.dao().putPlaylist(PlaylistEntity("playlist","Night ride"))
            db.dao().putEntry(PlaylistTrackEntity("playlist","test",0))
            assertTrue(db.dao().unlock(UnlockEntity("plays_1"))!=-1L)
            assertEquals(-1L,db.dao().unlock(UnlockEntity("plays_1")))
            db.close()
            db=Room.databaseBuilder(context,MusicDatabase::class.java,name).build()
            assertEquals("Night ride",db.dao().playlistsOnce().first().name)
            assertEquals("test",db.dao().entriesOnce().first().trackId)
            assertEquals(1,db.dao().unlocksOnce().size)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}

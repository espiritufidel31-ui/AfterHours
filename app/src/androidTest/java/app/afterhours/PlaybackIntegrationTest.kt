package app.afterhours

import android.content.ComponentName
import androidx.lifecycle.Lifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.afterhours.playback.PlaybackService
import app.afterhours.playback.mediaItem
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Uses the production service and bundled AAC, never a fake player or synthetic counters. */
@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(markerClass=[androidx.media3.common.util.UnstableApi::class])
class PlaybackIntegrationTest {
    @Test fun backgroundAudioQualifiesExactlyOnePlayAndSeekingCannotAddAnother() = runBlocking {
        dismissSlowEmulatorSystemDialog()
        val app=ApplicationProvider.getApplicationContext<AfterHoursApp>()
        app.graph.ready.await()
        val scenario=ActivityScenario.launch(MainActivity::class.java)
        val future=withContext(Dispatchers.Main) { MediaController.Builder(app,SessionToken(app,ComponentName(app,PlaybackService::class.java))).buildAsync() }
        val controller=future.get(15,TimeUnit.SECONDS)
        try {
            val track=app.graph.dao.track("original:city_at_0417")!!
            val before=app.graph.dao.totalsOnce().plays
            val timeBefore=app.graph.dao.timeOnce()
            withContext(Dispatchers.Main) { controller.pause(); controller.repeatMode=Player.REPEAT_MODE_OFF; controller.volume=0f; controller.setMediaItem(track.mediaItem()); controller.prepare(); controller.play() }
            withTimeout(60_000) { while(!withContext(Dispatchers.Main) { controller.isPlaying }) { withContext(Dispatchers.Main) { controller.playerError?.let { throw it } };delay(100) } }
            scenario.moveToState(Lifecycle.State.CREATED)
            withTimeout(90_000) { while(app.graph.dao.totalsOnce().plays==before) delay(500) }
            assertEquals(before+1,app.graph.dao.totalsOnce().plays)
            assertTrue(app.graph.dao.timeOnce()-timeBefore>=30_000)
            withContext(Dispatchers.Main) { controller.pause(); controller.seekTo(0); controller.seekTo(63_000); controller.seekTo(0) }
            delay(2000)
            assertEquals(before+1,app.graph.dao.totalsOnce().plays)
        } finally {
            withContext(Dispatchers.Main) { controller.pause(); controller.volume=1f; controller.release() }
            scenario.close()
        }
    }
}

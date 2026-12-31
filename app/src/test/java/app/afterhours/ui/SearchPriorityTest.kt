package app.afterhours.ui

import app.afterhours.data.TrackEntity
import org.junit.Assert.*
import org.junit.Test

class SearchPriorityTest {
    @Test fun exactOfflineTrackBeatsUnrelatedAndAlternate() {
        val matching = TrackEntity(id="1", title="The Less I Know the Better", artist="Tame Impala", source="LOCAL", localUri="file:///tmp/the_less.mp3")
        val alternate = TrackEntity(id="2", title="The Less I Know the Better (Remix)", artist="Tame Impala", source="LOCAL")
        val unrelated = TrackEntity(id="3", title="Other song", artist="Elsewhere", source="LOCAL")
        assertTrue(SearchPriority.score("the less i know the better", matching) > SearchPriority.score("the less i know the better", alternate))
        assertTrue(SearchPriority.score("the less i know the better", alternate) > 0)
        assertEquals(-1000, SearchPriority.score("the less i know the better", unrelated))
    }
}

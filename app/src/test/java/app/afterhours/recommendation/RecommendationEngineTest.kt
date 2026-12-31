package app.afterhours.recommendation

import app.afterhours.data.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class RecommendationEngineTest {
    private fun track(id:String,title:String,artist:String="Night Arcade",album:String="After Hours",duration:Long=180_000)=
        TrackEntity(id=id,title=title,artist=artist,album=album,durationMs=duration,localUri="file:///music/$id.m4a")

    @Test fun avoidsTitleDuplicatesVariantsRecentTracksAndQueuedItems() {
        val current=track("current","Night Transit")
        val duplicate=track("duplicate","Night Transit")
        val remix=track("remix","Night Transit (Nightcore Remix)")
        val recent=track("recent","Platform Lights")
        val duplicateOfRecent=track("duplicate-of-recent","Platform Lights")
        val queued=track("queued","Last Train Home")
        val suitable=track("suitable","After Midnight")

        val picked=RecommendationEngine.choose(current,listOf(duplicate,remix,recent,duplicateOfRecent,queued,suitable),setOf("recent"),setOf("queued"))

        assertSame(suitable,picked)
    }

    @Test fun deterministicScoresPreferRelatedArtistAndAlbum() {
        val current=track("current","Night Transit")
        val related=track("related","Platform Lights")
        val unrelated=track("unrelated","Quiet Morning","New Artist","Different Album",60_000)

        assertEquals("related",RecommendationEngine.choose(current,listOf(unrelated,related),emptySet())?.id)
    }

    @Test fun returnsNoRecommendationWhenAllCandidatesAreRecentOrUnavailable() {
        val current=track("current","Night Transit")
        val recent=track("recent","Platform Lights")
        val notPlayable=TrackEntity(id="broken",title="Broken file",artist="Night Arcade")

        assertNull(RecommendationEngine.choose(current,listOf(recent,notPlayable),setOf("recent")))
    }

    @Test fun lanyCannotSilentlyTransitionToUnrelatedArtist() {
        val lany=track("lany","Malibu Nights","LANY","Malibu Nights")
        val unrelated=track("obadiah","Obadiah","Mike North","Unrelated",lany.durationMs)
        assertNull(RecommendationEngine.choose(lany,listOf(unrelated),emptySet()))
    }

    @Test fun aDirectlyRelatedSourceSongCanBeAnAdventurousPick() {
        val lany=track("lany","Malibu Nights","LANY","Malibu Nights")
        val unrelated=track("obadiah","Obadiah","Mike North","Unrelated")
        val suggestion=track("suggestion","Another Indie Song","Other Artist","New Record")
        val choice=RecommendationEngine.choosePick(lany,listOf(unrelated,suggestion),emptySet(),
            providerRelatedRanks=mapOf("suggestion" to 2))
        assertEquals("suggestion",choice?.track?.id)
        assertEquals("Related to this song",choice?.reason)
    }

    @Test fun sameArtistOutranksRelatedFeedAndRecentFilterStaysStrict() {
        val lany=track("lany","Malibu Nights","LANY","Malibu Nights")
        val byLany=track("lany-two","ILYSB","LANY","Make Out")
        val providerSong=track("related","A Different Mood","Other Artist","Other Album")
        assertEquals("lany-two",RecommendationEngine.choosePick(lany,listOf(providerSong,byLany),emptySet(),
            providerRelatedRanks=mapOf("related" to 0))?.track?.id)
        assertEquals("related",RecommendationEngine.choosePick(lany,listOf(providerSong,byLany),setOf("lany-two"),
            providerRelatedRanks=mapOf("related" to 0))?.track?.id)
        assertNull(RecommendationEngine.choosePick(lany,listOf(byLany),setOf("lany-two")))
    }

    @Test fun listenerPlaylistCreatesRealCrossArtistRelationship() {
        val lany=track("lany","Malibu Nights","LANY","Malibu Nights")
        val playlistSong=track("playlist","Chasing Cars","Snow Patrol","Eyes Open")
        val guess=track("guess","Quiet Morning","Somebody Else","A Different Album")
        assertEquals("playlist",RecommendationEngine.choosePick(lany,listOf(guess,playlistSong),emptySet(),
            playlistRelatedIds=setOf("playlist"))?.track?.id)
    }
}

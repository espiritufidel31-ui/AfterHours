package app.afterhours.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkSourcesTest {
    @Test fun youtubeThumbnailTriesActualHighResolutionFilesFirst() {
        val original="https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg"
        assertEquals(listOf(
            "https://i.ytimg.com/vi/abcdefghijk/maxresdefault.jpg",
            "https://i.ytimg.com/vi/abcdefghijk/sddefault.jpg",
            "https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg",
            original
        ),ArtworkSources.candidates(original,"youtube:abcdefghijk"))
    }

    @Test fun localAndOtherProviderArtworkIsNeverRewritten() {
        assertEquals(listOf("content://media/cover/7"),ArtworkSources.candidates("content://media/cover/7","youtube:abcdefghijk"))
        assertEquals(listOf("https://audius.example/1000x1000.jpg"),ArtworkSources.candidates("https://audius.example/1000x1000.jpg","youtube:abcdefghijk"))
        assertEquals(listOf("http://192.168.1.2:3030/art"),ArtworkSources.candidates("http://192.168.1.2:3030/art","party:1"))
    }

    @Test fun emptyYoutubeArtworkCanStillTryItsVideoThumbnail() {
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/maxresdefault.jpg",ArtworkSources.candidates("","youtube:abcdefghijk").first())
        assertEquals(emptyList<String>(),ArtworkSources.candidates("","youtube:bad"))
    }
}

package app.afterhours.catalog

import org.junit.Assert.*
import org.junit.Test

class MediaVersionTest {
    @Test fun urlExpiryChangesDoNotMixMediaRevisions() {
        val first="https://media.googlevideo.com/videoplayback?lmt=1700000000001&clen=50000&expire=1"
        assertEquals(CatalogGateway.mediaVersion(first),CatalogGateway.mediaVersion(first.replace("expire=1","expire=2")))
        assertNotEquals(CatalogGateway.mediaVersion(first),CatalogGateway.mediaVersion(first.replace("1700000000001","1700000000002")))
        assertNotEquals(CatalogGateway.mediaVersion(first),CatalogGateway.mediaVersion(first.replace("50000","60000")))
        assertNotEquals(CatalogGateway.mediaVersion("https://media.googlevideo.com/videoplayback"),CatalogGateway.mediaVersion("https://media.googlevideo.com/videoplayback"))
    }
}

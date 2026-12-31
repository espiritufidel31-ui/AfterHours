package app.afterhours
import app.afterhours.data.*
import org.junit.Assert.*
import org.junit.Test

class SourcePolicyTest {
    @Test fun personalReplayChoiceDoesNotGrantProviderPermissionOrPermanentExport() {
        val t=TrackEntity("youtube:test","test",source="YOUTUBE")
        assertEquals(Permission.RESTRICTED,SourcePolicy.capability(t).retainedCache)
        assertFalse(SourcePolicy.canWriteReplay(t,false));assertTrue(SourcePolicy.canWriteReplay(t,true))
        assertFalse(SourcePolicy.canSave(t));assertEquals(Permission.RESTRICTED,SourcePolicy.capability(t).export)
        assertFalse(SourcePolicy.canWriteReplay(t.copy(source="AUDIUS"),true))
        assertFalse(SourcePolicy.canWriteReplay(t.copy(source="JAMENDO"),true))
    }
    @Test fun personalReplayNeedsTheMatchingYoutubeTrackAndStoredProviderStatus() {
        val t=TrackEntity("youtube:test","test",source="YOUTUBE")
        val a=AudioAssetEntity("key",t.id,"m4a","version","https://example.org/audio","audio/mp4","m4a",0,"RESTRICTED","RESTRICTED")
        assertTrue(SourcePolicy.canReadReplay(t,a))
        assertFalse(SourcePolicy.canReadReplay(null,a));assertFalse(SourcePolicy.canReadReplay(t.copy(id="other"),a))
        assertFalse(SourcePolicy.canReadReplay(t.copy(source="JAMENDO"),a))
    }
    @Test fun streamUrlAndDownloadFlagNeverGrantUnknownPermission() {
        val t=TrackEntity("audius:test","test",source="AUDIUS",streamUrl="https://example.org/audio.mp3",downloadAllowed=true,cachePermission="ALLOWED",savePermission="ALLOWED")
        assertEquals(Permission.UNKNOWN,SourcePolicy.capability(t).retainedCache)
        assertFalse(SourcePolicy.canSave(t));assertFalse(SourcePolicy.canCache(t))
    }
    @Test fun providerRestrictionsOverrideFlags() {
        listOf("YOUTUBE","JAMENDO").forEach { source ->
            val t=TrackEntity("test","test",source=source,downloadAllowed=true,license="CC0",cachePermission="ALLOWED",savePermission="ALLOWED")
            assertFalse(SourcePolicy.canCache(t));assertFalse(SourcePolicy.canSave(t))
        }
    }
    @Test fun commonsNeedsRecognizedRecordingLicense() {
        val t=TrackEntity("commons:1","test",source="COMMONS",license="All rights reserved")
        assertFalse(SourcePolicy.canCache(t))
        assertTrue(SourcePolicy.canCache(t.copy(license="CC0")))
        assertTrue(SourcePolicy.canSave(t.copy(license="CC BY-SA 4.0",licenseUrl="https://creativecommons.org/licenses/by-sa/4.0/")))
    }
    @Test fun exportPreservesContainerAndRejectsUnknownMime() {
        assertEquals("webm",DiscoveryRepository.extensionForMime("audio/webm; codecs=opus"))
        assertEquals("m4a",DiscoveryRepository.extensionForMime("audio/mp4"))
        assertEquals("ogg",DiscoveryRepository.extensionForMime("audio/ogg"))
        assertThrows(IllegalStateException::class.java) { DiscoveryRepository.extensionForMime("text/html") }
    }
}

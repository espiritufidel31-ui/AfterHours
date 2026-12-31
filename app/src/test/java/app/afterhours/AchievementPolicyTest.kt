package app.afterhours

import app.afterhours.achievements.AchievementCatalog
import app.afterhours.data.Counters
import app.afterhours.data.DiscoveryRepository
import org.junit.Assert.*
import org.junit.Test

class AchievementPolicyTest {
    @Test fun allTwentyTwoAchievementsHaveStableUniqueIds() {
        val all=AchievementCatalog.all
        assertEquals(22,all.size); assertEquals(all.size,all.map { it.id }.toSet().size)
        assertTrue(all.all { it.target>0 })
    }
    @Test fun playMilestonesDoNotUnlockBeforeThreshold() {
        val c=Counters(999,0,0,0,0,0,0,0,0,0)
        val unlocked=AchievementCatalog.all.filter { it.value(c)>=it.target }.map { it.id }
        assertTrue("plays_500" in unlocked); assertFalse("plays_1000" in unlocked)
    }
    @Test fun specialMilestonesUseTheirOwnCounters() {
        val c=Counters(0,50,100,100,20,100,5*3600_000L,25,100,10)
        val unlocked=AchievementCatalog.all.filter { it.value(c)>=it.target }.map { it.id }
        listOf("night","repeat","loyal","marathon","weekend","collector","architect","survivor","one_more").forEach { assertTrue(it in unlocked) }
        assertFalse("thousand" in unlocked)
    }
    @Test fun onlyExplicitlyRecognizedCommonsLicensesPass() {
        assertTrue(DiscoveryRepository.allowedCommonsLicense("CC BY-SA 4.0","https://creativecommons.org/licenses/by-sa/4.0/"))
        assertTrue(DiscoveryRepository.allowedCommonsLicense("Public domain",""))
        assertTrue(DiscoveryRepository.allowedCommonsLicense("CC0",""))
        assertFalse(DiscoveryRepository.allowedCommonsLicense("All rights reserved","https://example.com"))
        assertFalse(DiscoveryRepository.allowedCommonsLicense("CC BY 4.0","https://untrusted.invalid/license"))
        assertFalse(DiscoveryRepository.allowedCommonsLicense("CC BY-NC 4.0","https://creativecommons.org/licenses/by-nc/4.0/"))
    }
}

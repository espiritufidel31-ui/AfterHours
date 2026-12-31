package app.afterhours

import app.afterhours.playback.ListeningCoverage
import app.afterhours.playback.ListeningRules
import org.junit.Assert.*
import org.junit.Test

class ListeningRulesTest {
    @Test fun thresholdUsesLongerOfHalfOrThirtySecondsAndCapsAtDuration() {
        assertEquals(10_000L,ListeningRules.threshold(10_000))
        assertEquals(30_000L,ListeningRules.threshold(50_000))
        assertEquals(60_000L,ListeningRules.threshold(120_000))
        assertEquals(Long.MAX_VALUE,ListeningRules.threshold(0))
    }
    @Test fun pausedBufferingAndClockGapsDoNotCount() {
        assertEquals(0L,ListeningRules.validAdvance(0,1000,1000,false))
        assertEquals(0L,ListeningRules.validAdvance(1000,1000,1000,true))
        assertEquals(0L,ListeningRules.validAdvance(0,1000,30_000,true))
        assertEquals(0L,ListeningRules.validAdvance(1000,0,1000,true))
    }
    @Test fun seekDistanceCannotBecomeListeningTime() {
        assertEquals(0L,ListeningRules.validAdvance(1000,50_000,1000,true))
        assertEquals(950L,ListeningRules.validAdvance(1000,1950,1000,true))
    }
    @Test fun replayingSameRegionWithinAttemptDoesNotFarmCoverage() {
        val coverage=ListeningCoverage()
        repeat(20) { coverage.add(0,2000) }
        assertEquals(2000L,coverage.covered)
        assertTrue(coverage.covered<ListeningRules.threshold(60_000))
    }
    @Test fun disjointListensMergeAndRestoreWithoutDuplication() {
        val coverage=ListeningCoverage()
        coverage.add(0,5000); coverage.add(10_000,20_000); coverage.add(4000,12_000)
        assertEquals(20_000L,coverage.covered)
        val restored=ListeningCoverage(coverage.encode()); restored.add(19_000,21_000)
        assertEquals(21_000L,restored.covered)
    }
    @Test fun shortTrackMustBeHeardToItsEnd() {
        val c=ListeningCoverage(); c.add(0,9000)
        assertFalse(c.covered>=ListeningRules.threshold(10_000))
        c.add(9000,10_000)
        assertTrue(c.covered>=ListeningRules.threshold(10_000))
    }
    @Test fun invalidCoverageCannotAddCredit() {
        val c=ListeningCoverage("garbage;-3:5;7:2")
        c.add(4,3); c.add(-1,100)
        assertEquals(0L,c.covered)
    }
}

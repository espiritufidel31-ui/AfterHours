package app.afterhours.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GlitchTimingTest {
    @Test
    fun regularModeUsesTheConfiguredMeanInterval() {
        assertEquals(2703L, GlitchTiming.sampleIntervalMillis(370L, 0, Random(7)))
        assertEquals(Long.MAX_VALUE, GlitchTiming.sampleIntervalMillis(0L, 100, Random(7)))
    }

    @Test
    fun fullyRandomModeVariesButKeepsTheLongTermAverage() {
        val random = Random(42)
        val samples = List(20_000) { GlitchTiming.sampleIntervalMillis(370L, 100, random) }
        val average = samples.average()
        val variation = samples.distinct().size

        assertTrue("Mean interval drifted: $average ms", average in 2_600.0..2_800.0)
        assertTrue("Random event gaps did not vary", variation > 5_000)
    }
}

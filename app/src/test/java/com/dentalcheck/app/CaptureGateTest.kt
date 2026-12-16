package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class CaptureGateTest {
    private fun sample(value: Int = 95) = FrameQuality(135.0, 40.0, 16.0, 0.01, IntArray(8) { value })

    @Test fun oneShotAtDifferentFrameRates() {
        for (dt in listOf(100L, 200L, 270L, 400L)) {
            val gate = CaptureGate()
            val hits = (0L..3000L step dt).filter { gate.sample(it, sample())?.cue == Cue.Done }
            assertEquals(1, hits.size)
            assertTrue(hits.single() in 800L until (800L + dt))
        }
    }

    @Test fun qualityResetsTheTimer() {
        for (bad in listOf(sample().copy(detail=1.0), sample().copy(light=15.0),
                sample().copy(glare=0.25), sample().copy(contrast=4.0), sample().copy(light=244.0))) {
            val gate = CaptureGate()
            for (time in 0L..600L step 200) gate.sample(time, sample())
            assertEquals(bad.problem, gate.sample(800, bad)?.cue)
            assertEquals(0f, gate.sample(1000, sample())!!.progress)
            for (time in 1200L..1600L step 200) gate.sample(time, sample())
            assertEquals(1000L, gate.sample(1800, sample())?.since)
        }
    }

    @Test fun motionAndSlowDriftPreventCapture() {
        for (dx in listOf(4, 25)) {
            val gate = CaptureGate()
            for (i in 0..25) assertNotEquals(Cue.Done,gate.sample(200L*i, sample(i*dx))?.cue)
        }
    }

    @Test fun staleAndMissingSamplesCannotTrigger() {
        val gate = CaptureGate()
        gate.sample(0, sample())
        gate.sample(300, sample())
        assertNull(gate.sample(300, sample()))
        assertNull(gate.sample(100, sample()))
        assertEquals(0f, gate.sample(1000, sample())!!.progress)
    }

    @Test fun cancelIsFinal() {
        val gate = CaptureGate()
        for (time in 0L..600L step 200) gate.sample(time, sample())
        gate.cancel()
        assertNull(gate.sample(800, sample()))
    }

    @Test fun poorQualityNeverFires() {
        val gate = CaptureGate()
        for (time in 0L..4000L step 200) assertEquals(Cue.Soft, gate.sample(time,sample().copy(detail=0.0))?.cue)
    }

    @Test fun motionBlurAndDarknessThenStable() {
        val gate = CaptureGate()
        val inputs = listOf(sample().copy(light=15.0), sample().copy(detail=1.0), sample(0),
            sample(75), sample(88), sample(90), sample(91), sample(92), sample(93), sample(94))
        val hits = inputs.mapIndexedNotNull { i, input ->
            gate.sample(i*200L,input)?.takeIf { it.cue == Cue.Done }?.let { i to it.since }
        }
        assertEquals(listOf(8 to 800L),hits)
    }
}

package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class FocusTest {
    private val sharp = FrameQuality(120.0,40.0,14.0,.01,IntArray(12){90},cells=listOf(9,10,11),edge=45)
    private val soft = sharp.copy(edge=35)

    @Test fun targetStaysOnTeethAndMapsToCentredStrip() {
        val point = focusPoint(soft.cells)
        assertEquals(FocusPoint(.3125f,.1875f),point)
        assertEquals(.34375f,point.previewY(.5f),.0001f)
        assertEquals(.5f,focusPoint(emptyList()).previewY(.92f),.0001f)
        assertEquals(FocusPoint(.1875f,.1875f),focusPoint(listOf(9,13)))
    }

    @Test fun retryRequiresStableBlurAndHasABudget() {
        val policy = RefocusPolicy()
        val times = (0L..8000L step 200).filter { policy.sample(it,soft)!=null }
        assertEquals(listOf(400L,2400L),times)
        assertTrue(policy.stepBack)
        for (t in 8200L..10000L step 200) assertNull(policy.sample(t,soft.copy(teeth=false)))
        assertFalse(policy.stepBack)
        assertNull(policy.sample(10200,soft))
        assertNull(policy.sample(10400,soft))
        assertNotNull(policy.sample(10600,soft))
    }

    @Test fun noRetryDuringMovementOrBadLighting() {
        for (bad in listOf(soft.copy(light=30.0),soft.copy(teeth=false),soft.copy(glare=.22),
                soft.copy(contrast=20.0),sharp,soft.copy(samples=IntArray(12){120}))) {
            val policy = RefocusPolicy()
            for (i in 0..22) assertNull(policy.sample(i*200L,if(i%3==2) bad else soft))
        }
    }

    @Test fun gapsStaleFramesAndUnsupportedCameras() {
        val policy = RefocusPolicy()
        for (t in listOf(0L,200L,200L,800L,700L,1000L)) assertNull(policy.sample(t,soft))
        policy.unavailable()
        for (t in 1200L..6000L step 200) assertNull(policy.sample(t,soft))
        assertTrue(policy.stepBack)
    }

    @Test fun coarseBlurResetsBurstAndStreamRulesDoNotAlterLegacyPhotos() {
        val gate = CaptureGate()
        val original = soft.copy(edge=null)
        assertNull(original.problem)
        assertEquals(Cue.Soft,soft.problem)
        assertNull(soft.copy(edge=38).problem)
        assertTrue(sharp.score > sharp.copy(detail=18.0,edge=39).score)
        for (t in 0L..600L step 200) gate.sample(t,sharp)
        assertNull(gate.sample(800,soft.copy(detail=4.0))?.since)
        for (t in 1000L..1600L step 200) assertEquals(Cue.Hold,gate.sample(t,sharp)?.cue)
        assertEquals(Decision(Cue.Done,1f,1000L),gate.sample(1800,sharp))
    }

    @Test fun fleetingSharpFrameSurvivesOnlyInsideAStableWindow() {
        for (index in 0..4) {
            val gate = CaptureGate()
            val policy = RefocusPolicy()
            for (i in 0..4) {
                val quality = if (i==index) sharp else soft
                val signal = requireNotNull(gate.sample(i*200L,quality))
                if (index <= 2) assertNull(policy.sample(i*200L,quality,signal.cue))
                if (i==4) assertEquals(Decision(Cue.Done,1f,0L),signal)
            }
        }
        val gate = CaptureGate()
        gate.sample(0,sharp)
        assertEquals(Cue.Motion,gate.sample(200,soft.copy(samples=IntArray(12){70}))?.cue)
        for (i in 2..12) assertEquals(Cue.Soft,gate.sample(i*200L,soft)?.cue)
    }

    @Test fun detailOnlyUsesSelectedCells() {
        val width = 640
        val image = IntArray(width*320) { if (it%width<320) 90 else if (it%16<8) 60 else 210 }
        assertNull(edgeDetail(image,width,320,listOf(9,10,17,18)))
        assertNotNull(edgeDetail(image,width,320,listOf(13,14,21,22)))
    }
}

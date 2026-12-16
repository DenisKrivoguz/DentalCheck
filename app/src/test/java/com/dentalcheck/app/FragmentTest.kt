package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class FragmentTest {
    @Test fun noSideOrToothForUnknownView() {
        assertEquals(5,standardAngles.size)
        assertFalse(Angle.Partial in standardAngles)
        val shot=unplaced()
        assertTrue(shot.visible.isEmpty())
        assertNull(shot.tooth(Detection(0f,0f,.3f,.4f,.99f)))
        assertEquals("Ракурсов 1 из 5 · без ракурса 2",listOf(Angle.Partial,Angle.Front,Angle.Partial).summary())
        assertEquals(Angle.Front,nextAngle(setOf(Angle.Partial)))
    }
    @Test fun filterSimilarFramesAndKeepSharpestThree() {
        val selector=Fragments<String>()
        fun add(tone:Int,quality:Int,name:String)=selector.add(IntArray(10){tone},quality.toFloat(),name)
        add(0,1,"soft");add(3,9,"sharp");add(2,2,"soft")
        assertEquals(listOf("sharp"),selector.ordered())
        add(30,4,"a");add(60,3,"b");add(90,5,"c")
        assertEquals(listOf("sharp","a","c"),selector.ordered())
    }
    @Test fun losingTeethResetsStableWindow() {
        val good=FrameQuality(120.0,41.0,20.0,.01,IntArray(12))
        val gate=CaptureGate()
        for(i in 0L..600L step 200) gate.sample(i,good)
        assertEquals(Cue.NoTeeth,gate.sample(800,good.copy(teeth=false))!!.cue)
        assertEquals(Cue.Hold,gate.sample(1000,good)!!.cue)
        assertEquals(1000L,gate.sample(1200,good)!!.since)
    }
}

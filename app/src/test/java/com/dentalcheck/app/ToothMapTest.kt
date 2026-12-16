package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class ToothMapTest {
    private fun mask()=FloatArray(4096*33).apply {
        repeat(4096) { this[it*33+1+it%64/16]=12f }
    }
    private fun view(index:Int)=FloatArray(6).apply { this[index]=12f }
    @Test fun viewOrderAndFdi() {
        assertEquals(listOf(11,18,21,28,31,38,41,48),listOf(1,8,9,16,17,24,25,32).map(::fdi))
        for(i in 0..4) assertEquals(Angle.entries[i],decodeLayout(view(i),mask())?.angle)
    }
    @Test fun rejectUncertainBackgroundAndSparse() {
        assertNull(decodeLayout(FloatArray(6),mask()))
        assertNull(decodeLayout(view(5),mask()))
        assertNull(decodeLayout(view(0),FloatArray(4096*33)))
        val few=mask().apply { fill(0f,256*33) }
        assertNull(decodeLayout(view(0),few))
    }
    @Test fun overlapMustIncludeCenterAndMajority() {
        val m=decodeLayout(view(0),mask())!!
        assertEquals(11,m.tooth(Detection(0f,0f,.2f,.2f,1f)))
        assertNull(m.tooth(Detection(.125f,0f,.375f,1f,1f)))
        assertNull(m.tooth(Detection(.01f,.01f,.011f,.011f,1f)))
        assertEquals(14,m.tooth(Detection(.75f,.75f,1f,1f,1f)))
    }
    @Test fun noNumberFromMarkerOrderOrUncertainCenter() {
        val p=decodeLayout(view(1),mask())!!
        p.mask[32*64+8]=0
        assertNull(p.tooth(Detection(0f,0f,.25f,1f,.99f)))
    }
    @Test fun routeSkipsSeenAnglesAndPreservesBest() {
        val a=BestPerAngle<String>()
        a.add(Angle.Right,3f,"A")
        a.add(Angle.Front,5f,"B")
        a.add(Angle.Right,4f,"C")
        a.add(Angle.Front,2f,"D")
        assertEquals(listOf("B","C"),a.ordered())
        assertEquals(Angle.Left,nextAngle(setOf(Angle.Right,Angle.Front,Angle.Lower)))
        assertNull(nextAngle(setOf(Angle.Front,Angle.Left,Angle.Right)))
    }
}

package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class LocalMotionTest {
    private val a=Detection(.22f,.33f,.27f,.38f,.76f)
    private val b=Detection(.62f,.33f,.67f,.38f,.75f)
    private val marks=listOf(a,b)
    private val random=java.util.Random(416)
    private val first=IntArray(128*128) { random.nextInt(220) }
    private val other=IntArray(first.size) { i ->
        val x=i%128
        val dx=if (x<64) 5 else -5
        first[(i-dx+128*2+first.size)%first.size]+4
    }

    @Test fun followsTwoPatchesIndependently() {
        assertEquals(listOf(Shift(5,-2),Shift(-5,-2)),LocalMotion.offsets(first,other,marks))
    }
    @Test fun occlusionOnlyExcludesOneRegion() {
        val covered=other.clone()
        for (x in 69..88) for (y in 33..54) covered[128*y+x]=240
        val moves=LocalMotion.offsets(first,covered,marks)
        assertEquals(listOf(Shift(5,-2),null),moves)
        val box=a.copy(left=a.left+5f/128,right=a.right+5f/128,top=a.top-2f/128,bottom=a.bottom-2f/128)
        val result=repeatCounts(marks,listOf(Observation(null,listOf(box),moves)))
        assertEquals(a.copy(seen=2,compared=2),result.first())
        assertEquals(b,result.last())
    }
    @Test fun ignoresDifferentScenesAndDuplicates() {
        for (im in listOf(first.copyOf(),IntArray(first.size),IntArray(first.size) { random.nextInt(256) }))
            assertNull(LocalMotion.offsets(first,im,marks))
    }
    @Test fun noDoubleVoteOrReplacement() {
        val z=Shift(0,0)
        val result=repeatCounts(listOf(a,a),listOf(Observation(null,listOf(a),listOf(z,z))))
        assertEquals(listOf(2,1),result.map { it.seen })
        assertEquals(listOf(2,2),result.map { it.compared })
    }
}

package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class RepeatTest {
    private val a=Detection(.10f,.20f,.22f,.33f,.57f)
    private val b=Detection(.65f,.73f,.84f,.89f,.40f)
    private fun observation(vararg boxes:Detection)=Observation(Shift(0,0),boxes.toList())

    @Test fun preservesOrderAndDoesNotAddSideOnlyMarks() {
        val outside=a.copy(left=.48f,right=.6f)
        val marks=repeatCounts(listOf(a,b), listOf(observation(a,outside), observation(a,b)))
        assertEquals(listOf(a.copy(seen=3,compared=3),b.copy(seen=2,compared=3)),marks)
        assertEquals("2 из 3",marks[1].frequency)
    }

    @Test fun oneBoxCannotConfirmTwoMarksOrVoteTwice() {
        val second=a.copy(left=.12f)
        val marks=repeatCounts(listOf(second,a),listOf(observation(a),observation()))
        assertEquals(listOf(1,2),marks.map { it.seen })
        assertEquals(2,repeatCounts(listOf(a),listOf(observation(a,a))).single().seen)
    }

    @Test fun absenceOfComparisonIsDifferentFromANegativeObservation() {
        assertNull(repeatCounts(listOf(a),emptyList()).single().frequency)
        assertEquals("1 из 2",repeatCounts(listOf(a),listOf(observation())).single().frequency)
        assertThrows(IllegalArgumentException::class.java) { a.copy(seen=3,compared=2) }
        assertThrows(IllegalArgumentException::class.java) { a.copy(compared=4) }
    }

    @Test fun compensatesForSmallMovementBeforeMatching() {
        val r=java.util.Random(8)
        val base=IntArray(GRID*GRID) { r.nextInt(240) }
        val shifted=IntArray(base.size) { base[(it+base.size-3+GRID*2)%base.size]+3 }
        val move=requireNotNull(align(base,shifted))
        assertEquals(Shift(3,-2),move)
        val tiny=Detection(.20f,.20f,.22f,.22f,.55f)
        val other=Detection(.216f,.19f,.236f,.21f,.54f)
        assertTrue(overlap(tiny,other)<.4f)
        assertEquals(2,repeatCounts(listOf(tiny),listOf(Observation(move,listOf(other)))).single().seen)
    }

    @Test fun rejectsUnrelatedFlatAndOutOfRangeImages() {
        val r=java.util.Random(10)
        val a=IntArray(GRID*GRID) { r.nextInt(256) }
        val b=IntArray(a.size) { r.nextInt(256) }
        assertNull(align(a,b))
        assertNull(align(IntArray(a.size),IntArray(a.size)))
        assertNull(align(a,IntArray(a.size) { a[(it+4)%a.size] }))
    }
}

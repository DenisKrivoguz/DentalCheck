package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class ScaleFusionTest {
    private val first=Detection(.10f,.1f,.30f,.3f,.50f)
    private fun result(vararg b:Detection)=DetectionAnalysis(b.toList(),b.maxOfOrNull { it.confidence } ?: .13f,.35f)

    @Test fun preserveNumberingAndRejectNearDuplicates() {
        val same=first.copy(left=.11f,confidence=.93f)
        val new=first.copy(left=.6f,right=.8f,confidence=.68f)
        val out=mergeScales(result(first),result(new,same))
        assertEquals(listOf(first,new),out.detections)
        assertEquals(.93f,out.maxConfidence,0f)
        assertEquals(.35f,out.confidenceThreshold,0f)
    }
    @Test fun secondScaleCanRestoreMissingMarks() {
        assertEquals(listOf(first),mergeScales(result(),result(first)).detections)
        assertTrue(mergeScales(result(),result()).detections.isEmpty())
        assertEquals(result(first),mergeScales(result(first),result()))
    }
    @Test fun respectReportCapacity() {
        val many=List(12) { i -> Detection(i*.06f,.5f,i*.06f+.05f,.64f,.60f) }
        val full=DetectionAnalysis(many,.60f,.35f)
        assertEquals(many,mergeScales(full,result(first)).detections)
    }
    @Test fun cannotCombineDifferentModes() {
        assertThrows(IllegalArgumentException::class.java) {
            mergeScales(result(first),result().copy(confidenceThreshold=.2f))
        }
    }
}

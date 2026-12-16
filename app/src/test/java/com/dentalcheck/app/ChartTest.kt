package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class ChartTest {
    @Test fun preservePatientSidesAndMidlineInBothOutputs() {
        assertEquals((18 downTo 11).toList()+(21..28), (0..15).map { chartNumber(it,true) })
        assertEquals((48 downTo 41).toList()+(31..38), (0..15).map { chartNumber(it,false) })
    }
    @Test fun distinguishMissingFromObservedAndMarked() {
        val ids=setOf(21,22)
        val marks=setOf(22)
        assertEquals(NoData,chartColor(11,ids,marks))
        assertEquals(Mint,chartColor(21,ids,marks))
        assertEquals(Gold,chartColor(22,ids,marks))
    }
}

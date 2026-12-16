package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class ReportAndVideoTest {
    private fun frame(i:Int,n:Int=2,q:Float=90f,angle:Angle=Angle.Front,p:Float=.97f)=VideoEvidence(i,angle,q,p,n)

    @Test fun shortStableFront() {
        val row=listOf(frame(0),frame(1,8,84f),frame(2))
        assertEquals(1,chooseVideoFrame(row,false)?.index)
        assertEquals(1,chooseVideoFrame(row,true)?.index)
    }
    @Test fun keepSharpWhenMuchClearer() {
        assertEquals(0,chooseVideoFrame(listOf(frame(0),frame(1,13,51f),frame(2,2,70f)),true)?.index)
    }
    @Test fun shortWindowRejectsGapsWeakViewsAndMixedAngles() {
        for(last in listOf(frame(3),frame(2,p=.89f),frame(2,angle=Angle.Lower))) {
            assertNull(chooseVideoFrame(listOf(frame(0),frame(1),last),false))
        }
        assertNull(chooseVideoFrame(listOf(frame(0),frame(1)),false))
        assertNull(chooseVideoFrame((0..2).map { frame(it,angle=Angle.Partial) },false))
    }
    @Test fun singleOutlierDoesNotReplaceConfirmedView() {
        val row=listOf(frame(0),frame(1,11,101f,Angle.Lower),frame(2))
        assertEquals(Angle.Front,chooseVideoFrame(row,true)?.angle)
    }
    @Test fun chartOnlyTeethAreNotReportedAsMarks() {
        assertTrue(reportPages(listOf(emptyList()),listOf(emptyList())).single().rows.isEmpty())
    }
    @Test fun oneRowPerMarkIncludingUnassigned() {
        val page=reportPages(listOf(listOf(21,null,null),listOf(32)),listOf(listOf(null,45,null),listOf(null))).single()
        assertEquals(listOf("21","32","45 или 46","—"),page.rows.map { it.tooth })
        assertEquals(listOf(1,1,2,3),page.rows.map { it.zone })
        assertEquals(1,page.rows[1].image)
    }
    @Test fun paginationPreservesImageAndLocalIndex() {
        val numbers=List(8) { List<Int?>(12) { null } }
        val pages=reportPages(numbers,numbers)
        assertEquals(listOf(7,22,22,22,22,1),pages.map { it.rows.size })
        assertEquals(96,pages.flatMap { it.rows }.distinct().size)
        assertEquals(ReportRow(7,12,"—"),pages.last().rows.last())
    }

    @Test fun patientSidesAndPairAreDistinct() {
        val visible=setOf(18,12,11,21,24,32,41,46)
        assertEquals("18  12  11",formulaSide(visible,1))
        assertEquals("21  24",formulaSide(visible,2))
        assertEquals("32",formulaSide(visible,3))
        assertEquals("46  41",formulaSide(visible,4))
        assertEquals("Внизу справа",ReportRow(0,2,"45 или 46").position)
        assertEquals("—",ReportRow(1,1,"—").position)
    }
    @Test fun summaryJumpsToCorrectPhotoAfterSortingAndPagination() {
        val rows=reportPages(listOf(List(8){32},listOf(21)),listOf(List(8){null},listOf(null)))
        assertEquals(3,photoPageAt(rows,0,500f,600f,2))
        assertEquals(2,photoPageAt(rows,1,500f,145f,2))
        assertNull(photoPageAt(rows,0,500f,530f,2))
        assertNull(photoPageAt(rows,2,500f,600f,2))
        val empty=reportPages(listOf(emptyList()),listOf(emptyList()))
        assertEquals(1,photoPageAt(empty,0,500f,600f,1))
        assertNull(photoPageAt(empty,0,500f,650f,1))
    }
}

package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test

class CoverageTest {
    private fun view(angle:Angle,id:Int=11,start:Int=0)=LayoutPrediction(angle,.96f,
        IntArray(4096) { if(it in start until start+14) id else 0 },setOf(id))
    private fun sample(vararg ids:Int,q:Float=1f)=ViewSample(ids.toSet(),q,"source")

    @Test fun noOneFrameOrJumpingLabels() {
        val a=view(Angle.Front)
        assertTrue(a.supportedBy(emptyList()).visible.isEmpty())
        assertTrue(a.supportedBy(listOf(view(Angle.Right),view(Angle.Front,21),view(Angle.Front,start=30))).visible.isEmpty())
        assertEquals(setOf(11),a.supportedBy(listOf(view(Angle.Front,start=5))).visible)
    }
    @Test fun archAndWisdomTeethAreNotInferred() {
        for (v in listOf(view(Angle.Upper,31),view(Angle.Lower,12),view(Angle.Front,18),view(Angle.Partial))) {
            assertTrue(v.supportedBy(listOf(v)).visible.isEmpty())
        }
    }
    @Test fun repeatedViewsDoNotCountAsDifferentSides() {
        val front=view(Angle.Front)
        val one=listOf(front,front,view(Angle.Partial)).asCoverage()
        assertEquals(1,one.count)
        assertEquals(0,one.multiple)
        assertEquals(1,one.fragments)
        assertEquals(1,one.angles.size)
        val two=one+listOf(view(Angle.Upper),view(Angle.Front,21)).asCoverage()
        assertEquals(2,two.count)
        assertEquals(1,two.multiple)
        assertEquals(setOf(Angle.Upper,Angle.Front),two.views[11])
    }
    @Test fun threeViewsAreNotAnAutomaticFinish() {
        val c=standardAngles.take(3).map { view(it) }.asCoverage()
        assertEquals(Angle.Upper.instruction,c.instruction())
        assertEquals("Ракурсов 1 из 5",listOf(Angle.Right,Angle.Right).summary())
    }
    @Test fun retainDistinctEvidenceAndNeverLoseCoverage() {
        val old=listOf(sample(11,12))
        val both=retainView(old,sample(12,13))
        assertEquals(2,both.size)
        assertEquals(both,retainView(both,sample(14,q=30f)))
        val plus=retainView(both,sample(11,12,14))
        assertEquals(setOf(11,12,13,14),plus.flatMap { it.ids }.toSet())
        assertEquals(1,retainView(plus,sample(11,12,13,14)).size)
        assertEquals(old,retainView(old,sample(11,q=20f)))
    }
    @Test fun paginationOfUnmarkedViewsAndNames() {
        val empty=List(MAX_VISIT) { emptyList<Int?>() }
        val summaries=reportPages(empty,empty)
        assertEquals(2,summaries.size)
        assertEquals(9,photoPageAt(summaries,1,350f,145f,MAX_VISIT))
        assertNull(photoPageAt(summaries,0,350f,820f,MAX_VISIT))
        assertEquals("Справа 2",frameName(listOf(Angle.Right,Angle.Right),1))
    }
    @Test fun archiveAcceptsComplementaryFramesOnly() {
        val dir=java.nio.file.Files.createTempDirectory("view").toFile()
        try {
            val store=ArchiveStore(dir)
            val visit=store.save(2) { i,file ->
                file.writeText("test-$i")
                val v=view(Angle.Right,11+i)
                SavedFrame(v.angle,i.toLong(),"Видео","Normal",.60f,.80f,.99f,v.mask,v.visible,
                    emptyList(),emptyList(),file.digest())
            }
            assertEquals(2,store.list().visits.single().frames.size)
            assertEquals(setOf(11,12),visit.frames.flatMap { it.visible }.toSet())
        } finally { dir.deleteRecursively() }
    }

    @Test fun weakViewNeedsConsistentGeometryAcrossAllThree() {
        fun row(n:Int,shift:Int=0): LayoutPrediction {
            val mask=IntArray(4096) { i -> if(i/64 in 20..24 && i%64 in shift until shift+n*5)
                11+(i%64-shift)/5 else 0 }
            return LayoutPrediction(Angle.Right,.84f,mask,(11 until 11+n).toSet())
        }
        assertTrue(coherentSweep(listOf(row(4),row(5,1),row(4,2))))
        assertFalse(coherentSweep(listOf(row(3),row(3),row(3))))
        assertFalse(coherentSweep(listOf(row(4),row(5),row(4,20))))
        assertFalse(coherentSweep(listOf(row(4),row(7),row(4))))
        assertFalse(coherentSweep(listOf(row(4),row(4),view(Angle.Front))))
    }
}

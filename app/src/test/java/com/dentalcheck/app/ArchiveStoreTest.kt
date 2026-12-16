package com.dentalcheck.app

import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import java.io.File

class ArchiveStoreTest {
    @get:Rule val folder=TemporaryFolder()
    private lateinit var store:ArchiveStore
    @Before fun init() { store=ArchiveStore(folder.root) }
    private fun sample(i:Int,file:File):SavedFrame {
        file.writeText("test-$i")
        return SavedFrame(Angle.entries[i],1000L+i,"Фото $i","Normal",.35f,.83f,.94f,
            IntArray(4096){ if(it==i) 11 else 0 },setOf(11,21),
            listOf(Detection(.2f,.3f,.6f,.7f,.83f)),listOf(if(i==0) null else 21),file.digest())
    }

    @Test fun reopenAndDelete() {
        val saved=store.save(5,::sample)
        val again=ArchiveStore(folder.root)
        val read=again.list().visits.single()
        assertEquals(saved.id,read.id)
        assertEquals(standardAngles,read.angles)
        assertNull(read.frames[0].numbers.single())
        assertEquals(21,read.frames[1].numbers.single())
        read.frames.forEachIndexed { i,f ->
            assertEquals("test-$i",again.image(read,i).readText())
            assertEquals(.35f,f.threshold,0f)
            assertEquals(NUMBER_ORIGIN,f.origin)
            assertEquals(MODEL_PAIR,f.models)
            assertEquals(11,f.mask[i])
            assertEquals(saved.frames[i].boxes,f.boxes)
        }
        again.delete(read.id)
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun countsSurviveRelaunchAndOldVisitHasNoInventedEvidence() {
        val visit=store.save(1) { i,file ->
            val old=sample(i,file)
            old.copy(boxes=listOf(old.boxes.single().copy(seen=2,compared=3)))
        }
        fun restored()=ArchiveStore(folder.root).list().visits.single().frames.single().boxes.single()
        assertEquals("2 из 3",restored().frequency)
        // Recreate the prior single-box format: version 1 and no counts before SHA-256.
        val dir=File(folder.root,visit.id)
        val file=File(dir,"visit.bin")
        val bytes=file.readBytes()
        val end=bytes.size-32
        bytes[1+"DentalCheck/2".length]='1'.code.toByte()
        file.writeBytes(bytes.copyOfRange(0,end-2)+bytes.copyOfRange(end,bytes.size))
        File(dir,"checksum").writeBytes(file.digest())
        assertNull(restored().frequency)
        assertEquals(.83f,restored().confidence,0f)
    }

    @Test fun pairSurvivesReopeningWithoutTwoMatches() {
        store.save(1) { _,file -> sample(3,file).copy(numbers=listOf(null), pairStarts=listOf(15)) }
        val frame=ArchiveStore(folder.root).list().visits.single().frames.single()
        assertNull(frame.numbers.single())
        assertEquals(15,frame.pairStarts.single())
        assertThrows(IllegalArgumentException::class.java) {
            store.save(1) { _,file -> sample(3,file).copy(numbers=listOf(null), pairStarts=listOf(17)) }
        }
    }

    @Test fun partialWriteIsNotPublished() {
        assertThrows(IllegalStateException::class.java) {
            store.save(3) { i,file -> if(i==2) error("test") else sample(i,file) }
        }
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun demoDoesNotEnterArchive() {
        assertThrows(IllegalArgumentException::class.java) {
            store.save(1) { i,file -> sample(i,file).copy(source="Имитация 00:04,4") }
        }
        assertTrue(store.list().visits.isEmpty())
    }

    @Test fun corruptRecordDoesNotHideOthers() {
        val broken=store.save(1,::sample)
        val other=store.save(2,::sample)
        File(folder.root,"${broken.id}/visit.bin").writeText("broken")
        assertEquals(broken.id,store.list().damaged.single())
        assertEquals(other.id,store.list().visits.single().id)
        store.delete(broken.id)
        assertEquals(2,store.list().visits.single().frames.size)
    }

    @Test fun missingOrAlteredImageIsNotShown() {
        val v=store.save(1,::sample)
        val file=store.image(v,0)
        file.writeText("altered")
        assertThrows(IllegalArgumentException::class.java) { store.image(v,0) }
        file.delete()
        assertEquals(v.id,store.list().damaged.single())
    }

    @Test fun traversalAndDuplicateAnglesRejected() {
        assertThrows(IllegalArgumentException::class.java) { store.delete("../") }
        assertThrows(IllegalArgumentException::class.java) { store.save(2) { _,file -> sample(0,file) } }
    }

    private fun fragment(i:Int,file:File)=sample(0,file).copy(
        angle=Angle.Partial,visible=emptySet(),mask=IntArray(4096),timestamp=5000L+i,
        probability=0f,numbers=listOf(null),origin="Без привязки"
    )
    @Test fun fragmentsRemainSeparateAfterRelaunch() {
        store.save(8) { i,file -> if(i<5) sample(i,file) else fragment(i,file) }
        val visit=ArchiveStore(folder.root).list().visits.single()
        assertEquals(8,visit.frames.size)
        assertEquals(3,visit.angles.count { it==Angle.Partial })
        assertEquals(listOf(5005L,5006L,5007L),visit.frames.takeLast(3).map { it.timestamp })
        assertTrue(visit.frames.takeLast(3).all { it.numbers.single()==null && it.boxes.size==1 })
    }
    @Test fun fragmentCannotClaimNumberOrExceedLimit() {
        assertThrows(IllegalArgumentException::class.java) {
            store.save(1) { i,file -> fragment(i,file).copy(numbers=listOf(11)) }
        }
        assertThrows(IllegalArgumentException::class.java) { store.save(4,::fragment) }
        assertTrue(store.list().visits.isEmpty())
    }
}

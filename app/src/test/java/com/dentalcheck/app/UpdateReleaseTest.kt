package com.dentalcheck.app

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class UpdateReleaseTest {
    private val hash = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val sample = UpdateRelease("1.0.10", 3, hash)

    @Test fun numericVersionsOnly() {
        assertTrue(isUpgrade("1.0.10", "1.0.9"))
        assertTrue(isUpgrade("1.1.0", "1.0.10"))
        assertFalse(isUpgrade("1.0.3", "1.0.3"))
        assertFalse(isUpgrade("1.0.9", "2.0.0"))
        listOf("", "1.2", "1.1.1-rc", "../1.0.9").forEach { v ->
            assertThrows(IllegalArgumentException::class.java) { sample.copy(version = v) }
        }
        assertEquals("https://github.com/DenisKrivoguz/DentalCheck/releases/download/v1.0.10/DentalCheck.apk", sample.url)
    }

    @Test fun verifiedCopy() {
        val out = ByteArrayOutputStream()
        var percent = 0
        sample.verifyStream("abc".byteInputStream(), out) { percent = it }
        assertEquals("abc",out.toString())
        assertEquals(100, percent)
    }

    @Test fun rejectDamage() {
        for (value in listOf("ab", "abcd", "abX")) {
            assertThrows(IllegalStateException::class.java) { sample.verifyStream(value.byteInputStream()) }
        }
        assertThrows(IllegalArgumentException::class.java) { sample.copy(size = 0) }
        assertThrows(IllegalArgumentException::class.java) { sample.copy(size = Long.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { sample.copy(digest = "sha256:") }
    }
}

package com.saytype.android.core.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WavTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun headerIsCanonical44ByteMono16BitPcm() {
        val expected = "RIFF".toByteArray() + bytes(0x24, 0x7D, 0x00, 0x00) +
            "WAVE".toByteArray() + "fmt ".toByteArray() + bytes(16, 0, 0, 0) +
            bytes(1, 0) + bytes(1, 0) +
            bytes(0x80, 0x3E, 0, 0) +
            bytes(0x00, 0x7D, 0, 0) +
            bytes(2, 0) + bytes(16, 0) +
            "data".toByteArray() + bytes(0x00, 0x7D, 0x00, 0x00)

        assertArrayEquals(expected, Wav.header(dataLength = 32_000))
    }

    @Test
    fun emptyClipStillDeclaresChunkSizes() {
        val header = Wav.header(0)
        assertEquals(44, header.size)
        assertArrayEquals(bytes(36, 0, 0, 0), header.copyOfRange(4, 8))
        assertArrayEquals(bytes(0, 0, 0, 0), header.copyOfRange(40, 44))
    }

    @Test
    fun durationFollowsSixteenKilohertzMono() {
        assertEquals(1_000L, Wav.durationMs(32_000))
        assertEquals(500L, Wav.durationMs(16_000))
    }
}

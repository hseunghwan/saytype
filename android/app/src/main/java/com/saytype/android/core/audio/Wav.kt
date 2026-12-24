package com.saytype.android.core.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

object Wav {
    const val SAMPLE_RATE = 16_000
    const val HEADER_SIZE = 44

    fun header(dataLength: Int, sampleRate: Int = SAMPLE_RATE): ByteArray =
        ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataLength)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataLength)
        }.array()

    fun durationMs(dataLength: Long, sampleRate: Int = SAMPLE_RATE): Long = dataLength * 1000 / (sampleRate * 2L)
}

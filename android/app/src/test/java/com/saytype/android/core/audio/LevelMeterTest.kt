package com.saytype.android.core.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class LevelMeterTest {
    private object NoJitter : Random() {
        override fun nextBits(bitCount: Int) = 0x40000000 ushr (32 - bitCount)
    }

    @Test
    fun levelMapsMinus40To0DbOntoZeroToOne() {
        assertEquals(1f, LevelMeter.level(32_767.0), 1e-4f)
        assertEquals(0.5f, LevelMeter.level(3_276.7), 1e-4f)
        assertEquals(0f, LevelMeter.level(327.67), 1e-4f)
        assertEquals(0f, LevelMeter.level(1.0), 0f)
        assertEquals(0f, LevelMeter.level(0.0), 0f)
    }

    @Test
    fun loudInputGivesFiveBarsPeakingInTheMiddle() {
        val bars = LevelMeter(NoJitter).update(ShortArray(1600) { if (it % 2 == 0) 32_767 else -32_767 })
        assertEquals(LevelMeter.BAR_COUNT, bars.size)
        assertEquals(1f, bars[2], 1e-4f)
        assertEquals(bars[0], bars[4], 0f)
        assertEquals(bars[1], bars[3], 0f)
        assert(bars[0] < bars[1] && bars[1] <= bars[2])
    }

    @Test
    fun silenceDecaysBarsTowardZero() {
        val meter = LevelMeter(NoJitter)
        val loud = meter.update(ShortArray(1600) { 10_000 })
        val quiet = meter.update(ShortArray(1600))
        for (i in loud.indices) assertEquals(loud[i] * 0.1f, quiet[i], 1e-6f)
        assertArrayEquals(FloatArray(5), LevelMeter(NoJitter).update(ShortArray(1600)), 0f)
    }
}

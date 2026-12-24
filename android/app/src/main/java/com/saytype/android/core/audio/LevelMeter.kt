package com.saytype.android.core.audio

import kotlin.math.log10
import kotlin.math.sqrt
import kotlin.random.Random

class LevelMeter(private val random: Random = Random.Default) {
    private val bars = FloatArray(BAR_COUNT)

    fun update(samples: ShortArray, count: Int = samples.size): FloatArray {
        val level = level(rms(samples, count))
        if (level < GATE) {
            for (i in bars.indices) bars[i] *= DECAY
        } else {
            for (i in bars.indices) {
                bars[i] = (WEIGHTS[i] * level * 1.2f + random.nextFloat() * 0.4f - 0.1f).coerceIn(0f, 1f)
            }
        }
        return bars.copyOf()
    }

    companion object {
        const val BAR_COUNT = 5
        const val GATE = 0.03f
        const val DECAY = 0.1f
        private val WEIGHTS = floatArrayOf(0.4f, 0.7f, 1f, 0.7f, 0.4f)

        val Silent: FloatArray get() = FloatArray(BAR_COUNT)

        fun rms(samples: ShortArray, count: Int): Double {
            if (count == 0) return 0.0
            var sum = 0.0
            for (i in 0 until count) sum += samples[i].toDouble() * samples[i]
            return sqrt(sum / count)
        }

        fun level(rms: Double): Float =
            if (rms <= 0.0) 0f else ((20 * log10(rms / 32767) + 40) / 40).toFloat().coerceIn(0f, 1f)
    }
}

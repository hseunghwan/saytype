package com.saytype.android.core.audio

import android.content.Context
import android.os.SystemClock
import com.saytype.android.core.session.AudioClip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

fun audioRecorder(context: Context, dir: File): AudioRecorder =
    WavFeedRecorder(File(context.filesDir, "debug/feed.wav"), dir, PcmRecorder(context, dir))

private class WavFeedRecorder(private val feed: File, private val dir: File, private val microphone: AudioRecorder) : AudioRecorder {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _levels = MutableStateFlow(LevelMeter.Silent)
    override val levels: StateFlow<FloatArray> = _levels.asStateFlow()

    private class Take(val samples: ShortArray, val startedAt: Long, val meter: Job)

    private var take: Take? = null

    init {
        scope.launch { microphone.levels.collect { _levels.value = it } }
    }

    override suspend fun start() {
        discard()
        if (!feed.exists()) return microphone.start()
        val samples = withContext(Dispatchers.IO) { read(feed) }
        take = Take(samples, SystemClock.elapsedRealtime(), scope.launch { play(samples) })
    }

    private suspend fun play(samples: ShortArray) {
        val meter = LevelMeter()
        for (offset in samples.indices step FRAME) {
            _levels.value = meter.update(samples.copyOfRange(offset, minOf(offset + FRAME, samples.size)))
            delay(100)
        }
        _levels.value = LevelMeter.Silent
    }

    override suspend fun stop(): AudioClip {
        val current = take ?: return microphone.stop()
        take = null
        current.meter.cancel()
        _levels.value = LevelMeter.Silent
        val elapsed = (SystemClock.elapsedRealtime() - current.startedAt) * Wav.SAMPLE_RATE / 1000
        val spoken = current.samples.copyOf(minOf(elapsed, current.samples.size.toLong()).toInt())
        return withContext(Dispatchers.IO) {
            dir.mkdirs()
            val file = File(dir, "${System.currentTimeMillis()}.wav")
            val data = ByteBuffer.allocate(spoken.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { asShortBuffer().put(spoken) }
            file.writeBytes(Wav.header(spoken.size * 2) + data.array())
            AudioClip(file.path, Wav.durationMs(spoken.size * 2L))
        }
    }

    override fun discard() {
        take?.meter?.cancel()
        take = null
        microphone.discard()
    }

    private companion object {
        const val FRAME = Wav.SAMPLE_RATE / 10

        fun read(file: File): ShortArray {
            val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.getInt(24) == Wav.SAMPLE_RATE && bytes.getShort(22).toInt() == 1 && bytes.getShort(34).toInt() == 16) {
                "Feed a 16 kHz mono 16-bit WAV"
            }
            var at = 12
            while (bytes.getInt(at) != DATA_TAG) at += 8 + bytes.getInt(at + 4)
            return ShortArray(bytes.getInt(at + 4) / 2) { bytes.getShort(at + 8 + it * 2) }
        }

        const val DATA_TAG = 0x61746164
    }
}

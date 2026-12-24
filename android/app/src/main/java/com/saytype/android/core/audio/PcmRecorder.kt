package com.saytype.android.core.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import com.saytype.android.core.session.AudioClip
import com.saytype.android.core.session.ErrorKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

class RecorderException(val kind: ErrorKind, message: String) : Exception(message)

interface AudioRecorder {
    val levels: StateFlow<FloatArray>

    suspend fun start()

    suspend fun stop(): AudioClip

    fun discard()
}

class PcmRecorder(private val context: Context, private val dir: File) : AudioRecorder {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .build()
    private val _levels = MutableStateFlow(LevelMeter.Silent)
    override val levels: StateFlow<FloatArray> = _levels.asStateFlow()

    private var take: Take? = null

    private class Take(val record: AudioRecord, val file: File, val out: RandomAccessFile, val pump: Job)

    override suspend fun start() = withContext(Dispatchers.IO) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw RecorderException(ErrorKind.Permission, "RECORD_AUDIO not granted")
        }
        discard()
        if (audioManager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            throw RecorderException(ErrorKind.AudioFailed, "audio focus denied")
        }
        val minBuffer = AudioRecord.getMinBufferSize(Wav.SAMPLE_RATE, CHANNEL, ENCODING)
        val record = AudioRecord(MediaRecorder.AudioSource.MIC, Wav.SAMPLE_RATE, CHANNEL, ENCODING, maxOf(minBuffer * 2, FRAME * 2))
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            audioManager.abandonAudioFocusRequest(focus)
            throw RecorderException(ErrorKind.AudioFailed, "AudioRecord did not initialize")
        }
        record.startRecording()
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            record.release()
            audioManager.abandonAudioFocusRequest(focus)
            throw RecorderException(ErrorKind.AudioFailed, "microphone is busy")
        }
        dir.mkdirs()
        val file = File(dir, "${System.currentTimeMillis()}.wav")
        val out = RandomAccessFile(file, "rw").apply {
            setLength(0)
            write(Wav.header(0))
        }
        take = Take(record, file, out, scope.launch { pump(record, out) })
    }

    private fun CoroutineScope.pump(record: AudioRecord, out: RandomAccessFile) {
        val meter = LevelMeter()
        val samples = ShortArray(FRAME)
        val bytes = ByteArray(FRAME * 2)
        while (isActive) {
            val read = record.read(samples, 0, FRAME)
            if (read <= 0) return
            for (i in 0 until read) {
                bytes[i * 2] = (samples[i].toInt() and 0xFF).toByte()
                bytes[i * 2 + 1] = (samples[i].toInt() shr 8 and 0xFF).toByte()
            }
            try {
                out.write(bytes, 0, read * 2)
            } catch (_: IOException) {
                return
            }
            _levels.value = meter.update(samples, read)
        }
    }

    override suspend fun stop(): AudioClip = withContext(Dispatchers.IO) {
        val current = take ?: throw RecorderException(ErrorKind.AudioFailed, "not recording")
        take = null
        current.record.stop()
        current.pump.join()
        current.record.release()
        releaseFocus()
        val dataLength = current.out.length() - Wav.HEADER_SIZE
        current.out.seek(0)
        current.out.write(Wav.header(dataLength.toInt()))
        current.out.close()
        AudioClip(current.file.path, Wav.durationMs(dataLength))
    }

    override fun discard() {
        val current = take ?: return
        take = null
        current.pump.cancel()
        current.record.stop()
        current.pump.invokeOnCompletion {
            current.record.release()
            current.out.close()
            current.file.delete()
        }
        releaseFocus()
    }

    private fun releaseFocus() {
        audioManager.abandonAudioFocusRequest(focus)
        _levels.value = LevelMeter.Silent
    }

    companion object {
        private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val FRAME = Wav.SAMPLE_RATE / 10
    }
}

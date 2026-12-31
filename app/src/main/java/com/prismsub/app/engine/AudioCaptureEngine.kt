package com.prismsub.app.engine

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import kotlin.math.sqrt

class AudioCaptureEngine(
    private val mediaProjection: MediaProjection,
) {
    companion object {
        const val SAMPLE_RATE = 16000
        private const val CHUNK_SAMPLES = 512
        private const val SILENT_WARNING_MS = 6500L
    }

    private var audioRecord: AudioRecord? = null

    @Volatile
    private var running = false

    @SuppressLint("MissingPermission")
    fun start(
        isPaused: () -> Boolean,
        onAudioFrame: (samples: FloatArray, count: Int, level: Float, silentWarning: Boolean) -> Unit,
    ) {
        val playbackConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufferBytes = maxOf(minBuf * 2, CHUNK_SAMPLES * 2 * 4)

        val record = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferBytes)
            .setAudioPlaybackCaptureConfig(playbackConfig)
            .build()

        check(record.state == AudioRecord.STATE_INITIALIZED) {
            "系统内录初始化失败，请确认录音权限与投屏授权已开启"
        }

        audioRecord = record
        running = true
        record.startRecording()

        val pcm = ShortArray(CHUNK_SAMPLES)
        val floats = FloatArray(CHUNK_SAMPLES)
        var nonZeroSeenAt = System.currentTimeMillis()
        var startedAt = nonZeroSeenAt

        try {
            while (running) {
                val read = record.read(pcm, 0, pcm.size, AudioRecord.READ_BLOCKING)
                if (read <= 0) continue

                if (isPaused()) {
                    nonZeroSeenAt = System.currentTimeMillis()
                    onAudioFrame(floats, 0, 0f, false)
                    continue
                }

                var sumSq = 0.0
                var hasNonZero = false
                for (i in 0 until read) {
                    val sample = pcm[i]
                    if (sample.toInt() != 0) hasNonZero = true
                    val norm = sample / 32768f
                    floats[i] = norm
                    sumSq += norm * norm
                }

                val rms = sqrt(sumSq / read).toFloat()
                val level = (rms * 5.2f).coerceIn(0f, 1f)
                val now = System.currentTimeMillis()
                if (hasNonZero && rms > 0.0004f) {
                    nonZeroSeenAt = now
                }
                val silentWarning = (now - startedAt > SILENT_WARNING_MS) && (now - nonZeroSeenAt > SILENT_WARNING_MS)
                onAudioFrame(floats, read, level, silentWarning)
            }
        } finally {
            stop()
        }
    }

    fun stop() {
        running = false
        runCatching {
            audioRecord?.stop()
        }
        runCatching {
            audioRecord?.release()
        }
        audioRecord = null
    }
}

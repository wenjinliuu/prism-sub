package com.prismsub.app.engine

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.TenVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.prismsub.app.model.EngineTuningConfig
import com.prismsub.app.model.VadEngineType

class VadSegmenter(
    assetManager: AssetManager,
    tuning: EngineTuningConfig,
) {
    private val windowSize: Int = when (tuning.vadEngine) {
        VadEngineType.SILERO -> 512
        VadEngineType.TEN -> 256
    }

    private val vad: Vad
    private val pending = FloatArray(windowSize)
    private var pendingCount = 0

    init {
        val config = when (tuning.vadEngine) {
            VadEngineType.SILERO -> VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = tuning.vadEngine.assetFile,
                    threshold = tuning.vadThreshold,
                    minSilenceDuration = tuning.minSilenceSec,
                    minSpeechDuration = 0.28f,
                    windowSize = 512,
                    maxSpeechDuration = tuning.maxSpeechSec,
                ),
                sampleRate = 16000,
                numThreads = 1,
                provider = "cpu",
                debug = false,
            )

            VadEngineType.TEN -> VadModelConfig(
                tenVadModelConfig = TenVadModelConfig(
                    model = tuning.vadEngine.assetFile,
                    threshold = tuning.vadThreshold,
                    minSilenceDuration = tuning.minSilenceSec,
                    minSpeechDuration = 0.28f,
                    windowSize = 256,
                    maxSpeechDuration = tuning.maxSpeechSec,
                ),
                sampleRate = 16000,
                numThreads = 1,
                provider = "cpu",
                debug = false,
            )
        }
        vad = Vad(assetManager = assetManager, config = config)
    }

    fun acceptAudio(samples: FloatArray, length: Int, onSegmentReady: (FloatArray) -> Unit): Boolean {
        var offset = 0
        while (offset < length) {
            val need = windowSize - pendingCount
            val copy = minOf(need, length - offset)
            System.arraycopy(samples, offset, pending, pendingCount, copy)
            pendingCount += copy
            offset += copy

            if (pendingCount == windowSize) {
                vad.acceptWaveform(pending)
                pendingCount = 0
                while (!vad.empty()) {
                    val seg = vad.front()
                    vad.pop()
                    if (seg.samples.size >= 4000) { // >= 0.25s
                        onSegmentReady(seg.samples)
                    }
                }
            }
        }
        return vad.isSpeechDetected()
    }

    fun flush(onSegmentReady: (FloatArray) -> Unit) {
        vad.flush()
        while (!vad.empty()) {
            val seg = vad.front()
            vad.pop()
            if (seg.samples.size >= 4000) {
                onSegmentReady(seg.samples)
            }
        }
        pendingCount = 0
    }

    fun reset() {
        vad.reset()
        pendingCount = 0
    }

    fun release() {
        vad.release()
    }
}

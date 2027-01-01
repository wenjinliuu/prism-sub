package com.prismsub.app.engine

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.TenVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.prismsub.app.model.EngineTuningConfig
import com.prismsub.app.model.VadEngineType
import kotlin.math.sqrt

/**
 * Low-latency streaming speech segmenter backed by sherpa-onnx VAD probability detection
 * plus an explicit hard-ceiling energy-valley splitter.
 *
 * Why: sherpa-onnx's internal maxSpeechDuration does not reliably force-split continuous
 * YouTube/podcast narration without long pauses (causing 14s-16s stalls). Here we track
 * active speech directly frame-by-frame and guarantee every emitted chunk stays <= maxSpeechSec,
 * cutting cleanly at the quietest micro-gap in the trailing 0.75s window with a 120ms overlap.
 */
class VadSegmenter(
    assetManager: AssetManager,
    private val tuning: EngineTuningConfig,
) {
    companion object {
        private const val SAMPLE_RATE = 16000
        private const val PRE_ROLL_SAMPLES = 3200 // 200ms leading attack
        private const val OVERLAP_SAMPLES = 1920  // 120ms carry-over on forced split
        private const val MIN_EMIT_SAMPLES = 7200 // 450ms minimum speech to suppress clicks
    }

    private val windowSize: Int = when (tuning.vadEngine) {
        VadEngineType.SILERO -> 512 // 32ms
        VadEngineType.TEN -> 256    // 16ms
    }

    private val maxSpeechSamples: Int = (tuning.maxSpeechSec.coerceIn(2.0f, 10.0f) * SAMPLE_RATE).toInt()
    private val minSilenceFrames: Int =
        ((tuning.minSilenceSec.coerceIn(0.18f, 1.0f) * SAMPLE_RATE) / windowSize).toInt().coerceAtLeast(4)

    private val vad: Vad
    private val pending = FloatArray(windowSize)
    private var pendingCount = 0

    // Pre-roll ring buffer to avoid clipping the first consonant
    private val preRoll = FloatArray(PRE_ROLL_SAMPLES)
    private var preRollPos = 0
    private var preRollFilled = 0

    // Active speech accumulation buffer (pre-allocated, zero GC churn)
    private val speechCapacity = maxSpeechSamples + SAMPLE_RATE * 2
    private val speechBuf = FloatArray(speechCapacity)
    private var speechLen = 0

    // Per-frame RMS energy history aligned with speechBuf frames for finding word-gap valleys
    private val maxFrames = (speechCapacity / windowSize) + 8
    private val frameRms = FloatArray(maxFrames)
    private var frameCount = 0

    private var inSpeech = false
    private var silenceFrames = 0

    init {
        val config = when (tuning.vadEngine) {
            VadEngineType.SILERO -> VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = tuning.vadEngine.assetFile,
                    threshold = tuning.vadThreshold,
                    minSilenceDuration = 0.25f,
                    minSpeechDuration = 0.16f,
                    windowSize = 512,
                    maxSpeechDuration = tuning.maxSpeechSec,
                ),
                sampleRate = SAMPLE_RATE,
                numThreads = 1,
                provider = "cpu",
                debug = false,
            )

            VadEngineType.TEN -> VadModelConfig(
                tenVadModelConfig = TenVadModelConfig(
                    model = tuning.vadEngine.assetFile,
                    threshold = tuning.vadThreshold,
                    minSilenceDuration = 0.25f,
                    minSpeechDuration = 0.16f,
                    windowSize = 256,
                    maxSpeechDuration = tuning.maxSpeechSec,
                ),
                sampleRate = SAMPLE_RATE,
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
                processWindow(pending, onSegmentReady)
                pendingCount = 0
            }
        }
        return inSpeech
    }

    private fun processWindow(frame: FloatArray, onSegmentReady: (FloatArray) -> Unit) {
        vad.acceptWaveform(frame)
        // Drain sherpa-onnx's internal segment queue so it never accumulates memory
        while (!vad.empty()) {
            vad.pop()
        }

        val speakingNow = vad.isSpeechDetected()
        val rms = computeRms(frame)

        if (!inSpeech) {
            pushPreRoll(frame)
            if (speakingNow) {
                inSpeech = true
                silenceFrames = 0
                speechLen = 0
                frameCount = 0
                copyPreRollIntoSpeech()
                appendSpeechFrame(frame, rms)
            }
            return
        }

        // Currently in speech
        appendSpeechFrame(frame, rms)

        if (speakingNow) {
            silenceFrames = 0
        } else {
            silenceFrames++
        }

        // Condition 1: natural pause detected
        if (silenceFrames >= minSilenceFrames) {
            // Trim most of the trailing silence while keeping ~100ms tail
            val keepTail = minOf(1600, silenceFrames * windowSize)
            val trimSamples = (silenceFrames * windowSize - keepTail).coerceAtLeast(0)
            val emitLen = (speechLen - trimSamples).coerceAtLeast(0)
            if (emitLen >= MIN_EMIT_SAMPLES) {
                onSegmentReady(speechBuf.copyOf(emitLen))
            }
            inSpeech = false
            speechLen = 0
            frameCount = 0
            silenceFrames = 0
            preRollFilled = 0
            preRollPos = 0
            return
        }

        // Condition 2: hard ceiling reached on continuous narration -> split at quietest word gap
        if (speechLen >= maxSpeechSamples) {
            val searchFrames = ((0.80f * SAMPLE_RATE) / windowSize).toInt().coerceAtLeast(4)
            val startFrame = (frameCount - searchFrames).coerceAtLeast(frameCount / 2)
            var minIdx = frameCount - 1
            var minEnergy = Float.MAX_VALUE
            for (i in startFrame until frameCount) {
                if (frameRms[i] < minEnergy) {
                    minEnergy = frameRms[i]
                    minIdx = i
                }
            }

            val framesFromEnd = (frameCount - 1) - minIdx
            val cutPos = (speechLen - framesFromEnd * windowSize)
                .coerceIn(MIN_EMIT_SAMPLES, speechLen)

            onSegmentReady(speechBuf.copyOf(cutPos))

            // Carry over remainder plus a tiny overlap so no word across the boundary is dropped
            val carryStart = (cutPos - OVERLAP_SAMPLES).coerceAtLeast(0)
            val carryLen = speechLen - carryStart
            if (carryLen > 0) {
                System.arraycopy(speechBuf, carryStart, speechBuf, 0, carryLen)
                speechLen = carryLen
                val carryFrames = (carryLen / windowSize).coerceIn(0, maxFrames - 1)
                val rmsSrcStart = (frameCount - carryFrames).coerceAtLeast(0)
                for (i in 0 until carryFrames) {
                    frameRms[i] = frameRms[rmsSrcStart + i]
                }
                frameCount = carryFrames
            } else {
                speechLen = 0
                frameCount = 0
            }
            silenceFrames = 0
        }
    }

    private fun pushPreRoll(frame: FloatArray) {
        for (sample in frame) {
            preRoll[preRollPos] = sample
            preRollPos = (preRollPos + 1) % PRE_ROLL_SAMPLES
            if (preRollFilled < PRE_ROLL_SAMPLES) {
                preRollFilled++
            }
        }
    }

    private fun copyPreRollIntoSpeech() {
        if (preRollFilled == 0) return
        val start = if (preRollFilled == PRE_ROLL_SAMPLES) preRollPos else 0
        val firstPart = minOf(preRollFilled, PRE_ROLL_SAMPLES - start)
        System.arraycopy(preRoll, start, speechBuf, 0, firstPart)
        val remaining = preRollFilled - firstPart
        if (remaining > 0) {
            System.arraycopy(preRoll, 0, speechBuf, firstPart, remaining)
        }
        speechLen = preRollFilled
        val preFrames = preRollFilled / windowSize
        for (i in 0 until minOf(preFrames, maxFrames)) {
            frameRms[i] = 0.05f
        }
        frameCount = minOf(preFrames, maxFrames)
    }

    private fun appendSpeechFrame(frame: FloatArray, rms: Float) {
        if (speechLen + frame.size <= speechCapacity) {
            System.arraycopy(frame, 0, speechBuf, speechLen, frame.size)
            speechLen += frame.size
            if (frameCount < maxFrames) {
                frameRms[frameCount] = rms
                frameCount++
            }
        }
    }

    private fun computeRms(frame: FloatArray): Float {
        var sumSq = 0.0
        for (s in frame) {
            sumSq += s * s
        }
        return sqrt(sumSq / frame.size).toFloat()
    }

    fun flush(onSegmentReady: (FloatArray) -> Unit) {
        if (inSpeech && speechLen >= MIN_EMIT_SAMPLES) {
            onSegmentReady(speechBuf.copyOf(speechLen))
        }
        reset()
    }

    fun reset() {
        vad.reset()
        pendingCount = 0
        inSpeech = false
        speechLen = 0
        frameCount = 0
        silenceFrames = 0
        preRollFilled = 0
        preRollPos = 0
    }

    fun release() {
        vad.release()
    }
}

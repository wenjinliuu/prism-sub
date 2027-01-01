package com.prismsub.app.engine

import com.k2fsa.sherpa.onnx.OfflineFunAsrNanoModelConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineQwen3AsrModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.prismsub.app.model.AsrModelFamily
import com.prismsub.app.model.AsrModelSpec
import com.prismsub.app.model.SourceLanguage
import java.io.File

class AsrEngine {

    private var recognizer: OfflineRecognizer? = null
    private var loadedSpec: AsrModelSpec? = null

    fun load(spec: AsrModelSpec, modelDir: File, sourceLang: SourceLanguage, numThreads: Int) {
        release()
        require(modelDir.isDirectory) { "听写模型目录不存在：${spec.name}" }

        val modelConfig = buildModelConfig(spec, modelDir, sourceLang, numThreads)
        val config = OfflineRecognizerConfig(
            modelConfig = modelConfig,
            decodingMethod = "greedy_search",
        )
        recognizer = OfflineRecognizer(assetManager = null, config = config)
        loadedSpec = spec
    }

    fun transcribe(
        samples: FloatArray,
        sampleRate: Int = 16000,
        sourceLangHint: SourceLanguage = SourceLanguage.AUTO,
    ): Pair<String, Long> {
        val rec = recognizer ?: return "" to 0L
        val t0 = System.currentTimeMillis()
        val stream = rec.createStream()
        val rawText = try {
            stream.acceptWaveform(samples, sampleRate)
            rec.decode(stream)
            rec.getResult(stream).text
        } finally {
            stream.release()
        }
        val elapsed = System.currentTimeMillis() - t0
        val cleaned = sanitizeAsrText(rawText, sourceLangHint)
        return cleaned to elapsed
    }

    fun release() {
        recognizer?.release()
        recognizer = null
        loadedSpec = null
    }

    private fun buildModelConfig(
        spec: AsrModelSpec,
        dir: File,
        sourceLang: SourceLanguage,
        numThreads: Int,
    ): OfflineModelConfig {
        val files = dir.listFiles()?.toList() ?: emptyList()

        fun findFile(vararg predicates: (File) -> Boolean): String {
            for (p in predicates) {
                files.firstOrNull(p)?.let { return it.absolutePath }
            }
            return ""
        }

        val tokens = findFile({ it.name == "tokens.txt" }, { it.name.endsWith("tokens.txt") })

        return when (spec.family) {
            AsrModelFamily.QWEN3_ASR -> {
                val conv = findFile({ it.name.contains("conv_frontend") && it.name.endsWith(".onnx") })
                val enc = findFile(
                    { it.name.contains("encoder") && it.name.contains("int8") && it.name.endsWith(".onnx") },
                    { it.name.contains("encoder") && it.name.endsWith(".onnx") },
                )
                val dec = findFile(
                    { it.name.contains("decoder") && it.name.contains("int8") && it.name.endsWith(".onnx") },
                    { it.name.contains("decoder") && it.name.endsWith(".onnx") },
                )
                val tokenizerDir = files.firstOrNull { it.isDirectory && it.name.contains("tokenizer") }?.absolutePath
                    ?: File(dir, "tokenizer").absolutePath
                require(conv.isNotBlank() && enc.isNotBlank() && dec.isNotBlank()) {
                    "Qwen3-ASR 模型文件不完整，请重新下载"
                }
                OfflineModelConfig(
                    qwen3Asr = OfflineQwen3AsrModelConfig(
                        convFrontend = conv,
                        encoder = enc,
                        decoder = dec,
                        tokenizer = tokenizerDir,
                        maxTotalLen = 512,
                        maxNewTokens = 128,
                    ),
                    numThreads = numThreads,
                    provider = "cpu",
                    debug = false,
                )
            }

            AsrModelFamily.SENSE_VOICE -> {
                val model = findFile(
                    { it.name.endsWith(".int8.onnx") },
                    { it.name.endsWith(".onnx") },
                )
                require(model.isNotBlank() && tokens.isNotBlank()) {
                    "SenseVoice 模型文件不完整，请重新下载"
                }
                val svLang = when (sourceLang) {
                    SourceLanguage.AUTO -> "auto"
                    SourceLanguage.JA -> "ja"
                    SourceLanguage.EN -> "en"
                    SourceLanguage.KO -> "ko"
                    SourceLanguage.ZH -> "zh"
                }
                OfflineModelConfig(
                    senseVoice = OfflineSenseVoiceModelConfig(
                        model = model,
                        language = svLang,
                        useInverseTextNormalization = true,
                    ),
                    tokens = tokens,
                    numThreads = numThreads,
                    provider = "cpu",
                    debug = false,
                )
            }

            AsrModelFamily.FUNASR_NANO -> {
                val adapter = findFile({ it.name.contains("encoder") && it.name.endsWith(".onnx") })
                val llm = findFile({ it.name.contains("llm") && it.name.endsWith(".onnx") })
                val emb = findFile({ it.name.contains("embedding") && it.name.endsWith(".onnx") })
                val tokenizerDir = files.firstOrNull { it.isDirectory && it.name.contains("tokenizer") }?.absolutePath
                    ?: dir.absolutePath
                require(adapter.isNotBlank() && llm.isNotBlank() && emb.isNotBlank()) {
                    "FunASR-Nano 模型文件不完整，请重新下载"
                }
                OfflineModelConfig(
                    funasrNano = OfflineFunAsrNanoModelConfig(
                        encoderAdaptor = adapter,
                        llm = llm,
                        embedding = emb,
                        tokenizer = tokenizerDir,
                        language = if (sourceLang == SourceLanguage.AUTO) "" else sourceLang.code,
                        itn = true,
                    ),
                    numThreads = numThreads,
                    provider = "cpu",
                    debug = false,
                )
            }

            AsrModelFamily.PARAKEET_TDT -> {
                val enc = findFile({ it.name.contains("encoder") && it.name.endsWith(".onnx") })
                val dec = findFile({ it.name.contains("decoder") && it.name.endsWith(".onnx") })
                val joiner = findFile({ it.name.contains("joiner") && it.name.endsWith(".onnx") })
                require(enc.isNotBlank() && dec.isNotBlank() && joiner.isNotBlank() && tokens.isNotBlank()) {
                    "Parakeet TDT 模型文件不完整，请重新下载"
                }
                OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = enc,
                        decoder = dec,
                        joiner = joiner,
                    ),
                    tokens = tokens,
                    modelType = "nemo_transducer",
                    numThreads = numThreads,
                    provider = "cpu",
                    debug = false,
                )
            }
        }
    }

    private fun sanitizeAsrText(raw: String, sourceLangHint: SourceLanguage): String {
        var text = raw.replace(Regex("<\\|[^|]+\\|>"), "").trim()
        text = text.replace(Regex("\\s+"), " ").trim()
        if (text.length < 2) return ""

        // Strip common video silence hallucinations
        val lowered = text.lowercase()
        val phantomSet = setOf(
            "ご視聴ありがとうございました",
            "ご視聴ありがとうございます",
            "チャンネル登録お願いします",
            "字幕は自動生成されています",
            "thank you for watching",
            "thanks for watching",
            "subscribe to my channel",
            "subtitles by",
            "mbc 뉴스",
        )
        if (phantomSet.any { lowered == it || (lowered.contains(it) && text.length <= it.length + 6) }) {
            return ""
        }

        // Reject pure punctuation / symbol noise
        if (!text.any { it.isLetterOrDigit() }) return ""

        // Reject stray 2-4 char Cyrillic noise hallucinations (e.g. "сть") on non-Russian video audio
        val cyrillicCount = text.count { it in '\u0400'..'\u04FF' }
        if (cyrillicCount > 0 && text.length <= 5) return ""

        // When user explicitly pins EN, ignore stray 2-3 char CJK noise blips
        if (sourceLangHint == SourceLanguage.EN && text.length <= 4 && text.none { it in 'A'..'Z' || it in 'a'..'z' }) {
            return ""
        }

        // Reject single-character or 2-character runaway loops (e.g. ああああああああ)
        val compact = text.replace(" ", "")
        if (compact.length >= 10 && compact.toSet().size <= 2) {
            return ""
        }
        return text
    }
}

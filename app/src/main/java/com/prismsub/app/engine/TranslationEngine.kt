package com.prismsub.app.engine

import com.prismsub.app.model.MtModelSpec
import com.prismsub.app.model.MtPromptFamily
import com.prismsub.app.model.SourceLanguage
import com.prismsub.app.model.TargetLanguage
import java.io.File

class TranslationEngine(private val nativeLibDir: String) {

    private val history = ArrayDeque<Pair<String, String>>()
    private var currentSpec: MtModelSpec? = null
    private var currentPath: String = ""

    fun load(spec: MtModelSpec, modelFile: File, nCtx: Int, nThreads: Int) {
        require(modelFile.isFile) { "翻译模型文件不存在：${modelFile.name}" }
        LlamaBridge.init(nativeLibDir)
        val rc = LlamaBridge.loadModel(modelFile.absolutePath, nCtx, nThreads)
        if (rc != 0) {
            throw IllegalStateException("加载 GGUF 模型失败 (code=$rc)，请检查物理内存余量或模型完整性")
        }
        currentSpec = spec
        currentPath = modelFile.absolutePath
        history.clear()
    }

    fun clearHistory() {
        history.clear()
    }

    fun cancelActive() {
        LlamaBridge.cancel()
    }

    fun unload() {
        LlamaBridge.unload()
        currentSpec = null
        currentPath = ""
        history.clear()
    }

    fun translateUtterance(
        sourceText: String,
        sourceLang: SourceLanguage,
        targetLang: TargetLanguage,
        historyTurns: Int,
        onPartial: ((String) -> Unit)? = null,
    ): LlamaTranslationResult {
        val spec = currentSpec ?: return LlamaTranslationResult("", 0, 0, 0, false, "模型未加载")
        val cleanedInput = sourceText.trim()
        if (cleanedInput.isEmpty()) {
            return LlamaTranslationResult("", 0, 0, 0, false)
        }

        // Skip translation if input is already in target language when explicitly matched
        if (shouldBypassTranslation(cleanedInput, sourceLang, targetLang)) {
            return LlamaTranslationResult(cleanedInput, 0, 0, 0, false)
        }

        val ctxSlice = if (historyTurns > 0) history.takeLast(historyTurns) else emptyList()
        val (sysPrompt, usrPrompt, params) = buildPrompt(spec.family, cleanedInput, sourceLang, targetLang, ctxSlice)
        val adaptiveMaxTokens = (cleanedInput.length * 3).coerceIn(48, params.maxTokens)

        val streamBuf = StringBuilder()
        var lastEmitMs = 0L
        val callback = if (onPartial != null) {
            object : LlamaTokenCallback {
                override fun onToken(token: String) {
                    streamBuf.append(token)
                    val now = System.currentTimeMillis()
                    if (now - lastEmitMs >= 90L) {
                        lastEmitMs = now
                        val preview = cleanSubtitleOutput(streamBuf.toString())
                        if (preview.isNotEmpty() && !looksLikeRepetitionCollapse(cleanedInput, preview)) {
                            onPartial(preview)
                        }
                    }
                }
            }
        } else {
            null
        }

        val result = LlamaBridge.translate(
            systemPrompt = sysPrompt,
            userPrompt = usrPrompt,
            maxTokens = adaptiveMaxTokens,
            temperature = params.temperature,
            topP = params.topP,
            topK = params.topK,
            repeatPenalty = params.repeatPenalty,
            callback = callback,
        )

        if (result.cancelled || result.error != null) {
            return result
        }

        val cleaned = cleanSubtitleOutput(result.text)
        if (cleaned.isBlank() || looksLikeRepetitionCollapse(cleanedInput, cleaned)) {
            return result.copy(text = "", error = "输出异常已自动拦截")
        }

        if (historyTurns > 0) {
            history.addLast(cleanedInput to cleaned)
            while (history.size > 6) {
                history.removeFirst()
            }
        }

        return result.copy(text = cleaned)
    }

    private data class SamplingConfig(
        val maxTokens: Int,
        val temperature: Float,
        val topP: Float,
        val topK: Int,
        val repeatPenalty: Float,
    )

    private fun buildPrompt(
        family: MtPromptFamily,
        sourceText: String,
        sourceLang: SourceLanguage,
        targetLang: TargetLanguage,
        ctx: List<Pair<String, String>>,
    ): Triple<String, String, SamplingConfig> {
        val ctxTextZh = if (ctx.isNotEmpty()) {
            buildString {
                append("前文（仅参考勿复述）：\n")
                ctx.forEach { (s, t) -> append(s).append(" -> ").append(t).append('\n') }
            }
        } else {
            ""
        }

        return when (family) {
            MtPromptFamily.HY_MT3 -> {
                val langHint = if (sourceLang == SourceLanguage.AUTO) "" else sourceLang.promptNameZh
                val userPrompt = if (targetLang == TargetLanguage.ZH_CN) {
                    "${ctxTextZh}将以下${langHint}台词译为自然口语简体中文，仅输出译文：\n$sourceText"
                } else {
                    "Translate into natural ${targetLang.promptNameEn}, output only the translation:\n$sourceText"
                }
                Triple("", userPrompt, SamplingConfig(128, 0.35f, 0.60f, 20, 1.06f))
            }

            MtPromptFamily.GALTRANSL -> {
                val sys = "将日文影视对白直白自然地翻译为简体中文，仅输出译文。"
                val hist = if (ctx.isNotEmpty()) {
                    "前文：\n" + ctx.joinToString("\n") { (s, t) -> "$s -> $t" } + "\n"
                } else {
                    ""
                }
                val user = "${hist}翻译：\n$sourceText"
                Triple(sys, user, SamplingConfig(128, 0.25f, 0.80f, 40, 1.08f))
            }

            MtPromptFamily.TRANSLATE_GEMMA -> {
                val srcName = if (sourceLang == SourceLanguage.AUTO) "source" else sourceLang.promptNameEn
                val hist = if (ctx.isNotEmpty()) {
                    "Context:\n" + ctx.joinToString("\n") { (s, t) -> "$s => $t" } + "\n"
                } else {
                    ""
                }
                val user = "${hist}Translate ($srcName -> ${targetLang.promptNameEn}), output only translation:\n$sourceText"
                Triple("", user, SamplingConfig(128, 0.20f, 0.85f, 30, 1.05f))
            }

            MtPromptFamily.GENERIC -> {
                val sys = "将字幕准确译为自然${targetLang.promptNameZh}，仅输出译文。"
                val user = "${ctxTextZh}$sourceText"
                Triple(sys, user, SamplingConfig(128, 0.30f, 0.70f, 30, 1.06f))
            }
        }
    }

    private fun shouldBypassTranslation(
        text: String,
        sourceLang: SourceLanguage,
        targetLang: TargetLanguage,
    ): Boolean {
        if (sourceLang == SourceLanguage.ZH && targetLang == TargetLanguage.ZH_CN) return true
        if (sourceLang == SourceLanguage.EN && targetLang == TargetLanguage.EN) return true
        if (sourceLang == SourceLanguage.JA && targetLang == TargetLanguage.JA) return true
        // In AUTO -> ZH_CN mode, skip if purely Chinese characters without Japanese kana or Latin words
        if (sourceLang == SourceLanguage.AUTO && targetLang == TargetLanguage.ZH_CN) {
            val hasKana = text.any { it in '\u3040'..'\u30FF' }
            val hasLatinWords = Regex("[A-Za-z]{2,}").containsMatchIn(text)
            val hasHangul = text.any { it in '\uAC00'..'\uD7AF' }
            val hasHan = text.any { it in '\u4E00'..'\u9FFF' }
            if (hasHan && !hasKana && !hasLatinWords && !hasHangul) {
                return true
            }
        }
        return false
    }

    private fun cleanSubtitleOutput(raw: String): String {
        var s = raw.trim()
        // Drop thinking tags if a generalist GGUF is imported locally
        s = s.replace(Regex("<think>[\\s\\S]*?</think>"), "").trim()
        if (s.startsWith("<think>")) return ""
        // Keep only concise lines and strip common model prefixes
        s = s.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { it.startsWith("注：") || it.startsWith("Note:") || it.startsWith("说明：") }
            .joinToString(" ")
        s = s.replace(Regex("^(译文|翻译|中文|Translation)\\s*[:：]\\s*", RegexOption.IGNORE_CASE), "")
        if (s.length >= 2 && ((s.startsWith("「") && s.endsWith("」")) || (s.startsWith("\"") && s.endsWith("\"")))) {
            s = s.substring(1, s.length - 1).trim()
        }
        return s.trim()
    }

    private fun looksLikeRepetitionCollapse(src: String, out: String): Boolean {
        if (out.length >= 70 && out.length > maxOf(55, src.length * 5)) {
            val compact = out.replace(Regex("\\s+"), "")
            val unique = compact.toSet().size
            if (unique <= maxOf(6, compact.length / 10)) {
                return true
            }
        }
        return false
    }
}

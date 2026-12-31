package com.prismsub.app.engine

interface LlamaTokenCallback {
    fun onToken(token: String)
}

data class LlamaTranslationResult(
    val text: String,
    val promptMs: Long,
    val genMs: Long,
    val genTokens: Int,
    val cancelled: Boolean,
    val error: String? = null,
) {
    val tokensPerSec: Float
        get() = if (genMs > 0 && genTokens > 0) (genTokens * 1000f) / genMs else 0f
}

object LlamaBridge {
    @Volatile
    private var loadedLib = false

    private fun ensureLibrary() {
        if (!loadedLib) {
            synchronized(this) {
                if (!loadedLib) {
                    System.loadLibrary("prismsub_llama")
                    loadedLib = true
                }
            }
        }
    }

    fun init(nativeLibDir: String) {
        ensureLibrary()
        nativeInit(nativeLibDir)
    }

    fun loadModel(modelPath: String, nCtx: Int, nThreads: Int): Int {
        ensureLibrary()
        return nativeLoadModel(modelPath, nCtx, nThreads)
    }

    fun translate(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 180,
        temperature: Float = 0.4f,
        topP: Float = 0.6f,
        topK: Int = 20,
        repeatPenalty: Float = 1.05f,
        callback: LlamaTokenCallback? = null,
    ): LlamaTranslationResult {
        ensureLibrary()
        val raw = nativeTranslate(
            systemPrompt,
            userPrompt,
            maxTokens,
            temperature,
            topP,
            topK,
            repeatPenalty,
            callback,
        )
        val newlineIdx = raw.indexOf('\n')
        val header = if (newlineIdx >= 0) raw.substring(0, newlineIdx) else raw
        val body = if (newlineIdx >= 0) raw.substring(newlineIdx + 1) else ""
        val parts = header.split('\t')
        val ok = parts.getOrNull(0) == "OK"
        val promptMs = parts.getOrNull(1)?.toLongOrNull() ?: 0L
        val genMs = parts.getOrNull(2)?.toLongOrNull() ?: 0L
        val genTokens = parts.getOrNull(3)?.toIntOrNull() ?: 0
        val cancelled = parts.getOrNull(4) == "1"
        return if (ok) {
            LlamaTranslationResult(
                text = body,
                promptMs = promptMs,
                genMs = genMs,
                genTokens = genTokens,
                cancelled = cancelled,
            )
        } else {
            LlamaTranslationResult(
                text = "",
                promptMs = promptMs,
                genMs = genMs,
                genTokens = genTokens,
                cancelled = cancelled,
                error = body.ifBlank { "推理引擎返回错误" },
            )
        }
    }

    fun cancel() {
        if (loadedLib) nativeCancel()
    }

    fun unload() {
        if (loadedLib) nativeUnload()
    }

    fun systemInfo(): String {
        ensureLibrary()
        return nativeSystemInfo()
    }

    private external fun nativeInit(nativeLibDir: String)
    private external fun nativeLoadModel(modelPath: String, nCtx: Int, nThreads: Int): Int
    private external fun nativeTranslate(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        repeatPenalty: Float,
        callback: LlamaTokenCallback?,
    ): String

    private external fun nativeCancel()
    private external fun nativeUnload()
    private external fun nativeSystemInfo(): String
}

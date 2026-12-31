package com.prismsub.app.model

object ModelCatalog {
    const val DEFAULT_ASR_ID = "qwen3-asr-0.6b-int8"
    const val DEFAULT_MT_ID = "hy-mt3-7b-q4"

    val asrModels: List<AsrModelSpec> = listOf(
        AsrModelSpec(
            id = "qwen3-asr-0.6b-int8",
            name = "Qwen3-ASR 0.6B",
            subtitle = "新一代多语统一听写，中英日及口音综合均衡度第一梯队",
            family = AsrModelFamily.QWEN3_ASR,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25.tar.bz2",
            archiveFileName = "sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25.tar.bz2",
            extractedDirName = "sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25",
            sizeBytes = 878_702_423L,
            estimatedRamMb = 1050,
            languagesBadge = "30+ 语种 · 多口音",
            recommendedTag = "首发主力",
        ),
        AsrModelSpec(
            id = "sensevoice-small-int8",
            name = "SenseVoice Small",
            subtitle = "极轻超快，给 7B 翻译腾出最大物理内存余量，抗爆内存首选",
            family = AsrModelFamily.SENSE_VOICE,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2",
            archiveFileName = "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2",
            extractedDirName = "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09",
            sizeBytes = 165_783_878L,
            estimatedRamMb = 350,
            languagesBadge = "中 / 英 / 日 / 韩 / 粤",
            recommendedTag = "省内存搭档",
        ),
        AsrModelSpec(
            id = "funasr-nano-int8",
            name = "FunASR Nano",
            subtitle = "融合语言模型底座的紧凑听写，复杂环境音与混说容错更强",
            family = AsrModelFamily.FUNASR_NANO,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-funasr-nano-int8-2025-12-17.tar.bz2",
            archiveFileName = "sherpa-onnx-sense-voice-funasr-nano-int8-2025-12-17.tar.bz2",
            extractedDirName = "sherpa-onnx-sense-voice-funasr-nano-int8-2025-12-17",
            sizeBytes = 187_693_225L,
            estimatedRamMb = 820,
            languagesBadge = "中 / 英 / 日 · 抗噪",
        ),
        AsrModelSpec(
            id = "parakeet-tdt-0.6b-v3-int8",
            name = "Parakeet TDT 0.6B v3",
            subtitle = "NVIDIA 极速英文与欧语听写标杆，几乎零等待延迟",
            family = AsrModelFamily.PARAKEET_TDT,
            downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2",
            archiveFileName = "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2",
            extractedDirName = "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8",
            sizeBytes = 488_140_948L,
            estimatedRamMb = 720,
            languagesBadge = "英文 / 欧语专精",
        ),
    )

    val mtModels: List<MtModelSpec> = listOf(
        MtModelSpec(
            id = "hy-mt3-7b-q4",
            name = "Hy-MT3 7B (Q4_K_M)",
            subtitle = "腾讯第三代 102 语种旗舰翻译，画质拉满、无审查、上下文理解极强",
            family = MtPromptFamily.HY_MT3,
            downloadUrl = "https://huggingface.co/tencent/Hy-MT3-7B-GGUF/resolve/main/Hy-MT3-7B-Q4_K_M.gguf",
            fileName = "Hy-MT3-7B-Q4_K_M.gguf",
            sizeBytes = 5_145_531_232L,
            estimatedRamMb = 5500,
            languagesBadge = "102 语种 · 旗舰满血",
            recommendedTag = "首发开路",
        ),
        MtModelSpec(
            id = "hy-mt3-7b-iq2",
            name = "Hy-MT3 7B (IQ2 紧凑版)",
            subtitle = "官方 7B 极限压缩版，为 12GB 内存平板多省 1.3GB 空间，防杀后台",
            family = MtPromptFamily.HY_MT3,
            downloadUrl = "https://huggingface.co/tencent/Hy-MT3-7B-GGUF/resolve/main/Hy-MT3-7B-IQ2.gguf",
            fileName = "Hy-MT3-7B-IQ2.gguf",
            sizeBytes = 3_868_365_664L,
            estimatedRamMb = 4200,
            languagesBadge = "102 语种 · 12GB 友好",
            recommendedTag = "7B 省内存",
        ),
        MtModelSpec(
            id = "hy-mt3-1.8b-q4",
            name = "Hy-MT3 1.8B (Q4_K_M)",
            subtitle = "超快全能小钢炮，快语速绝不排队，机身凉快且极稳不闪退",
            family = MtPromptFamily.HY_MT3,
            downloadUrl = "https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF/resolve/main/Hy-MT3-1.8B-Q4_K_M.gguf",
            fileName = "Hy-MT3-1.8B-Q4_K_M.gguf",
            sizeBytes = 1_348_432_160L,
            estimatedRamMb = 1650,
            languagesBadge = "102 语种 · 极速保底",
        ),
        MtModelSpec(
            id = "galtransl-v4-4b-q5",
            name = "GalTransl v4 4B (Q5_K_S)",
            subtitle = "日译中影视/口语偏科战神，直白自然、懂称呼与语气、无审查",
            family = MtPromptFamily.GALTRANSL,
            downloadUrl = "https://huggingface.co/SakuraLLM/GalTransl-v4-4B-2601/resolve/main/Galtransl-v4-4B-2601-Q5_K_S.gguf",
            fileName = "Galtransl-v4-4B-2601-Q5_K_S.gguf",
            sizeBytes = 2_823_707_232L,
            estimatedRamMb = 3200,
            languagesBadge = "日译中口语专精",
        ),
        MtModelSpec(
            id = "translategemma-4b-q4",
            name = "TranslateGemma 4B (Q4_K_M)",
            subtitle = "Google 55 语种指令翻译模型，英文科技/纪录片长难句非常细腻",
            family = MtPromptFamily.TRANSLATE_GEMMA,
            downloadUrl = "https://huggingface.co/mradermacher/translategemma-4b-it-GGUF/resolve/main/translategemma-4b-it.Q4_K_M.gguf",
            fileName = "translategemma-4b-it.Q4_K_M.gguf",
            sizeBytes = 2_489_909_760L,
            estimatedRamMb = 2900,
            languagesBadge = "55 语种 · 英文细腻",
        ),
    )

    val presets: List<ScenePreset> = listOf(
        ScenePreset(
            id = "flagship_all",
            name = "综合旗舰 0.6B+7B",
            tagline = "百语通吃 · 翻译上限拉满",
            asrId = "qwen3-asr-0.6b-int8",
            mtId = "hy-mt3-7b-q4",
            defaultSource = SourceLanguage.AUTO,
        ),
        ScenePreset(
            id = "compact_7b",
            name = "12G 稳态 7B",
            tagline = "轻量化耳朵 + 7B 紧凑档",
            asrId = "sensevoice-small-int8",
            mtId = "hy-mt3-7b-iq2",
            defaultSource = SourceLanguage.AUTO,
        ),
        ScenePreset(
            id = "ja_spoken",
            name = "日语口语专精",
            tagline = "日译中直白自然 · 黄金平衡",
            asrId = "qwen3-asr-0.6b-int8",
            mtId = "galtransl-v4-4b-q5",
            defaultSource = SourceLanguage.JA,
        ),
        ScenePreset(
            id = "en_cinema",
            name = "英文极速精翻",
            tagline = "YouTube 播客/科技低延迟",
            asrId = "parakeet-tdt-0.6b-v3-int8",
            mtId = "translategemma-4b-q4",
            defaultSource = SourceLanguage.EN,
        ),
        ScenePreset(
            id = "turbo_all",
            name = "极速全能 1.8B",
            tagline = "超低功耗 · 永不排队",
            asrId = "qwen3-asr-0.6b-int8",
            mtId = "hy-mt3-1.8b-q4",
            defaultSource = SourceLanguage.AUTO,
        ),
    )

    fun findAsr(id: String): AsrModelSpec =
        asrModels.firstOrNull { it.id == id } ?: asrModels.first()

    fun findMt(id: String, customPath: String = ""): MtModelSpec {
        if (id == CUSTOM_LOCAL_MT_ID && customPath.isNotBlank()) {
            val fileName = customPath.substringAfterLast('/')
            return MtModelSpec(
                id = CUSTOM_LOCAL_MT_ID,
                name = "本地导入 · $fileName",
                subtitle = customPath,
                family = inferPromptFamily(fileName),
                downloadUrl = "",
                fileName = fileName,
                sizeBytes = 0L,
                estimatedRamMb = 3500,
                languagesBadge = "本地 GGUF",
                isCustomLocal = true,
                customAbsolutePath = customPath,
            )
        }
        return mtModels.firstOrNull { it.id == id } ?: mtModels.first()
    }

    fun inferPromptFamily(fileName: String): MtPromptFamily {
        val lower = fileName.lowercase()
        return when {
            "hy-mt" in lower || "hunyuan" in lower -> MtPromptFamily.HY_MT3
            "galtransl" in lower || "sakura" in lower -> MtPromptFamily.GALTRANSL
            "translategemma" in lower -> MtPromptFamily.TRANSLATE_GEMMA
            else -> MtPromptFamily.GENERIC
        }
    }

    const val CUSTOM_LOCAL_MT_ID = "custom-local-gguf"
}

package com.prismsub.app.model

enum class SourceLanguage(
    val code: String,
    val shortLabel: String,
    val displayName: String,
    val promptNameZh: String,
    val promptNameEn: String,
) {
    AUTO("auto", "自动", "自动识别", "原文", "source language"),
    JA("ja", "日语", "日语 (JA)", "日语", "Japanese"),
    EN("en", "英语", "英语 (EN)", "英语", "English"),
    KO("ko", "韩语", "韩语 (KO)", "韩语", "Korean"),
    ZH("zh", "中文", "中文 (ZH)", "中文", "Chinese");

    fun next(): SourceLanguage {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromCode(code: String?): SourceLanguage =
            entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class TargetLanguage(
    val code: String,
    val shortLabel: String,
    val displayName: String,
    val promptNameZh: String,
    val promptNameEn: String,
) {
    ZH_CN("zh-Hans", "简体中文", "简体中文", "简体中文", "Simplified Chinese"),
    EN("en", "English", "English", "英文", "English"),
    JA("ja", "日本語", "日本語", "日语", "Japanese");

    companion object {
        fun fromCode(code: String?): TargetLanguage =
            entries.firstOrNull { it.code == code } ?: ZH_CN
    }
}

enum class VadEngineType(val id: String, val label: String, val assetFile: String) {
    SILERO("silero", "Silero VAD v5", "vad/silero_vad.onnx"),
    TEN("ten", "TEN-VAD (轻快抗噪)", "vad/ten-vad.onnx");

    companion object {
        fun fromId(id: String?): VadEngineType =
            entries.firstOrNull { it.id == id } ?: SILERO
    }
}

enum class MirrorMode(val id: String, val label: String) {
    OFFICIAL("official", "官方直连 (HF / GitHub)"),
    CN_MIRROR("cn_mirror", "镜像加速 (HF-Mirror / GH-Proxy)"),
    CUSTOM("custom", "自定义代理前缀");

    companion object {
        fun fromId(id: String?): MirrorMode =
            entries.firstOrNull { it.id == id } ?: OFFICIAL
    }
}

enum class ThemeMode(val id: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "Studio 浅色"),
    DARK("dark", "OLED 观影暗色");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

enum class AsrModelFamily {
    QWEN3_ASR,
    SENSE_VOICE,
    FUNASR_NANO,
    PARAKEET_TDT,
}

enum class MtPromptFamily {
    HY_MT3,
    GALTRANSL,
    TRANSLATE_GEMMA,
    GENERIC,
}

data class AsrModelSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val family: AsrModelFamily,
    val downloadUrl: String,
    val archiveFileName: String,
    val extractedDirName: String,
    val sizeBytes: Long,
    val estimatedRamMb: Int,
    val languagesBadge: String,
    val recommendedTag: String? = null,
)

data class MtModelSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val family: MtPromptFamily,
    val downloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val estimatedRamMb: Int,
    val languagesBadge: String,
    val recommendedTag: String? = null,
    val isCustomLocal: Boolean = false,
    val customAbsolutePath: String? = null,
)

data class ScenePreset(
    val id: String,
    val name: String,
    val tagline: String,
    val asrId: String,
    val mtId: String,
    val defaultSource: SourceLanguage,
)

data class OverlayStyleConfig(
    val fontSizeSp: Float = 20f,
    val showBilingual: Boolean = true,
    val pureBackdropAlpha: Float = 0.14f,
    val activeBackdropAlpha: Float = 0.78f,
    val autoFadeSeconds: Float = 3.5f,
    val widthFraction: Float = 0.72f,
    val showTelemetryChip: Boolean = true,
    val locked: Boolean = false,
    val posXFraction: Float = 0.5f,
    val posYFraction: Float = 0.84f,
)

data class EngineTuningConfig(
    val vadEngine: VadEngineType = VadEngineType.SILERO,
    val vadThreshold: Float = 0.52f,
    val minSilenceSec: Float = 0.32f,
    val maxSpeechSec: Float = 4.0f,
    val llamaThreads: Int = 4,
    val llamaContextSize: Int = 1280,
    val contextHistoryTurns: Int = 2,
    val asrThreads: Int = 4,
)

data class AppSettings(
    val selectedAsrId: String = ModelCatalog.DEFAULT_ASR_ID,
    val selectedMtId: String = ModelCatalog.DEFAULT_MT_ID,
    val customMtPath: String = "",
    val sourceLanguage: SourceLanguage = SourceLanguage.AUTO,
    val targetLanguage: TargetLanguage = TargetLanguage.ZH_CN,
    val mirrorMode: MirrorMode = MirrorMode.OFFICIAL,
    val customHfBase: String = "https://hf-mirror.com",
    val customGhPrefix: String = "https://gh-proxy.com/",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val overlay: OverlayStyleConfig = OverlayStyleConfig(),
    val tuning: EngineTuningConfig = EngineTuningConfig(),
)

enum class ServiceRunState {
    IDLE,
    LOADING_MODELS,
    RUNNING,
    PAUSED,
    ERROR,
}

data class SubtitleCue(
    val id: Long = 0L,
    val sourceText: String = "",
    val translatedText: String = "",
    val isTranslating: Boolean = false,
    val timestampMs: Long = 0L,
)

data class PipelineTelemetry(
    val runState: ServiceRunState = ServiceRunState.IDLE,
    val statusDetail: String = "待机中",
    val audioLevel: Float = 0f,
    val speechActive: Boolean = false,
    val silentWarning: Boolean = false,
    val asrMs: Long = 0L,
    val mtMs: Long = 0L,
    val tokensPerSec: Float = 0f,
    val appPssMb: Int = 0,
    val deviceAvailRamMb: Int = 0,
    val deviceTotalRamMb: Int = 0,
    val activeAsrName: String = "",
    val activeMtName: String = "",
    val droppedQueueCount: Int = 0,
    val lastError: String? = null,
)

sealed class DownloadStatus {
    data object NotInstalled : DownloadStatus()
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long, val speedBytesPerSec: Long) : DownloadStatus()
    data class Extracting(val message: String) : DownloadStatus()
    data class Ready(val sizeBytes: Long) : DownloadStatus()
    data class Failed(val reason: String) : DownloadStatus()
}

package com.prismsub.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.prismsub.app.model.AppSettings
import com.prismsub.app.model.EngineTuningConfig
import com.prismsub.app.model.MirrorMode
import com.prismsub.app.model.ModelCatalog
import com.prismsub.app.model.OverlayStyleConfig
import com.prismsub.app.model.SourceLanguage
import com.prismsub.app.model.TargetLanguage
import com.prismsub.app.model.ThemeMode
import com.prismsub.app.model.VadEngineType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.prismDataStore: DataStore<Preferences> by preferencesDataStore(name = "prismsub_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ASR_ID = stringPreferencesKey("selected_asr_id")
        val MT_ID = stringPreferencesKey("selected_mt_id")
        val CUSTOM_MT_PATH = stringPreferencesKey("custom_mt_path")
        val SOURCE_LANG = stringPreferencesKey("source_lang")
        val TARGET_LANG = stringPreferencesKey("target_lang")
        val MIRROR_MODE = stringPreferencesKey("mirror_mode")
        val CUSTOM_HF_BASE = stringPreferencesKey("custom_hf_base")
        val CUSTOM_GH_PREFIX = stringPreferencesKey("custom_gh_prefix")
        val THEME_MODE = stringPreferencesKey("theme_mode")

        val FONT_SIZE = floatPreferencesKey("overlay_font_size")
        val SHOW_BILINGUAL = booleanPreferencesKey("overlay_bilingual")
        val PURE_ALPHA = floatPreferencesKey("overlay_pure_alpha")
        val ACTIVE_ALPHA = floatPreferencesKey("overlay_active_alpha")
        val AUTO_FADE_SEC = floatPreferencesKey("overlay_auto_fade_sec")
        val WIDTH_FRAC = floatPreferencesKey("overlay_width_frac")
        val SHOW_TELEMETRY = booleanPreferencesKey("overlay_show_telemetry")
        val LOCKED = booleanPreferencesKey("overlay_locked")
        val POS_X = floatPreferencesKey("overlay_pos_x")
        val POS_Y = floatPreferencesKey("overlay_pos_y")

        val VAD_ENGINE = stringPreferencesKey("tuning_vad_engine")
        val VAD_THRESHOLD = floatPreferencesKey("tuning_vad_threshold")
        val MIN_SILENCE = floatPreferencesKey("tuning_min_silence")
        val MAX_SPEECH = floatPreferencesKey("tuning_max_speech")
        val LLAMA_THREADS = intPreferencesKey("tuning_llama_threads")
        val LLAMA_CTX = intPreferencesKey("tuning_llama_ctx")
        val CONTEXT_TURNS = intPreferencesKey("tuning_context_turns")
        val ASR_THREADS = intPreferencesKey("tuning_asr_threads")
    }

    val settingsFlow: Flow<AppSettings> = context.prismDataStore.data.map { p ->
        AppSettings(
            selectedAsrId = p[Keys.ASR_ID] ?: ModelCatalog.DEFAULT_ASR_ID,
            selectedMtId = p[Keys.MT_ID] ?: ModelCatalog.DEFAULT_MT_ID,
            customMtPath = p[Keys.CUSTOM_MT_PATH] ?: "",
            sourceLanguage = SourceLanguage.fromCode(p[Keys.SOURCE_LANG]),
            targetLanguage = TargetLanguage.fromCode(p[Keys.TARGET_LANG]),
            mirrorMode = MirrorMode.fromId(p[Keys.MIRROR_MODE]),
            customHfBase = p[Keys.CUSTOM_HF_BASE] ?: "https://hf-mirror.com",
            customGhPrefix = p[Keys.CUSTOM_GH_PREFIX] ?: "https://gh-proxy.com/",
            themeMode = ThemeMode.fromId(p[Keys.THEME_MODE]),
            overlay = OverlayStyleConfig(
                fontSizeSp = p[Keys.FONT_SIZE] ?: 20f,
                showBilingual = p[Keys.SHOW_BILINGUAL] ?: true,
                pureBackdropAlpha = p[Keys.PURE_ALPHA] ?: 0.14f,
                activeBackdropAlpha = p[Keys.ACTIVE_ALPHA] ?: 0.78f,
                autoFadeSeconds = p[Keys.AUTO_FADE_SEC] ?: 3.5f,
                widthFraction = p[Keys.WIDTH_FRAC] ?: 0.72f,
                showTelemetryChip = p[Keys.SHOW_TELEMETRY] ?: true,
                locked = p[Keys.LOCKED] ?: false,
                posXFraction = p[Keys.POS_X] ?: 0.5f,
                posYFraction = p[Keys.POS_Y] ?: 0.84f,
            ),
            tuning = EngineTuningConfig(
                vadEngine = VadEngineType.fromId(p[Keys.VAD_ENGINE]),
                vadThreshold = p[Keys.VAD_THRESHOLD] ?: 0.52f,
                minSilenceSec = p[Keys.MIN_SILENCE] ?: 0.30f,
                maxSpeechSec = p[Keys.MAX_SPEECH] ?: 3.2f,
                llamaThreads = p[Keys.LLAMA_THREADS] ?: 4,
                llamaContextSize = p[Keys.LLAMA_CTX] ?: 1024,
                contextHistoryTurns = p[Keys.CONTEXT_TURNS] ?: 1,
                asrThreads = p[Keys.ASR_THREADS] ?: 4,
            ),
        )
    }

    suspend fun setSelectedAsr(id: String) = edit { it[Keys.ASR_ID] = id }
    suspend fun setSelectedMt(id: String) = edit { it[Keys.MT_ID] = id }
    suspend fun setCustomMtPath(path: String) = edit {
        it[Keys.CUSTOM_MT_PATH] = path
        it[Keys.MT_ID] = ModelCatalog.CUSTOM_LOCAL_MT_ID
    }
    suspend fun setSourceLanguage(lang: SourceLanguage) = edit { it[Keys.SOURCE_LANG] = lang.code }
    suspend fun setTargetLanguage(lang: TargetLanguage) = edit { it[Keys.TARGET_LANG] = lang.code }
    suspend fun setMirrorMode(mode: MirrorMode) = edit { it[Keys.MIRROR_MODE] = mode.id }
    suspend fun setCustomMirrors(hfBase: String, ghPrefix: String) = edit {
        it[Keys.CUSTOM_HF_BASE] = hfBase.trim().trimEnd('/')
        it[Keys.CUSTOM_GH_PREFIX] = ghPrefix.trim()
    }
    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.THEME_MODE] = mode.id }

    suspend fun updateOverlay(transform: (OverlayStyleConfig) -> OverlayStyleConfig) {
        context.prismDataStore.edit { p ->
            val current = OverlayStyleConfig(
                fontSizeSp = p[Keys.FONT_SIZE] ?: 20f,
                showBilingual = p[Keys.SHOW_BILINGUAL] ?: true,
                pureBackdropAlpha = p[Keys.PURE_ALPHA] ?: 0.14f,
                activeBackdropAlpha = p[Keys.ACTIVE_ALPHA] ?: 0.78f,
                autoFadeSeconds = p[Keys.AUTO_FADE_SEC] ?: 3.5f,
                widthFraction = p[Keys.WIDTH_FRAC] ?: 0.72f,
                showTelemetryChip = p[Keys.SHOW_TELEMETRY] ?: true,
                locked = p[Keys.LOCKED] ?: false,
                posXFraction = p[Keys.POS_X] ?: 0.5f,
                posYFraction = p[Keys.POS_Y] ?: 0.84f,
            )
            val next = transform(current)
            p[Keys.FONT_SIZE] = next.fontSizeSp.coerceIn(13f, 34f)
            p[Keys.SHOW_BILINGUAL] = next.showBilingual
            p[Keys.PURE_ALPHA] = next.pureBackdropAlpha.coerceIn(0f, 0.55f)
            p[Keys.ACTIVE_ALPHA] = next.activeBackdropAlpha.coerceIn(0.50f, 0.94f)
            p[Keys.AUTO_FADE_SEC] = next.autoFadeSeconds.coerceIn(1.5f, 10f)
            p[Keys.WIDTH_FRAC] = next.widthFraction.coerceIn(0.45f, 0.95f)
            p[Keys.SHOW_TELEMETRY] = next.showTelemetryChip
            p[Keys.LOCKED] = next.locked
            p[Keys.POS_X] = next.posXFraction.coerceIn(0.05f, 0.95f)
            p[Keys.POS_Y] = next.posYFraction.coerceIn(0.05f, 0.95f)
        }
    }

    suspend fun updateTuning(transform: (EngineTuningConfig) -> EngineTuningConfig) {
        context.prismDataStore.edit { p ->
            val current = EngineTuningConfig(
                vadEngine = VadEngineType.fromId(p[Keys.VAD_ENGINE]),
                vadThreshold = p[Keys.VAD_THRESHOLD] ?: 0.52f,
                minSilenceSec = p[Keys.MIN_SILENCE] ?: 0.30f,
                maxSpeechSec = p[Keys.MAX_SPEECH] ?: 3.2f,
                llamaThreads = p[Keys.LLAMA_THREADS] ?: 4,
                llamaContextSize = p[Keys.LLAMA_CTX] ?: 1024,
                contextHistoryTurns = p[Keys.CONTEXT_TURNS] ?: 1,
                asrThreads = p[Keys.ASR_THREADS] ?: 4,
            )
            val next = transform(current)
            p[Keys.VAD_ENGINE] = next.vadEngine.id
            p[Keys.VAD_THRESHOLD] = next.vadThreshold.coerceIn(0.25f, 0.85f)
            p[Keys.MIN_SILENCE] = next.minSilenceSec.coerceIn(0.18f, 1.00f)
            p[Keys.MAX_SPEECH] = next.maxSpeechSec.coerceIn(2.0f, 10.0f)
            p[Keys.LLAMA_THREADS] = next.llamaThreads.coerceIn(2, 8)
            p[Keys.LLAMA_CTX] = next.llamaContextSize.coerceIn(768, 4096)
            p[Keys.CONTEXT_TURNS] = next.contextHistoryTurns.coerceIn(0, 5)
            p[Keys.ASR_THREADS] = next.asrThreads.coerceIn(2, 6)
        }
    }

    suspend fun resetOverlayStyle() {
        updateOverlay { OverlayStyleConfig() }
    }

    suspend fun resetVadTuning() {
        val def = EngineTuningConfig()
        updateTuning {
            it.copy(
                vadEngine = def.vadEngine,
                vadThreshold = def.vadThreshold,
                minSilenceSec = def.minSilenceSec,
                maxSpeechSec = def.maxSpeechSec,
            )
        }
    }

    suspend fun resetInferenceTuning() {
        val def = EngineTuningConfig()
        updateTuning {
            it.copy(
                llamaThreads = def.llamaThreads,
                llamaContextSize = def.llamaContextSize,
                contextHistoryTurns = def.contextHistoryTurns,
                asrThreads = def.asrThreads,
            )
        }
    }

    suspend fun resetAllPreferences() {
        resetOverlayStyle()
        updateTuning { EngineTuningConfig() }
        setSourceLanguage(SourceLanguage.AUTO)
        setTargetLanguage(TargetLanguage.ZH_CN)
        setThemeMode(ThemeMode.SYSTEM)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.prismDataStore.edit(block)
    }
}

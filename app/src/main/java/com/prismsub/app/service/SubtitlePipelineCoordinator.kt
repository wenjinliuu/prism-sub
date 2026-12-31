package com.prismsub.app.service

import com.prismsub.app.model.PipelineTelemetry
import com.prismsub.app.model.ServiceRunState
import com.prismsub.app.model.SubtitleCue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SubtitlePipelineCoordinator {

    private val _currentCue = MutableStateFlow(SubtitleCue())
    val currentCue: StateFlow<SubtitleCue> = _currentCue.asStateFlow()

    private val _history = MutableStateFlow<List<SubtitleCue>>(emptyList())
    val history: StateFlow<List<SubtitleCue>> = _history.asStateFlow()

    private val _telemetry = MutableStateFlow(PipelineTelemetry())
    val telemetry: StateFlow<PipelineTelemetry> = _telemetry.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun publishCue(cue: SubtitleCue, commitToHistory: Boolean = false) {
        _currentCue.value = cue
        if (commitToHistory && (cue.sourceText.isNotBlank() || cue.translatedText.isNotBlank())) {
            _history.update { prev ->
                (listOf(cue) + prev.filterNot { it.id == cue.id }).take(40)
            }
        }
    }

    fun updateTelemetry(transform: (PipelineTelemetry) -> PipelineTelemetry) {
        _telemetry.update(transform)
    }

    fun log(msg: String) {
        val line = "[${timeFmt.format(Date())}] $msg"
        _logs.update { prev -> (listOf(line) + prev).take(400) }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    fun buildDiagnosticReport(
        deviceInfo: String,
        settingsSummary: String,
    ): String {
        val t = _telemetry.value
        val orderedLogs = _logs.value.asReversed()
        return buildString {
            appendLine("=== PrismSub Diagnostic Report ===")
            appendLine("Generated: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            appendLine("Device: $deviceInfo")
            appendLine("Settings: $settingsSummary")
            appendLine(
                "Telemetry: state=${t.runState} asr=${t.activeAsrName} mt=${t.activeMtName} " +
                    "appPss=${t.appPssMb}MB availRam=${t.deviceAvailRamMb}/${t.deviceTotalRamMb}MB " +
                    "lastAsr=${t.asrMs}ms lastMt=${t.mtMs}ms tps=${String.format(Locale.US, "%.1f", t.tokensPerSec)} " +
                    "dropped=${t.droppedQueueCount}"
            )
            appendLine()
            appendLine("--- Recent Logs (${orderedLogs.size} lines, oldest -> newest) ---")
            orderedLogs.forEach { appendLine(it) }
            if (_history.value.isNotEmpty()) {
                appendLine()
                appendLine("--- Recent Subtitles ---")
                _history.value.take(15).asReversed().forEach { cue ->
                    appendLine("SRC: ${cue.sourceText}")
                    appendLine("DST: ${cue.translatedText}")
                }
            }
        }
    }

    fun resetToIdle(message: String = "待机中") {
        _currentCue.value = SubtitleCue()
        _telemetry.update {
            it.copy(
                runState = ServiceRunState.IDLE,
                statusDetail = message,
                audioLevel = 0f,
                speechActive = false,
                silentWarning = false,
            )
        }
    }
}

package com.prismsub.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismsub.app.model.AppSettings
import com.prismsub.app.model.EngineTuningConfig
import com.prismsub.app.model.OverlayStyleConfig
import com.prismsub.app.model.TargetLanguage
import com.prismsub.app.model.ThemeMode
import com.prismsub.app.model.VadEngineType
import com.prismsub.app.ui.components.StudioSectionHeader
import com.prismsub.app.ui.components.StudioSurface
import com.prismsub.app.ui.theme.LocalPrismColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    logs: List<String>,
    exportFeedback: String?,
    onSetTheme: (ThemeMode) -> Unit,
    onSetTargetLang: (TargetLanguage) -> Unit,
    onUpdateOverlay: ((OverlayStyleConfig) -> OverlayStyleConfig) -> Unit,
    onUpdateTuning: ((EngineTuningConfig) -> EngineTuningConfig) -> Unit,
    onResetOverlay: () -> Unit,
    onResetVad: () -> Unit,
    onResetInference: () -> Unit,
    onResetAll: () -> Unit,
    onCopyLogs: () -> Unit,
    onShareLogs: () -> Unit,
    onExportLogsFile: () -> Unit,
    onClearLogs: () -> Unit,
) {
    val colors = LocalPrismColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Appearance & Target Language
        StudioSurface {
            StudioSectionHeader(
                title = "外观与目标语言",
                trailing = {
                    FilledTonalButton(
                        onClick = onResetAll,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("全部恢复默认", fontSize = 12.sp)
                    }
                },
            )
            Spacer(Modifier.height(12.dp))
            Text("界面主题", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    ChoicePill(
                        label = mode.label,
                        selected = settings.themeMode == mode,
                        onClick = { onSetTheme(mode) },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("默认译文目标语言", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TargetLanguage.entries.forEach { lang ->
                    ChoicePill(
                        label = lang.displayName,
                        selected = settings.targetLanguage == lang,
                        onClick = { onSetTargetLang(lang) },
                    )
                }
            }
        }

        // Overlay Details
        StudioSurface {
            StudioSectionHeader(
                title = "悬浮窗细节",
                trailing = {
                    FilledTonalButton(
                        onClick = onResetOverlay,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("恢复默认", fontSize = 12.sp)
                    }
                },
            )
            Spacer(Modifier.height(12.dp))

            CompactSliderRow(
                label = "轻触唤醒后的玻璃加深浓度",
                valueText = "${(settings.overlay.activeBackdropAlpha * 100).toInt()}%",
                value = settings.overlay.activeBackdropAlpha,
                range = 0.55f..0.92f,
                onChange = { v -> onUpdateOverlay { it.copy(activeBackdropAlpha = v) } },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("在唤醒控制条内显示性能微标", style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
                    Text("实时查看内存、tok/s 吞吐和延迟", style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
                }
                Switch(
                    checked = settings.overlay.showTelemetryChip,
                    onCheckedChange = { c -> onUpdateOverlay { it.copy(showTelemetryChip = c) } },
                )
            }
        }

        // VAD & Anti-Hallucination
        StudioSurface {
            StudioSectionHeader(
                title = "人声检测与断句（防背景音幻觉）",
                trailing = {
                    FilledTonalButton(
                        onClick = onResetVad,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("恢复默认", fontSize = 12.sp)
                    }
                },
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VadEngineType.entries.forEach { engine ->
                    ChoicePill(
                        label = engine.label,
                        selected = settings.tuning.vadEngine == engine,
                        onClick = { onUpdateTuning { it.copy(vadEngine = engine) } },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            CompactSliderRow(
                label = "人声严格门限（越高越过滤背景杂音/气声）",
                valueText = String.format("%.2f", settings.tuning.vadThreshold),
                value = settings.tuning.vadThreshold,
                range = 0.30f..0.80f,
                onChange = { v -> onUpdateTuning { it.copy(vadThreshold = v) } },
            )

            CompactSliderRow(
                label = "停顿断句时长（越短出字幕越快，推荐 0.32s）",
                valueText = String.format("%.2f 秒", settings.tuning.minSilenceSec),
                value = settings.tuning.minSilenceSec,
                range = 0.18f..1.00f,
                onChange = { v -> onUpdateTuning { it.copy(minSilenceSec = v) } },
            )

            CompactSliderRow(
                label = "单句最长强制切分（越短越跟手，推荐 4.0s）",
                valueText = String.format("%.1f 秒", settings.tuning.maxSpeechSec),
                value = settings.tuning.maxSpeechSec,
                range = 2.0f..10.0f,
                onChange = { v -> onUpdateTuning { it.copy(maxSpeechSec = v) } },
            )
        }

        // Inference Engine Tuning
        StudioSurface {
            StudioSectionHeader(
                title = "端侧推理与 12GB 内存调优（下次启动生效）",
                trailing = {
                    FilledTonalButton(
                        onClick = onResetInference,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("恢复默认", fontSize = 12.sp)
                    }
                },
            )
            Spacer(Modifier.height(12.dp))

            CompactSliderRow(
                label = "翻译 CPU 线程数（大核推荐 4，避免抢小核降速）",
                valueText = "${settings.tuning.llamaThreads} 线程",
                value = settings.tuning.llamaThreads.toFloat(),
                range = 2f..8f,
                onChange = { v -> onUpdateTuning { it.copy(llamaThreads = v.roundToInt()) } },
            )

            CompactSliderRow(
                label = "翻译上下文缓存（1280 可为 7B 省约 550MB 内存）",
                valueText = "${settings.tuning.llamaContextSize} tokens",
                value = settings.tuning.llamaContextSize.toFloat(),
                range = 768f..3072f,
                onChange = { v ->
                    val snapped = ((v / 256f).roundToInt() * 256).coerceIn(768, 3072)
                    onUpdateTuning { it.copy(llamaContextSize = snapped) }
                },
            )

            CompactSliderRow(
                label = "上下文连贯参考句数（越小延迟越低，推荐 1–2）",
                valueText = "前 ${settings.tuning.contextHistoryTurns} 句",
                value = settings.tuning.contextHistoryTurns.toFloat(),
                range = 0f..5f,
                onChange = { v -> onUpdateTuning { it.copy(contextHistoryTurns = v.roundToInt()) } },
            )

            CompactSliderRow(
                label = "听写 ASR 线程数",
                valueText = "${settings.tuning.asrThreads} 线程",
                value = settings.tuning.asrThreads.toFloat(),
                range = 2f..6f,
                onChange = { v -> onUpdateTuning { it.copy(asrThreads = v.roundToInt()) } },
            )
        }

        // Runtime Diagnostic Log with Copy / Share / Export
        StudioSurface {
            StudioSectionHeader(title = "运行诊断日志（共 ${logs.size} 条）")
            Spacer(Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = onCopyLogs, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("复制完整报告", fontSize = 12.sp)
                }
                FilledTonalButton(onClick = onShareLogs, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("分享日志", fontSize = 12.sp)
                }
                FilledTonalButton(onClick = onExportLogsFile, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Rounded.SaveAlt, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("保存为 TXT", fontSize = 12.sp)
                }
                FilledTonalButton(onClick = onClearLogs, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("清空", fontSize = 12.sp)
                }
            }

            if (!exportFeedback.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(exportFeedback, style = MaterialTheme.typography.bodySmall, color = colors.teal)
            }

            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceSubtle)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (logs.isEmpty()) {
                    Text(
                        text = "暂无运行日志，启动捕获后会实时记录模型加载、后端核、每句 ASR/翻译耗时与内存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkTertiary,
                    )
                } else {
                    logs.take(40).forEach { line ->
                        Text(
                            text = line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPrismColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) colors.accent else colors.surfaceSubtle)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else colors.inkPrimary,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

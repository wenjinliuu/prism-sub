package com.prismsub.app.ui.screens

import android.app.ActivityManager
import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismsub.app.model.AppSettings
import com.prismsub.app.model.DownloadStatus
import com.prismsub.app.model.ModelCatalog
import com.prismsub.app.model.PipelineTelemetry
import com.prismsub.app.model.ScenePreset
import com.prismsub.app.model.ServiceRunState
import com.prismsub.app.model.SourceLanguage
import com.prismsub.app.model.SubtitleCue
import com.prismsub.app.overlay.SubtitleHudView
import com.prismsub.app.ui.components.AudioMeterBars
import com.prismsub.app.ui.components.RamBudgetBar
import com.prismsub.app.ui.components.StatusBadge
import com.prismsub.app.ui.components.StudioSectionHeader
import com.prismsub.app.ui.components.StudioSurface
import com.prismsub.app.ui.theme.LocalPrismColors

@Composable
fun ConsoleScreen(
    settings: AppSettings,
    telemetry: PipelineTelemetry,
    history: List<SubtitleCue>,
    downloadStatuses: Map<String, DownloadStatus>,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onTogglePause: () -> Unit,
    onApplyPreset: (ScenePreset) -> Unit,
    onSelectSourceLang: (SourceLanguage) -> Unit,
    onUpdateOverlay: ((com.prismsub.app.model.OverlayStyleConfig) -> com.prismsub.app.model.OverlayStyleConfig) -> Unit,
    onResetOverlay: () -> Unit,
    onOpenModelsTab: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestBatteryIgnore: () -> Unit,
) {
    val context = LocalContext.current
    val deviceTotalMb = remember { queryTotalRamMb(context) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 840.dp
        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1.08f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SessionControlCard(
                        settings = settings,
                        telemetry = telemetry,
                        downloadStatuses = downloadStatuses,
                        onStartCapture = onStartCapture,
                        onStopCapture = onStopCapture,
                        onTogglePause = onTogglePause,
                        onOpenModelsTab = onOpenModelsTab,
                    )
                    RamAndPresetCard(
                        settings = settings,
                        telemetry = telemetry,
                        deviceTotalMb = deviceTotalMb,
                        onApplyPreset = onApplyPreset,
                        onSelectSourceLang = onSelectSourceLang,
                    )
                    ChecklistAndHistoryCard(
                        history = history,
                        onRequestOverlayPermission = onRequestOverlayPermission,
                        onRequestBatteryIgnore = onRequestBatteryIgnore,
                    )
                    Spacer(Modifier.height(12.dp))
                }

                Column(
                    modifier = Modifier
                        .weight(0.92f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    OverlaySandboxCard(
                        settings = settings,
                        telemetry = telemetry,
                        onSelectSourceLang = onSelectSourceLang,
                        onUpdateOverlay = onUpdateOverlay,
                        onResetOverlay = onResetOverlay,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SessionControlCard(
                    settings = settings,
                    telemetry = telemetry,
                    downloadStatuses = downloadStatuses,
                    onStartCapture = onStartCapture,
                    onStopCapture = onStopCapture,
                    onTogglePause = onTogglePause,
                    onOpenModelsTab = onOpenModelsTab,
                )
                OverlaySandboxCard(
                    settings = settings,
                    telemetry = telemetry,
                    onSelectSourceLang = onSelectSourceLang,
                    onUpdateOverlay = onUpdateOverlay,
                    onResetOverlay = onResetOverlay,
                )
                RamAndPresetCard(
                    settings = settings,
                    telemetry = telemetry,
                    deviceTotalMb = deviceTotalMb,
                    onApplyPreset = onApplyPreset,
                    onSelectSourceLang = onSelectSourceLang,
                )
                ChecklistAndHistoryCard(
                    history = history,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onRequestBatteryIgnore = onRequestBatteryIgnore,
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SessionControlCard(
    settings: AppSettings,
    telemetry: PipelineTelemetry,
    downloadStatuses: Map<String, DownloadStatus>,
    onStartCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onTogglePause: () -> Unit,
    onOpenModelsTab: () -> Unit,
) {
    val colors = LocalPrismColors.current
    val asrSpec = ModelCatalog.findAsr(settings.selectedAsrId)
    val mtSpec = ModelCatalog.findMt(settings.selectedMtId, settings.customMtPath)

    val asrReady = downloadStatuses[asrSpec.id] is DownloadStatus.Ready
    val mtReady = if (mtSpec.isCustomLocal) true else downloadStatuses[mtSpec.id] is DownloadStatus.Ready
    val modelsReady = asrReady && mtReady

    val isActive = telemetry.runState == ServiceRunState.RUNNING ||
        telemetry.runState == ServiceRunState.PAUSED ||
        telemetry.runState == ServiceRunState.LOADING_MODELS

    StudioSurface {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "实时系统字幕引擎",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.inkPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${asrSpec.name}  +  ${mtSpec.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            val (statusText, statusBg, statusFg) = when (telemetry.runState) {
                ServiceRunState.RUNNING -> Triple("监听中", colors.tealSoft, colors.teal)
                ServiceRunState.PAUSED -> Triple("已暂停", colors.amberSoft, colors.amber)
                ServiceRunState.LOADING_MODELS -> Triple("加载模型中", colors.accentSoft, colors.accent)
                ServiceRunState.ERROR -> Triple("异常", colors.crimsonSoft, colors.crimson)
                ServiceRunState.IDLE -> Triple("待机", colors.surfaceSubtle, colors.inkSecondary)
            }
            StatusBadge(text = statusText, containerColor = statusBg, contentColor = statusFg)
        }

        Spacer(Modifier.height(14.dp))

        // Live Audio Level Meter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceSubtle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "系统音轨",
                style = MaterialTheme.typography.labelMedium,
                color = colors.inkSecondary,
            )
            AudioMeterBars(
                level = telemetry.audioLevel,
                speechActive = telemetry.speechActive,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when {
                    !isActive -> "未捕获"
                    telemetry.speechActive -> "人声输入"
                    telemetry.audioLevel > 0.04f -> "环境音"
                    else -> "静默"
                },
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (telemetry.speechActive) colors.teal else colors.inkSecondary,
            )
        }

        if (telemetry.silentWarning && isActive) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.amberSoft)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.WarningAmber, null, tint = colors.amber, modifier = Modifier.size(18.dp))
                Text(
                    text = "连续数秒未抓到音频，请确认视频未静音，或排查该应用是否禁止内录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.amber,
                )
            }
        }

        if (!telemetry.lastError.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = telemetry.lastError,
                style = MaterialTheme.typography.bodySmall,
                color = colors.crimson,
            )
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!isActive) {
                Button(
                    onClick = if (modelsReady) onStartCapture else onOpenModelsTab,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (modelsReady) "启动实时悬浮字幕" else "先前往模型库下载所选模型",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                FilledTonalButton(
                    onClick = onTogglePause,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(13.dp),
                ) {
                    Icon(
                        imageVector = if (telemetry.runState == ServiceRunState.PAUSED) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (telemetry.runState == ServiceRunState.PAUSED) "继续监听" else "暂停")
                }
                Button(
                    onClick = onStopCapture,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.crimson,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("停止字幕", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RamAndPresetCard(
    settings: AppSettings,
    telemetry: PipelineTelemetry,
    deviceTotalMb: Int,
    onApplyPreset: (ScenePreset) -> Unit,
    onSelectSourceLang: (SourceLanguage) -> Unit,
) {
    val colors = LocalPrismColors.current
    val asrSpec = ModelCatalog.findAsr(settings.selectedAsrId)
    val mtSpec = ModelCatalog.findMt(settings.selectedMtId, settings.customMtPath)

    StudioSurface {
        RamBudgetBar(
            deviceTotalMb = deviceTotalMb,
            asrEstMb = asrSpec.estimatedRamMb,
            mtEstMb = mtSpec.estimatedRamMb,
            liveAppPssMb = telemetry.appPssMb,
        )

        Spacer(Modifier.height(18.dp))

        StudioSectionHeader(title = "识别语种（悬浮窗内也可随时切）")
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SourceLanguage.entries.forEach { lang ->
                val selected = lang == settings.sourceLanguage
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) colors.accent else colors.surfaceSubtle)
                        .clickable { onSelectSourceLang(lang) }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = lang.displayName,
                        color = if (selected) Color.White else colors.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        StudioSectionHeader(title = "一键场景组合")
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ModelCatalog.presets.forEach { preset ->
                val active = settings.selectedAsrId == preset.asrId && settings.selectedMtId == preset.mtId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) colors.accentSoft else colors.surfaceSubtle)
                        .border(
                            width = 1.dp,
                            color = if (active) colors.accent.copy(alpha = 0.45f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable { onApplyPreset(preset) }
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (active) colors.accent else colors.inkPrimary,
                        )
                        Text(
                            text = preset.tagline,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkSecondary,
                        )
                    }
                    if (active) {
                        StatusBadge(text = "当前", containerColor = colors.accent, contentColor = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlaySandboxCard(
    settings: AppSettings,
    telemetry: PipelineTelemetry,
    onSelectSourceLang: (SourceLanguage) -> Unit,
    onUpdateOverlay: ((com.prismsub.app.model.OverlayStyleConfig) -> com.prismsub.app.model.OverlayStyleConfig) -> Unit,
    onResetOverlay: () -> Unit,
) {
    val colors = LocalPrismColors.current
    val sampleCue = remember(settings.sourceLanguage) {
        when (settings.sourceLanguage) {
            SourceLanguage.EN -> SubtitleCue(
                id = 1,
                sourceText = "When you push local models to the limit, latency and context matter just as much as parameter count.",
                translatedText = "当你把端侧模型压榨到极限时，延迟和上下文连贯性和参数量本身一样重要。",
            )
            else -> SubtitleCue(
                id = 2,
                sourceText = "そんなに焦らなくても大丈夫だよ、ちゃんと最後まで聞いてるから。",
                translatedText = "不用那么着急也没关系，我一直都在认真听你说完呢。",
            )
        }
    }

    StudioSurface {
        StudioSectionHeader(
            title = "悬浮窗交互预览",
            trailing = {
                FilledTonalButton(
                    onClick = onResetOverlay,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("恢复默认", fontSize = 12.sp)
                }
            },
        )

        Spacer(Modifier.height(12.dp))

        // Cinema-like preview canvas hosting the EXACT real SubtitleHudView
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF141B29),
                            Color(0xFF233247),
                            Color(0xFF10151F),
                        ),
                    )
                )
                .padding(14.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // Subtle simulated video horizon light
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(90.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF38BDF8).copy(alpha = 0.14f)),
            )

            SubtitleHudView(
                cue = sampleCue,
                telemetry = telemetry.copy(
                    appPssMb = if (telemetry.appPssMb > 0) telemetry.appPssMb else 5320,
                    tokensPerSec = if (telemetry.tokensPerSec > 0) telemetry.tokensPerSec else 16.4f,
                    asrMs = if (telemetry.asrMs > 0) telemetry.asrMs else 320L,
                    mtMs = if (telemetry.mtMs > 0) telemetry.mtMs else 1180L,
                    speechActive = true,
                ),
                sourceLanguage = settings.sourceLanguage,
                style = settings.overlay,
                isPreviewMode = true,
                modifier = Modifier.fillMaxWidth(settings.overlay.widthFraction.coerceIn(0.62f, 1f)),
                onSelectLanguage = onSelectSourceLang,
                onToggleBilingual = { onUpdateOverlay { it.copy(showBilingual = !it.showBilingual) } },
                onAdjustFontSize = { delta -> onUpdateOverlay { it.copy(fontSizeSp = it.fontSizeSp + delta) } },
                onToggleTelemetry = { onUpdateOverlay { it.copy(showTelemetryChip = !it.showTelemetryChip) } },
                onTogglePause = {},
                onLockOverlay = {},
                onCloseOverlay = {},
            )
        }

        Spacer(Modifier.height(16.dp))

        // Direct live sliders for the subtitle experience
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("显示双语（上行原文 + 下行中文）", style = MaterialTheme.typography.bodyMedium, color = colors.inkPrimary)
            Switch(
                checked = settings.overlay.showBilingual,
                onCheckedChange = { checked -> onUpdateOverlay { it.copy(showBilingual = checked) } },
            )
        }

        Spacer(Modifier.height(6.dp))

        CompactSliderRow(
            label = "字幕字号",
            valueText = "${settings.overlay.fontSizeSp.toInt()} sp",
            value = settings.overlay.fontSizeSp,
            range = 14f..30f,
            onChange = { v -> onUpdateOverlay { it.copy(fontSizeSp = v) } },
        )

        CompactSliderRow(
            label = "纯字幕底衬浓度",
            valueText = "${(settings.overlay.pureBackdropAlpha * 100).toInt()}%",
            value = settings.overlay.pureBackdropAlpha,
            range = 0f..0.45f,
            onChange = { v -> onUpdateOverlay { it.copy(pureBackdropAlpha = v) } },
        )

        CompactSliderRow(
            label = "无操作自动变回纯字幕",
            valueText = String.format("%.1f 秒", settings.overlay.autoFadeSeconds),
            value = settings.overlay.autoFadeSeconds,
            range = 2f..8f,
            onChange = { v -> onUpdateOverlay { it.copy(autoFadeSeconds = v) } },
        )

        CompactSliderRow(
            label = "悬浮字幕宽度",
            valueText = "${(settings.overlay.widthFraction * 100).toInt()}%",
            value = settings.overlay.widthFraction,
            range = 0.48f..0.92f,
            onChange = { v -> onUpdateOverlay { it.copy(widthFraction = v) } },
        )
    }
}

@Composable
private fun ChecklistAndHistoryCard(
    history: List<SubtitleCue>,
    onRequestOverlayPermission: () -> Unit,
    onRequestBatteryIgnore: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalPrismColors.current
    val hasOverlay = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(PowerManager::class.java)
    val ignoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)

    StudioSurface {
        StudioSectionHeader(title = "权限与 HyperOS 保活检查")
        Spacer(Modifier.height(10.dp))

        CheckActionRow(
            title = "悬浮窗权限",
            subtitle = if (hasOverlay) "已授权，字幕可覆盖在视频上方" else "必须开启，点击前往系统设置",
            ok = hasOverlay,
            onClick = onRequestOverlayPermission,
        )
        Spacer(Modifier.height(8.dp))
        CheckActionRow(
            title = "省电策略无限制（防澎湃杀后台）",
            subtitle = if (ignoringBattery) "已加入白名单，建议同时在多任务下拉锁定" else "推荐开启，避免全屏看片时被系统回收",
            ok = ignoringBattery,
            onClick = onRequestBatteryIgnore,
        )

        if (history.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            StudioSectionHeader(title = "最近识别记录")
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                history.take(8).forEach { cue ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceSubtle)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        if (cue.sourceText.isNotBlank()) {
                            Text(
                                text = cue.sourceText,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkSecondary,
                            )
                        }
                        if (cue.translatedText.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = cue.translatedText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = colors.inkPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckActionRow(
    title: String,
    subtitle: String,
    ok: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalPrismColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceSubtle)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (ok) colors.teal else colors.amber,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.inkPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
        }
        if (!ok) {
            Text("去开启", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
        }
    }
}

@Composable
fun CompactSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    val colors = LocalPrismColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = colors.inkSecondary)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = colors.inkPrimary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.hairline,
            ),
        )
    }
}

private fun queryTotalRamMb(context: Context): Int {
    val am = context.getSystemService(ActivityManager::class.java)
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    return (info.totalMem / (1024L * 1024L)).toInt()
}

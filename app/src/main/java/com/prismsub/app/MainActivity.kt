package com.prismsub.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.prismsub.app.model.AppSettings
import com.prismsub.app.service.PrismSubtitleService
import com.prismsub.app.ui.screens.ConsoleScreen
import com.prismsub.app.ui.screens.ModelsScreen
import com.prismsub.app.ui.screens.SettingsScreen
import com.prismsub.app.ui.theme.LocalPrismColors
import com.prismsub.app.ui.theme.PrismSubTheme
import kotlinx.coroutines.launch

private enum class StudioTab(val label: String, val icon: ImageVector) {
    CONSOLE("控制台", Icons.Rounded.GraphicEq),
    MODELS("模型库", Icons.Rounded.AutoAwesomeMosaic),
    SETTINGS("设置", Icons.Rounded.Tune),
}

class MainActivity : ComponentActivity() {

    private val app: PrismSubApp by lazy { application as PrismSubApp }
    private var importMessageState = mutableStateOf<String?>(null)
    private var logExportFeedbackState = mutableStateOf<String?>(null)
    private var latestSettingsSnapshot: AppSettings = AppSettings()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val audioGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (audioGranted) {
            launchMediaProjectionConsent()
        } else {
            app.coordinator.log("需要录音权限以启用 AudioPlaybackCapture 系统内录")
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            PrismSubtitleService.startCapture(this, result.resultCode, data)
        } else {
            app.coordinator.log("已取消系统内录授权")
        }
    }

    private val ggufPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            importMessageState.value = "正在导入本地 GGUF 模型…"
            lifecycleScope.launch {
                val res = app.downloadManager.importLocalGguf(uri)
                res.onSuccess { path ->
                    app.settingsRepository.setCustomMtPath(path)
                    importMessageState.value = "已导入并选中：${path.substringAfterLast('/')}"
                    app.coordinator.log("导入本地 GGUF 成功：$path")
                }.onFailure { err ->
                    importMessageState.value = "导入失败：${err.message}"
                }
            }
        }
    }

    private val logSaveLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                runCatching {
                    val report = buildCurrentDiagnosticReport()
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(report.toByteArray(Charsets.UTF_8))
                    } ?: error("无法打开输出文件")
                }.onSuccess {
                    logExportFeedbackState.value = "诊断日志已成功保存为 TXT 文件"
                }.onFailure { err ->
                    logExportFeedbackState.value = "导出失败：${err.message}"
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val settings by app.settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
            latestSettingsSnapshot = settings
            val telemetry by app.coordinator.telemetry.collectAsState()
            val history by app.coordinator.history.collectAsState()
            val logs by app.coordinator.logs.collectAsState()
            val downloadStatuses by app.downloadManager.statuses.collectAsState()
            val scope = rememberCoroutineScope()
            var activeTab by remember { mutableStateOf(StudioTab.CONSOLE) }

            PrismSubTheme(themeMode = settings.themeMode) {
                val colors = LocalPrismColors.current

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.canvas),
                ) {
                    val useRail = maxWidth >= 820.dp

                    val contentBody: @Composable (Modifier) -> Unit = { bodyMod ->
                        Box(modifier = bodyMod) {
                            when (activeTab) {
                                StudioTab.CONSOLE -> ConsoleScreen(
                                    settings = settings,
                                    telemetry = telemetry,
                                    history = history,
                                    downloadStatuses = downloadStatuses,
                                    onStartCapture = { requestStartPipeline() },
                                    onStopCapture = { PrismSubtitleService.stopCapture(this@MainActivity) },
                                    onTogglePause = { PrismSubtitleService.togglePause(this@MainActivity) },
                                    onApplyPreset = { preset ->
                                        scope.launch {
                                            app.settingsRepository.setSelectedAsr(preset.asrId)
                                            app.settingsRepository.setSelectedMt(preset.mtId)
                                            app.settingsRepository.setSourceLanguage(preset.defaultSource)
                                        }
                                    },
                                    onSelectSourceLang = { lang ->
                                        scope.launch { app.settingsRepository.setSourceLanguage(lang) }
                                    },
                                    onUpdateOverlay = { transform ->
                                        scope.launch { app.settingsRepository.updateOverlay(transform) }
                                    },
                                    onResetOverlay = {
                                        scope.launch { app.settingsRepository.resetOverlayStyle() }
                                    },
                                    onOpenModelsTab = { activeTab = StudioTab.MODELS },
                                    onRequestOverlayPermission = { openOverlayPermissionSettings() },
                                    onRequestBatteryIgnore = { openBatteryWhitelistSettings() },
                                )

                                StudioTab.MODELS -> ModelsScreen(
                                    settings = settings,
                                    statuses = downloadStatuses,
                                    importMessage = importMessageState.value,
                                    onSetMirrorMode = { mode ->
                                        scope.launch { app.settingsRepository.setMirrorMode(mode) }
                                    },
                                    onSaveCustomMirrors = { hf, gh ->
                                        scope.launch { app.settingsRepository.setCustomMirrors(hf, gh) }
                                    },
                                    onSelectAsr = { id ->
                                        scope.launch { app.settingsRepository.setSelectedAsr(id) }
                                    },
                                    onSelectMt = { id ->
                                        scope.launch { app.settingsRepository.setSelectedMt(id) }
                                    },
                                    onDownloadAsr = { spec -> app.downloadManager.downloadAsr(spec, settings) },
                                    onDownloadMt = { spec -> app.downloadManager.downloadMt(spec, settings) },
                                    onCancelDownload = { id -> app.downloadManager.cancelDownload(id) },
                                    onDeleteAsr = { spec -> app.downloadManager.deleteAsr(spec) },
                                    onDeleteMt = { spec -> app.downloadManager.deleteMt(spec) },
                                    onImportLocalGguf = { ggufPickerLauncher.launch(arrayOf("*/*")) },
                                )

                                StudioTab.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    logs = logs,
                                    exportFeedback = logExportFeedbackState.value,
                                    onSetTheme = { mode ->
                                        scope.launch { app.settingsRepository.setThemeMode(mode) }
                                    },
                                    onSetTargetLang = { lang ->
                                        scope.launch { app.settingsRepository.setTargetLanguage(lang) }
                                    },
                                    onUpdateOverlay = { transform ->
                                        scope.launch { app.settingsRepository.updateOverlay(transform) }
                                    },
                                    onUpdateTuning = { transform ->
                                        scope.launch { app.settingsRepository.updateTuning(transform) }
                                    },
                                    onResetOverlay = {
                                        scope.launch {
                                            app.settingsRepository.resetOverlayStyle()
                                            logExportFeedbackState.value = "悬浮窗样式与位置已恢复默认"
                                        }
                                    },
                                    onResetVad = {
                                        scope.launch {
                                            app.settingsRepository.resetVadTuning()
                                            logExportFeedbackState.value = "人声检测与断句已恢复默认"
                                        }
                                    },
                                    onResetInference = {
                                        scope.launch {
                                            app.settingsRepository.resetInferenceTuning()
                                            logExportFeedbackState.value = "端侧推理参数已恢复默认"
                                        }
                                    },
                                    onResetAll = {
                                        scope.launch {
                                            app.settingsRepository.resetAllPreferences()
                                            logExportFeedbackState.value = "全部设置已恢复默认（已下载模型不受影响）"
                                        }
                                    },
                                    onCopyLogs = { copyLogsToClipboard() },
                                    onShareLogs = { shareLogsViaSheet() },
                                    onExportLogsFile = {
                                        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                                        logSaveLauncher.launch("prismsub-log-$stamp.txt")
                                    },
                                    onClearLogs = {
                                        app.coordinator.clearLogs()
                                        logExportFeedbackState.value = "已清空日志"
                                    },
                                )
                            }
                        }
                    }

                    if (useRail) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding(),
                        ) {
                            StudioNavigationRail(
                                activeTab = activeTab,
                                onSelectTab = { activeTab = it },
                            )
                            contentBody(Modifier.weight(1f).fillMaxHeight())
                        }
                    } else {
                        Scaffold(
                            containerColor = colors.canvas,
                            bottomBar = {
                                NavigationBar(containerColor = colors.surfaceElevated) {
                                    StudioTab.entries.forEach { tab ->
                                        NavigationBarItem(
                                            selected = tab == activeTab,
                                            onClick = { activeTab = tab },
                                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                                            label = { Text(tab.label) },
                                        )
                                    }
                                }
                            },
                        ) { innerPadding ->
                            contentBody(
                                Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding),
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        app.downloadManager.refreshInstalledStates()
    }

    private fun requestStartPipeline() {
        if (!Settings.canDrawOverlays(this)) {
            openOverlayPermissionSettings()
            return
        }
        val missing = buildList {
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            launchMediaProjectionConsent()
        }
    }

    private fun launchMediaProjectionConsent() {
        val mpManager = getSystemService(MediaProjectionManager::class.java)
        mediaProjectionLauncher.launch(mpManager.createScreenCaptureIntent())
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName"),
        )
        runCatching { startActivity(intent) }
    }

    @SuppressLint("BatteryLife")
    private fun openBatteryWhitelistSettings() {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName"),
        )
        runCatching { startActivity(intent) }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    private fun buildCurrentDiagnosticReport(): String {
        val am = getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt()
        val availMb = (memInfo.availMem / (1024L * 1024L)).toInt()
        val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}, RAM ${availMb}/${totalMb}MB, app v${BuildConfig.VERSION_NAME})"
        val s = latestSettingsSnapshot
        val summary = "asr=${s.selectedAsrId} mt=${s.selectedMtId} src=${s.sourceLanguage.code}->${s.targetLanguage.code} " +
            "vad=${s.tuning.vadEngine.id}(thr=${s.tuning.vadThreshold},sil=${s.tuning.minSilenceSec},max=${s.tuning.maxSpeechSec}) " +
            "llama(t=${s.tuning.llamaThreads},ctx=${s.tuning.llamaContextSize},hist=${s.tuning.contextHistoryTurns}) asrT=${s.tuning.asrThreads}"
        return app.coordinator.buildDiagnosticReport(deviceInfo, summary)
    }

    private fun copyLogsToClipboard() {
        val report = buildCurrentDiagnosticReport()
        val cb = getSystemService(ClipboardManager::class.java)
        cb.setPrimaryClip(ClipData.newPlainText("PrismSub Diagnostics", report))
        logExportFeedbackState.value = "已复制完整诊断报告到剪贴板（${report.length} 字符）"
    }

    private fun shareLogsViaSheet() {
        val report = buildCurrentDiagnosticReport()
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "PrismSub 诊断日志")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        runCatching {
            startActivity(Intent.createChooser(share, "分享 PrismSub 诊断日志"))
        }.onFailure { err ->
            logExportFeedbackState.value = "打开分享失败：${err.message}"
        }
    }
}

@Composable
private fun StudioNavigationRail(
    activeTab: StudioTab,
    onSelectTab: (StudioTab) -> Unit,
) {
    val colors = LocalPrismColors.current
    Column(
        modifier = Modifier
            .width(184.dp)
            .fillMaxHeight()
            .background(colors.surfaceElevated)
            .padding(horizontal = 14.dp, vertical = 22.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF0E1726)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFF38BDF8)),
                )
            }
            Column {
                Text(
                    text = "PrismSub",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary,
                )
                Text(
                    text = "棱镜字幕",
                    fontSize = 11.5.sp,
                    color = colors.inkTertiary,
                )
            }
        }

        Spacer(Modifier.height(26.dp))

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) colors.accentSoft else Color.Transparent)
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) colors.accent else colors.inkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = tab.label,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) colors.accent else colors.inkSecondary,
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))

        Text(
            text = "v${BuildConfig.VERSION_NAME} · ARM64",
            fontSize = 11.sp,
            color = colors.inkTertiary,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}

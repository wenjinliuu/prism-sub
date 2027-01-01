package com.prismsub.app.service

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Debug
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.prismsub.app.MainActivity
import com.prismsub.app.PrismSubApp
import com.prismsub.app.R
import com.prismsub.app.engine.AsrEngine
import com.prismsub.app.engine.AudioCaptureEngine
import com.prismsub.app.engine.LlamaBridge
import com.prismsub.app.engine.TranslationEngine
import com.prismsub.app.engine.VadSegmenter
import com.prismsub.app.model.AppSettings
import com.prismsub.app.model.ModelCatalog
import com.prismsub.app.model.ServiceRunState
import com.prismsub.app.model.SubtitleCue
import com.prismsub.app.overlay.SubtitleOverlayController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class PrismSubtitleService : LifecycleService() {

    private class CapturedSpeech(val capturedAtMs: Long, val samples: FloatArray)

    companion object {
        const val ACTION_START = "com.prismsub.app.action.START"
        const val ACTION_STOP = "com.prismsub.app.action.STOP"
        const val ACTION_TOGGLE_PAUSE = "com.prismsub.app.action.TOGGLE_PAUSE"
        const val ACTION_UNLOCK_OVERLAY = "com.prismsub.app.action.UNLOCK_OVERLAY"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"

        private const val CHANNEL_ID = "prismsub_live_channel"
        private const val NOTIF_ID = 7001

        fun startCapture(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, PrismSubtitleService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
            context.startForegroundService(intent)
        }

        fun stopCapture(context: Context) {
            val intent = Intent(context, PrismSubtitleService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun togglePause(context: Context) {
            val intent = Intent(context, PrismSubtitleService::class.java).apply {
                action = ACTION_TOGGLE_PAUSE
            }
            context.startService(intent)
        }
    }

    private val app: PrismSubApp by lazy { application as PrismSubApp }
    private val isPaused = AtomicBoolean(false)
    private val cueIdGen = AtomicLong(1L)

    private var mediaProjection: MediaProjection? = null
    private var audioCapture: AudioCaptureEngine? = null
    private var vadSegmenter: VadSegmenter? = null
    private var asrEngine: AsrEngine? = null
    private var translationEngine: TranslationEngine? = null
    private var overlayController: SubtitleOverlayController? = null

    private var pipelineJob: Job? = null
    private var memoryMonitorJob: Job? = null
    private var settingsWatchJob: Job? = null
    private var activeSettings: AppSettings = AppSettings()

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            app.coordinator.log("系统投屏/内录会话已停止")
            stopPipelineAndSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        overlayController = SubtitleOverlayController(
            context = this,
            settingsRepository = app.settingsRepository,
            coordinator = app.coordinator,
            onTogglePause = { togglePauseInternal() },
            onStopService = { stopPipelineAndSelf() },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (data == null) {
                    app.coordinator.log("缺少内录授权数据，无法启动")
                    stopSelf()
                    return START_NOT_STICKY
                }
                promoteToForeground("正在初始化双引擎…")
                startPipeline(resultCode, data)
            }

            ACTION_TOGGLE_PAUSE -> togglePauseInternal()

            ACTION_UNLOCK_OVERLAY -> {
                lifecycleScope.launch {
                    app.settingsRepository.updateOverlay { it.copy(locked = false) }
                }
            }

            ACTION_STOP -> stopPipelineAndSelf()
        }
        return START_NOT_STICKY
    }

    private fun startPipeline(resultCode: Int, data: Intent) {
        pipelineJob?.cancel()
        memoryMonitorJob?.cancel()
        settingsWatchJob?.cancel()
        isPaused.set(false)

        val mpManager = getSystemService(MediaProjectionManager::class.java)
        val projection = mpManager.getMediaProjection(resultCode, data)
        if (projection == null) {
            app.coordinator.updateTelemetry {
                it.copy(runState = ServiceRunState.ERROR, lastError = "系统未授予内录权限")
            }
            stopPipelineAndSelf()
            return
        }
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = projection
        projection.registerCallback(projectionCallback, null)

        startMemoryMonitor()

        pipelineJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                val settings = app.settingsRepository.settingsFlow.first()
                activeSettings = settings
                val asrSpec = ModelCatalog.findAsr(settings.selectedAsrId)
                val mtSpec = ModelCatalog.findMt(settings.selectedMtId, settings.customMtPath)

                val asrDir = app.downloadManager.asrModelDir(asrSpec)
                val mtFile = app.downloadManager.mtModelFile(mtSpec)

                if (!app.downloadManager.isAsrInstalled(asrSpec)) {
                    throw IllegalStateException("听写模型「${asrSpec.name}」尚未下载，请先在模型库下载")
                }
                if (!app.downloadManager.isMtInstalled(mtSpec)) {
                    throw IllegalStateException("翻译模型「${mtSpec.name}」尚未下载或文件不完整")
                }

                app.coordinator.updateTelemetry {
                    it.copy(
                        runState = ServiceRunState.LOADING_MODELS,
                        statusDetail = "正在加载听写引擎 ${asrSpec.name}…",
                        activeAsrName = asrSpec.name,
                        activeMtName = mtSpec.name,
                        lastError = null,
                    )
                }
                app.coordinator.log("加载 VAD (${settings.tuning.vadEngine.label}, thr=${settings.tuning.vadThreshold}, sil=${settings.tuning.minSilenceSec}s, max=${settings.tuning.maxSpeechSec}s) 与 ASR (${asrSpec.name}, t=${settings.tuning.asrThreads})…")

                val tLoadAsr0 = System.currentTimeMillis()
                val vad = VadSegmenter(assets, settings.tuning).also { vadSegmenter = it }
                val asr = AsrEngine().apply {
                    load(asrSpec, asrDir, settings.sourceLanguage, settings.tuning.asrThreads)
                }.also { asrEngine = it }
                val asrLoadMs = System.currentTimeMillis() - tLoadAsr0
                val pssAfterAsr = (Debug.getPss() / 1024L).toInt()
                app.coordinator.log("ASR 就绪 (${asrLoadMs}ms, PSS=${pssAfterAsr}MB)")

                app.coordinator.updateTelemetry {
                    it.copy(statusDetail = "正在加载翻译引擎 ${mtSpec.name}…")
                }
                app.coordinator.log("加载 GGUF：${mtSpec.name} (ctx=${settings.tuning.llamaContextSize}, threads=${settings.tuning.llamaThreads})")

                val tLoadMt0 = System.currentTimeMillis()
                val mt = TranslationEngine(applicationInfo.nativeLibraryDir).apply {
                    load(mtSpec, mtFile, settings.tuning.llamaContextSize, settings.tuning.llamaThreads)
                }.also { translationEngine = it }
                val mtLoadMs = System.currentTimeMillis() - tLoadMt0
                val pssAfterMt = (Debug.getPss() / 1024L).toInt()
                app.coordinator.log("MT 就绪 (${mtLoadMs}ms, PSS=${pssAfterMt}MB) | ${LlamaBridge.systemInfo()}")

                // Show floating subtitle HUD on main thread with persisted initial style
                launch(Dispatchers.Main) {
                    overlayController?.show(settings.overlay)
                }

                // Watch live settings changes (language switch, overlay tweaks)
                settingsWatchJob = lifecycleScope.launch {
                    app.settingsRepository.settingsFlow.collect { updated ->
                        val langChanged = updated.sourceLanguage != activeSettings.sourceLanguage ||
                            updated.targetLanguage != activeSettings.targetLanguage
                        activeSettings = updated
                        if (langChanged) {
                            mt.clearHistory()
                            app.coordinator.log("已切换语种：${updated.sourceLanguage.shortLabel} → ${updated.targetLanguage.shortLabel}")
                        }
                    }
                }

                app.coordinator.updateTelemetry {
                    it.copy(
                        runState = ServiceRunState.RUNNING,
                        statusDetail = "正在监听系统声音",
                        droppedQueueCount = 0,
                        lastError = null,
                    )
                }
                updateNotification("实时字幕运行中 · ${asrSpec.name} + ${mtSpec.name}")
                app.coordinator.log("实时字幕流水线已就绪（单队列防积压 + 串行免抢核）")

                // Latest-only channel: never pile up >1 speech segment so latency stays anchored to live audio.
                val speechChannel = Channel<CapturedSpeech>(
                    capacity = 1,
                    onBufferOverflow = BufferOverflow.DROP_OLDEST,
                )

                // Dedicated sequential inference worker: avoids ONNX Runtime vs OpenMP llama.cpp core thrashing!
                val inferJob = launch(Dispatchers.Default) {
                    for (item in speechChannel) {
                        val queueWaitMs = System.currentTimeMillis() - item.capturedAtMs
                        if (queueWaitMs > 6500L) {
                            app.coordinator.updateTelemetry { it.copy(droppedQueueCount = it.droppedQueueCount + 1) }
                            app.coordinator.log("跳过过期语音段 (等待=${queueWaitMs}ms)")
                            continue
                        }

                        val segSec = item.samples.size / 16000f
                        val (text, asrMs) = asr.transcribe(item.samples, sourceLangHint = activeSettings.sourceLanguage)
                        if (text.isBlank()) {
                            app.coordinator.log(String.format("VAD=%.1fs ASR=%dms -> (静音/过滤)", segSec, asrMs))
                            continue
                        }

                        val cueId = cueIdGen.getAndIncrement()
                        app.coordinator.publishCue(
                            SubtitleCue(
                                id = cueId,
                                sourceText = text,
                                translatedText = app.coordinator.currentCue.value.translatedText,
                                isTranslating = true,
                                timestampMs = System.currentTimeMillis(),
                            ),
                            commitToHistory = false,
                        )
                        app.coordinator.updateTelemetry { it.copy(asrMs = asrMs) }

                        val s = activeSettings
                        val res = mt.translateUtterance(
                            sourceText = text,
                            sourceLang = s.sourceLanguage,
                            targetLang = s.targetLanguage,
                            historyTurns = s.tuning.contextHistoryTurns,
                            onPartial = { partial ->
                                app.coordinator.publishCue(
                                    SubtitleCue(
                                        id = cueId,
                                        sourceText = text,
                                        translatedText = partial,
                                        isTranslating = true,
                                        timestampMs = System.currentTimeMillis(),
                                    ),
                                    commitToHistory = false,
                                )
                            },
                        )

                        if (!res.cancelled) {
                            val finalText = res.text.ifBlank { text }
                            val mtTotalMs = res.promptMs + res.genMs
                            val e2eMs = System.currentTimeMillis() - item.capturedAtMs
                            app.coordinator.publishCue(
                                SubtitleCue(
                                    id = cueId,
                                    sourceText = text,
                                    translatedText = finalText,
                                    isTranslating = false,
                                    timestampMs = System.currentTimeMillis(),
                                ),
                                commitToHistory = true,
                            )
                            app.coordinator.updateTelemetry {
                                it.copy(
                                    mtMs = mtTotalMs,
                                    tokensPerSec = res.tokensPerSec,
                                )
                            }
                            val t = app.coordinator.telemetry.value
                            app.coordinator.log(
                                String.format(
                                    "句#%d | 音频=%.1fs 排队=%dms ASR=%dms MT=%dms(pp=%d+tg=%d, %dtok, %.1ft/s) 总延迟=%dms PSS=%dMB 余=%dMB",
                                    cueId,
                                    segSec,
                                    queueWaitMs,
                                    asrMs,
                                    mtTotalMs,
                                    res.promptMs,
                                    res.genMs,
                                    res.genTokens,
                                    res.tokensPerSec,
                                    e2eMs,
                                    t.appPssMb,
                                    t.deviceAvailRamMb,
                                )
                            )
                        }
                    }
                }

                // Stage 1: System audio capture + VAD loop
                val capture = AudioCaptureEngine(projection).also { audioCapture = it }
                var lastLevelPush = 0L
                capture.start(isPaused = { isPaused.get() }) { samples, count, level, silentWarn ->
                    var speaking = false
                    if (count > 0) {
                        speaking = vad.acceptAudio(samples, count) { speechSegment ->
                            val sent = speechChannel.trySend(CapturedSpeech(System.currentTimeMillis(), speechSegment))
                            if (sent.isFailure) {
                                app.coordinator.updateTelemetry { it.copy(droppedQueueCount = it.droppedQueueCount + 1) }
                            }
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastLevelPush >= 75L) {
                        lastLevelPush = now
                        app.coordinator.updateTelemetry {
                            it.copy(
                                audioLevel = level,
                                speechActive = speaking,
                                silentWarning = silentWarn,
                            )
                        }
                    }
                }

                speechChannel.close()
                inferJob.cancel()
            } catch (_: CancellationException) {
                // Normal shutdown
            } catch (e: Exception) {
                val msg = e.message ?: "启动失败"
                app.coordinator.log("错误：$msg")
                app.coordinator.updateTelemetry {
                    it.copy(
                        runState = ServiceRunState.ERROR,
                        statusDetail = msg,
                        lastError = msg,
                    )
                }
                launch(Dispatchers.Main) {
                    overlayController?.hide()
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } finally {
                cleanupEngines()
            }
        }
    }

    private fun togglePauseInternal() {
        val next = !isPaused.get()
        isPaused.set(next)
        if (next) {
            translationEngine?.cancelActive()
            vadSegmenter?.reset()
            app.coordinator.updateTelemetry {
                it.copy(runState = ServiceRunState.PAUSED, statusDetail = "已暂停监听", audioLevel = 0f, speechActive = false)
            }
            updateNotification("实时字幕已暂停")
        } else {
            app.coordinator.updateTelemetry {
                it.copy(runState = ServiceRunState.RUNNING, statusDetail = "正在监听系统声音")
            }
            updateNotification("实时字幕运行中")
        }
    }

    private fun startMemoryMonitor() {
        memoryMonitorJob?.cancel()
        memoryMonitorJob = lifecycleScope.launch(Dispatchers.IO) {
            val am = getSystemService(ActivityManager::class.java)
            val memInfo = ActivityManager.MemoryInfo()
            while (isActive) {
                am.getMemoryInfo(memInfo)
                val pssMb = (Debug.getPss() / 1024L).toInt()
                val availMb = (memInfo.availMem / (1024L * 1024L)).toInt()
                val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt()
                app.coordinator.updateTelemetry {
                    it.copy(
                        appPssMb = pssMb,
                        deviceAvailRamMb = availMb,
                        deviceTotalRamMb = totalMb,
                    )
                }
                delay(1500L)
            }
        }
    }

    private fun cleanupEngines() {
        runCatching { audioCapture?.stop() }
        audioCapture = null
        runCatching { vadSegmenter?.release() }
        vadSegmenter = null
        runCatching { asrEngine?.release() }
        asrEngine = null
        runCatching { translationEngine?.unload() }
        translationEngine = null
    }

    private fun stopPipelineAndSelf() {
        pipelineJob?.cancel()
        memoryMonitorJob?.cancel()
        settingsWatchJob?.cancel()
        cleanupEngines()
        runCatching {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        }
        mediaProjection = null
        overlayController?.hide()
        app.coordinator.resetToIdle()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopPipelineAndSelf()
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, PrismSubtitleService::class.java).apply { action = ACTION_TOGGLE_PAUSE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val unlockIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, PrismSubtitleService::class.java).apply { action = ACTION_UNLOCK_OVERLAY },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, PrismSubtitleService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("PrismSub 棱镜字幕")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openApp)
            .addAction(0, if (isPaused.get()) "继续" else "暂停", pauseIntent)
            .addAction(0, "解锁悬浮窗", unlockIntent)
            .addAction(0, "停止", stopIntent)
            .build()
    }

    private fun promoteToForeground(text: String) {
        val notif = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun updateNotification(text: String) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(NOTIF_ID, buildNotification(text))
    }
}

package com.prismsub.app.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.prismsub.app.data.SettingsRepository
import com.prismsub.app.model.AppSettings
import com.prismsub.app.model.OverlayStyleConfig
import com.prismsub.app.service.SubtitlePipelineCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun onCreate() {
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
    }
}

class SubtitleOverlayController(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val coordinator: SubtitlePipelineCoordinator,
    private val onTogglePause: () -> Unit,
    private val onStopService: () -> Unit,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var overlayView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var styleWatchJob: Job? = null
    private var latestStyle = OverlayStyleConfig()

    fun show() {
        if (overlayView != null) return
        if (!Settings.canDrawOverlays(context)) {
            coordinator.log("缺少悬浮窗权限，请在主界面开启后重试")
            return
        }

        val (screenW, screenH) = screenDimensions()
        val widthPx = (screenW * latestStyle.widthFraction).roundToInt().coerceAtLeast(320)
        val startX = ((screenW - widthPx) * latestStyle.posXFraction).roundToInt()
        val startY = (screenH * latestStyle.posYFraction).roundToInt().coerceIn(48, screenH - 120)

        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            computeWindowFlags(latestStyle.locked),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }
        layoutParams = params

        val owner = OverlayLifecycleOwner().also {
            it.onCreate()
            lifecycleOwner = it
        }

        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val settings by settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
                val cue by coordinator.currentCue.collectAsState()
                val telemetry by coordinator.telemetry.collectAsState()

                SubtitleHudView(
                    cue = cue,
                    telemetry = telemetry,
                    sourceLanguage = settings.sourceLanguage,
                    style = settings.overlay,
                    onSelectLanguage = { lang ->
                        scope.launch { settingsRepository.setSourceLanguage(lang) }
                    },
                    onToggleBilingual = {
                        scope.launch {
                            settingsRepository.updateOverlay { it.copy(showBilingual = !it.showBilingual) }
                        }
                    },
                    onAdjustFontSize = { delta ->
                        scope.launch {
                            settingsRepository.updateOverlay { it.copy(fontSizeSp = it.fontSizeSp + delta) }
                        }
                    },
                    onToggleTelemetry = {
                        scope.launch {
                            settingsRepository.updateOverlay { it.copy(showTelemetryChip = !it.showTelemetryChip) }
                        }
                    },
                    onTogglePause = onTogglePause,
                    onLockOverlay = {
                        scope.launch {
                            settingsRepository.updateOverlay { it.copy(locked = true) }
                        }
                    },
                    onCloseOverlay = onStopService,
                    onDragDelta = { dx, dy ->
                        moveBy(dx, dy)
                    },
                    onDragEnd = {
                        persistCurrentPosition()
                    },
                )
            }
        }

        runCatching {
            windowManager.addView(view, params)
            overlayView = view
        }.onFailure { err ->
            coordinator.log("挂载悬浮窗失败：${err.message}")
            owner.onDestroy()
            lifecycleOwner = null
            return
        }

        styleWatchJob?.cancel()
        styleWatchJob = scope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                val style = settings.overlay
                val prev = latestStyle
                latestStyle = style
                applyWindowStyleUpdates(prev, style)
            }
        }
    }

    fun hide() {
        styleWatchJob?.cancel()
        styleWatchJob = null
        overlayView?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        overlayView = null
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        layoutParams = null
    }

    private fun applyWindowStyleUpdates(prev: OverlayStyleConfig, next: OverlayStyleConfig) {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        var dirty = false

        if (prev.locked != next.locked) {
            params.flags = computeWindowFlags(next.locked)
            dirty = true
        }
        if (prev.widthFraction != next.widthFraction) {
            val (screenW, _) = screenDimensions()
            val newW = (screenW * next.widthFraction).roundToInt().coerceAtLeast(320)
            params.width = newW
            params.x = ((screenW - newW) * next.posXFraction).roundToInt().coerceAtLeast(0)
            dirty = true
        }
        if (dirty) {
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val (screenW, screenH) = screenDimensions()
        val maxX = (screenW - params.width).coerceAtLeast(0)
        val maxY = (screenH - view.height.coerceAtLeast(80)).coerceAtLeast(0)
        params.x = (params.x + dx.roundToInt()).coerceIn(0, maxX)
        params.y = (params.y + dy.roundToInt()).coerceIn(0, maxY)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun persistCurrentPosition() {
        val params = layoutParams ?: return
        val (screenW, screenH) = screenDimensions()
        val usableW = (screenW - params.width).coerceAtLeast(1)
        val fracX = (params.x.toFloat() / usableW).coerceIn(0f, 1f)
        val fracY = (params.y.toFloat() / screenH.coerceAtLeast(1)).coerceIn(0.05f, 0.94f)
        scope.launch {
            settingsRepository.updateOverlay {
                it.copy(posXFraction = fracX, posYFraction = fracY)
            }
        }
    }

    private fun computeWindowFlags(locked: Boolean): Int {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (locked) {
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        return flags
    }

    private fun screenDimensions(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = context.resources.displayMetrics
            metrics.widthPixels to metrics.heightPixels
        }
    }
}

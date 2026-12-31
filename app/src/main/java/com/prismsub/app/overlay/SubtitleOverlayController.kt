package com.prismsub.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.hypot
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

/**
 * Native FrameLayout wrapper that intercepts drag gestures using screen-absolute
 * [MotionEvent.getRawX] / [MotionEvent.getRawY] anchored to the initial window origin.
 *
 * This completely eliminates the WindowManager/SurfaceFlinger async frame-lag oscillation
 * and avoids triggering Compose recompositions on every 120Hz touch move frame.
 */
@SuppressLint("ViewConstructor")
private class OverlayDragContainer(
    context: Context,
    private val isLocked: () -> Boolean,
    private val getWindowOrigin: () -> Pair<Int, Int>,
    private val onDragStart: () -> Unit,
    private val onDragTo: (targetX: Int, targetY: Int) -> Unit,
    private val onDragEnd: () -> Unit,
) : FrameLayout(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat().coerceAtLeast(14f)
    private var downRawX = 0f
    private var downRawY = 0f
    private var startWinX = 0
    private var startWinY = 0
    private var dragging = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isLocked()) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                val (wx, wy) = getWindowOrigin()
                startWinX = wx
                startWinY = wy
                dragging = false
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downRawX
                val dy = ev.rawY - downRawY
                if (!dragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                    dragging = true
                    onDragStart()
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    onDragEnd()
                }
            }
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (isLocked()) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (dragging) {
                    val targetX = startWinX + (ev.rawX - downRawX).roundToInt()
                    val targetY = startWinY + (ev.rawY - downRawY).roundToInt()
                    onDragTo(targetX, targetY)
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    onDragEnd()
                    return true
                }
            }
        }
        return super.onTouchEvent(ev)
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

    private var rootContainer: OverlayDragContainer? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var styleWatchJob: Job? = null
    private var latestStyle = OverlayStyleConfig()
    private val isDraggingFlow = MutableStateFlow(false)

    fun show(initialStyle: OverlayStyleConfig = latestStyle) {
        if (rootContainer != null) return
        if (!Settings.canDrawOverlays(context)) {
            coordinator.log("缺少悬浮窗权限，请在主界面开启后重试")
            return
        }

        latestStyle = initialStyle
        val (screenW, screenH) = screenDimensions()
        val widthPx = (screenW * latestStyle.widthFraction).roundToInt().coerceAtLeast(320)
        val startX = ((screenW - widthPx) * latestStyle.posXFraction).roundToInt().coerceIn(0, (screenW - widthPx).coerceAtLeast(0))
        val startY = (screenH * latestStyle.posYFraction).roundToInt().coerceIn(48, (screenH - 120).coerceAtLeast(48))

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

        val composeView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val settings by settingsRepository.settingsFlow.collectAsState(initial = AppSettings(overlay = initialStyle))
                val cue by coordinator.currentCue.collectAsState()
                val telemetry by coordinator.telemetry.collectAsState()
                val isDragging by isDraggingFlow.collectAsState()

                SubtitleHudView(
                    cue = cue,
                    telemetry = telemetry,
                    sourceLanguage = settings.sourceLanguage,
                    style = settings.overlay,
                    isDraggingExternal = isDragging,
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
                )
            }
        }

        val container = OverlayDragContainer(
            context = context,
            isLocked = { latestStyle.locked },
            getWindowOrigin = {
                val p = layoutParams
                (p?.x ?: 0) to (p?.y ?: 0)
            },
            onDragStart = {
                isDraggingFlow.value = true
            },
            onDragTo = { targetX, targetY ->
                moveTo(targetX, targetY)
            },
            onDragEnd = {
                isDraggingFlow.value = false
                persistCurrentPosition()
            },
        ).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            addView(
                composeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        runCatching {
            windowManager.addView(container, params)
            rootContainer = container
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
        isDraggingFlow.value = false
        rootContainer?.let { v ->
            runCatching { windowManager.removeView(v) }
        }
        rootContainer = null
        lifecycleOwner?.onDestroy()
        lifecycleOwner = null
        layoutParams = null
    }

    private fun applyWindowStyleUpdates(prev: OverlayStyleConfig, next: OverlayStyleConfig) {
        val view = rootContainer ?: return
        val params = layoutParams ?: return
        if (isDraggingFlow.value) return
        var dirty = false

        if (prev.locked != next.locked) {
            params.flags = computeWindowFlags(next.locked)
            dirty = true
        }
        if (prev.widthFraction != next.widthFraction) {
            val (screenW, _) = screenDimensions()
            val newW = (screenW * next.widthFraction).roundToInt().coerceAtLeast(320)
            params.width = newW
            params.x = ((screenW - newW) * next.posXFraction).roundToInt().coerceIn(0, (screenW - newW).coerceAtLeast(0))
            dirty = true
        }
        if (dirty) {
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun moveTo(targetX: Int, targetY: Int) {
        val view = rootContainer ?: return
        val params = layoutParams ?: return
        val (screenW, screenH) = screenDimensions()
        val maxX = (screenW - params.width).coerceAtLeast(0)
        val maxY = (screenH - view.height.coerceAtLeast(80)).coerceAtLeast(0)
        val clampedX = targetX.coerceIn(0, maxX)
        val clampedY = targetY.coerceIn(0, maxY)
        if (clampedX == params.x && clampedY == params.y) return
        params.x = clampedX
        params.y = clampedY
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

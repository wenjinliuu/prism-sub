package com.prismsub.app.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismsub.app.model.OverlayStyleConfig
import com.prismsub.app.model.PipelineTelemetry
import com.prismsub.app.model.ServiceRunState
import com.prismsub.app.model.SourceLanguage
import com.prismsub.app.model.SubtitleCue
import kotlinx.coroutines.delay

/**
 * Adaptive Glass Subtitle HUD.
 *
 * - Idle state (Pure Subtitle): borderless, chrome-free subtitles floating over the video with
 *   cinema shadow and optional whisper-light backdrop.
 * - Active state (Tapped): deepens smoothly into a translucent dark glass capsule, reveals inline
 *   language switcher, bilingual toggle, font sizing, pause, telemetry, lock, and drag repositioning.
 * - Automatically fades back to Pure Subtitle after [style.autoFadeSeconds] of inactivity.
 */
@Composable
fun SubtitleHudView(
    cue: SubtitleCue,
    telemetry: PipelineTelemetry,
    sourceLanguage: SourceLanguage,
    style: OverlayStyleConfig,
    modifier: Modifier = Modifier,
    isPreviewMode: Boolean = false,
    onSelectLanguage: (SourceLanguage) -> Unit,
    onToggleBilingual: () -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onToggleTelemetry: () -> Unit,
    onTogglePause: () -> Unit,
    onLockOverlay: () -> Unit,
    onCloseOverlay: () -> Unit,
    onDragDelta: (Float, Float) -> Unit = { _, _ -> },
    onDragEnd: () -> Unit = {},
) {
    var hudActive by remember { mutableStateOf(false) }
    var langExpanded by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    val hostView = LocalView.current

    fun touchHud() {
        hudActive = true
        interactionNonce++
    }

    // Auto-fade back to pure subtitle mode after idle timeout
    LaunchedEffect(hudActive, interactionNonce, style.autoFadeSeconds) {
        if (hudActive) {
            delay((style.autoFadeSeconds * 1000f).toLong().coerceAtLeast(1500L))
            langExpanded = false
            hudActive = false
        }
    }

    val backdropAlpha by animateFloatAsState(
        targetValue = if (hudActive) style.activeBackdropAlpha else style.pureBackdropAlpha,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "hudBackdropAlpha",
    )
    val borderAlpha by animateFloatAsState(
        targetValue = if (hudActive) 0.18f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "hudBorderAlpha",
    )

    val containerShape = RoundedCornerShape(18.dp)
    val glassBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0E131D).copy(alpha = backdropAlpha),
            Color(0xFF080B12).copy(alpha = (backdropAlpha * 1.06f).coerceAtMost(0.95f)),
        ),
    )

    val cinemaShadow = Shadow(
        color = Color.Black.copy(alpha = 0.92f),
        offset = Offset(0f, 2f),
        blurRadius = 9f,
    )

    Box(
        modifier = modifier
            .clip(containerShape)
            .background(glassBrush)
            .then(
                if (borderAlpha > 0.01f) {
                    Modifier.border(
                        width = 0.75.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = borderAlpha * 1.3f),
                                Color.White.copy(alpha = borderAlpha * 0.4f),
                            ),
                        ),
                        shape = containerShape,
                    )
                } else {
                    Modifier
                }
            )
            .pointerInput(style.locked) {
                if (!style.locked) {
                    detectTapGestures(
                        onTap = {
                            if (hudActive) {
                                langExpanded = false
                                hudActive = false
                            } else {
                                touchHud()
                            }
                        },
                    )
                }
            }
            .pointerInput(style.locked, isPreviewMode) {
                if (!style.locked && !isPreviewMode) {
                    val screenLoc = IntArray(2)
                    var lastRawX = 0f
                    var lastRawY = 0f
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            hostView.getLocationOnScreen(screenLoc)
                            lastRawX = screenLoc[0] + startOffset.x
                            lastRawY = screenLoc[1] + startOffset.y
                            touchHud()
                        },
                        onDragEnd = {
                            interactionNonce++
                            onDragEnd()
                        },
                        onDragCancel = { onDragEnd() },
                        onDrag = { change, _ ->
                            change.consume()
                            hostView.getLocationOnScreen(screenLoc)
                            val curRawX = screenLoc[0] + change.position.x
                            val curRawY = screenLoc[1] + change.position.y
                            val dx = curRawX - lastRawX
                            val dy = curRawY - lastRawY
                            lastRawX = curRawX
                            lastRawY = curRawY
                            interactionNonce++
                            if (dx != 0f || dy != 0f) {
                                onDragDelta(dx, dy)
                            }
                        },
                    )
                }
            }
            .padding(
                horizontal = if (hudActive) 16.dp else 14.dp,
                vertical = if (hudActive) 12.dp else 8.dp,
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Interactive control bar (only visible when user taps the subtitle)
            AnimatedVisibility(
                visible = hudActive,
                enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(160)) + shrinkVertically(tween(200, easing = FastOutSlowInEasing)),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        // Left: drag cue + quick language switcher pill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragIndicator,
                                contentDescription = "拖动位置",
                                tint = Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(16.dp),
                            )
                            HudTextPill(
                                icon = Icons.Rounded.Translate,
                                label = sourceLanguage.shortLabel,
                                highlighted = langExpanded,
                                trailingChevron = true,
                                onClick = {
                                    langExpanded = !langExpanded
                                    touchHud()
                                },
                            )
                            HudTextPill(
                                icon = Icons.Rounded.Subtitles,
                                label = if (style.showBilingual) "双语" else "仅译",
                                highlighted = style.showBilingual,
                                onClick = {
                                    onToggleBilingual()
                                    touchHud()
                                },
                            )
                        }

                        // Right: font, telemetry, pause, lock, close
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            HudIconButton(
                                icon = Icons.Rounded.TextDecrease,
                                description = "减小字号",
                                onClick = {
                                    onAdjustFontSize(-1.5f)
                                    touchHud()
                                },
                            )
                            HudIconButton(
                                icon = Icons.Rounded.TextIncrease,
                                description = "增大字号",
                                onClick = {
                                    onAdjustFontSize(1.5f)
                                    touchHud()
                                },
                            )
                            HudIconButton(
                                icon = Icons.Rounded.Speed,
                                description = "性能指示",
                                active = style.showTelemetryChip,
                                onClick = {
                                    onToggleTelemetry()
                                    touchHud()
                                },
                            )
                            HudIconButton(
                                icon = if (telemetry.runState == ServiceRunState.PAUSED) {
                                    Icons.Rounded.PlayArrow
                                } else {
                                    Icons.Rounded.Pause
                                },
                                description = "暂停或继续",
                                onClick = {
                                    onTogglePause()
                                    touchHud()
                                },
                            )
                            if (!isPreviewMode) {
                                HudIconButton(
                                    icon = Icons.Rounded.Lock,
                                    description = "锁定防误触",
                                    onClick = {
                                        hudActive = false
                                        langExpanded = false
                                        onLockOverlay()
                                    },
                                )
                                HudIconButton(
                                    icon = Icons.Rounded.Close,
                                    description = "停止悬浮字幕",
                                    tint = Color(0xFFFCA5A5),
                                    onClick = onCloseOverlay,
                                )
                            }
                        }
                    }

                    // Inline Language Quick-Picker Strip
                    AnimatedVisibility(
                        visible = langExpanded,
                        enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            SourceLanguage.entries.forEach { lang ->
                                val selected = lang == sourceLanguage
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(
                                            if (selected) Color(0xFF3898FF)
                                            else Color.White.copy(alpha = 0.10f)
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            onSelectLanguage(lang)
                                            langExpanded = false
                                            touchHud()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = lang.shortLabel,
                                        color = if (selected) Color(0xFF061529) else Color.White.copy(alpha = 0.88f),
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }

                    // Subtle telemetry bar inside HUD when active (or optionally pinned)
                    if (style.showTelemetryChip) {
                        Spacer(Modifier.height(7.dp))
                        TelemetryStrip(telemetry = telemetry)
                    }

                    Spacer(Modifier.height(8.dp))
                }
            }

            // Subtitle Text Body (Always visible — Pure Subtitle Mode shows ONLY this!)
            val hasText = cue.translatedText.isNotBlank() || cue.sourceText.isNotBlank()
            if (!hasText) {
                val hint = when {
                    telemetry.silentWarning -> "未检测到系统声音 · 请确认视频未静音或未开启 DRM 保护"
                    telemetry.runState == ServiceRunState.PAUSED -> "字幕已暂停 · 轻触恢复"
                    telemetry.runState == ServiceRunState.LOADING_MODELS -> telemetry.statusDetail
                    else -> "棱镜字幕监听中 · 轻触此处可切换语言或调整样式"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    telemetry.silentWarning -> Color(0xFFF59E0B)
                                    telemetry.speechActive -> Color(0xFF2DD4BF)
                                    else -> Color.White.copy(alpha = 0.55f)
                                }
                            ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = hint,
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = (style.fontSizeSp * 0.72f).coerceIn(12f, 16f).sp,
                            fontWeight = FontWeight.Medium,
                            shadow = cinemaShadow,
                        ),
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                // Optional top original line
                if (style.showBilingual && cue.sourceText.isNotBlank() && cue.sourceText != cue.translatedText) {
                    Text(
                        text = cue.sourceText,
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = (style.fontSizeSp * 0.72f).coerceAtLeast(11.5f).sp,
                            lineHeight = (style.fontSizeSp * 0.98f).sp,
                            fontWeight = FontWeight.Normal,
                            shadow = cinemaShadow,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                }

                // Primary translated Chinese subtitle line
                val displayMain = cue.translatedText.ifBlank { cue.sourceText }
                AnimatedContent(
                    targetState = displayMain,
                    transitionSpec = {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(110))
                    },
                    label = "subtitleMainCrossfade",
                ) { mainLine ->
                    Text(
                        text = mainLine,
                        style = TextStyle(
                            color = if (cue.isTranslating && cue.translatedText.isBlank()) {
                                Color.White.copy(alpha = 0.72f)
                            } else {
                                Color.White
                            },
                            fontSize = style.fontSizeSp.sp,
                            lineHeight = (style.fontSizeSp * 1.32f).sp,
                            fontWeight = FontWeight.SemiBold,
                            shadow = cinemaShadow,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryStrip(telemetry: PipelineTelemetry) {
    val totalMs = telemetry.asrMs + telemetry.mtMs
    val ramGb = if (telemetry.appPssMb > 0) String.format("%.1fG", telemetry.appPssMb / 1024f) else "--"
    val tps = if (telemetry.tokensPerSec > 0.1f) String.format("%.1f t/s", telemetry.tokensPerSec) else "--"
    val latency = if (totalMs > 0) String.format("%.1fs", totalMs / 1000f) else "--"

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(
                    when {
                        telemetry.silentWarning -> Color(0xFFF59E0B)
                        telemetry.speechActive -> Color(0xFF2DD4BF)
                        telemetry.audioLevel > 0.05f -> Color(0xFF38BDF8)
                        else -> Color.White.copy(alpha = 0.35f)
                    }
                ),
        )
        Text(
            text = "内存 $ramGb  ·  $tps  ·  延迟 $latency",
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun HudTextPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    trailingChevron: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (highlighted) Color(0xFF3898FF).copy(alpha = 0.28f)
                else Color.White.copy(alpha = 0.11f)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) Color(0xFF7DD3FC) else Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.94f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (trailingChevron) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun HudIconButton(
    icon: ImageVector,
    description: String,
    active: Boolean = false,
    tint: Color = Color.White.copy(alpha = 0.88f),
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(
                if (active) Color(0xFF3898FF).copy(alpha = 0.28f)
                else Color.White.copy(alpha = 0.09f)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (active) Color(0xFF7DD3FC) else tint,
            modifier = Modifier.size(16.dp),
        )
    }
}

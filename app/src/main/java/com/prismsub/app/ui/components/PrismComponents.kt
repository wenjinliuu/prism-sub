package com.prismsub.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismsub.app.ui.theme.LocalPrismColors
import kotlin.math.abs

@Composable
fun StudioSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalPrismColors.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.surfaceElevated)
            .border(1.dp, colors.hairline, shape)
            .padding(18.dp),
        content = content,
    )
}

@Composable
fun StudioSectionHeader(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalPrismColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.inkPrimary,
        )
        trailing?.invoke()
    }
}

@Composable
fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun AudioMeterBars(
    level: Float,
    speechActive: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 20,
) {
    val colors = LocalPrismColors.current
    val smoothLevel by animateFloatAsState(
        targetValue = level.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 80),
        label = "audioLevel",
    )

    Row(
        modifier = modifier.height(22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (i in 0 until barCount) {
            val centerDist = abs(i - (barCount - 1) / 2f) / (barCount / 2f)
            val envelope = (1f - centerDist * 0.55f).coerceIn(0.25f, 1f)
            val activeFrac = (smoothLevel * envelope * 1.35f).coerceIn(0.14f, 1f)
            val threshold = (i + 1f) / barCount
            val isLit = smoothLevel >= threshold * 0.65f
            val barColor = when {
                !isLit -> colors.hairline
                speechActive -> colors.teal
                else -> colors.accent
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(if (isLit) activeFrac else 0.22f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(barColor),
            )
        }
    }
}

@Composable
fun RamBudgetBar(
    deviceTotalMb: Int,
    asrEstMb: Int,
    mtEstMb: Int,
    liveAppPssMb: Int,
    modifier: Modifier = Modifier,
) {
    val colors = LocalPrismColors.current
    val totalMb = deviceTotalMb.coerceAtLeast(8192)
    val osBaselineMb = (totalMb * 0.34f).toInt().coerceIn(3200, 4800)
    val modelTotalMb = asrEstMb + mtEstMb
    val projectedTotalMb = osBaselineMb + modelTotalMb
    val ratio = projectedTotalMb.toFloat() / totalMb.toFloat()

    val (badgeLabel, badgeBg, badgeFg) = when {
        ratio <= 0.72f -> Triple("余量充裕", colors.tealSoft, colors.teal)
        ratio <= 0.88f -> Triple("贴近红线 · 建议锁后台", colors.amberSoft, colors.amber)
        else -> Triple("压力偏高 · 可切 IQ2 / 4B", colors.crimsonSoft, colors.crimson)
    }

    val osFrac = (osBaselineMb.toFloat() / totalMb).coerceIn(0.05f, 0.8f)
    val asrFrac = (asrEstMb.toFloat() / totalMb).coerceIn(0.02f, 0.4f)
    val mtFrac = (mtEstMb.toFloat() / totalMb).coerceIn(0.04f, (1f - osFrac - asrFrac).coerceAtLeast(0.02f))

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "物理内存预算（总计 ${String.format("%.1f", totalMb / 1024f)} GB）",
                style = MaterialTheme.typography.titleSmall,
                color = colors.inkPrimary,
            )
            StatusBadge(text = badgeLabel, containerColor = badgeBg, contentColor = badgeFg)
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(colors.surfaceSubtle),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(osFrac)
                    .background(colors.inkTertiary.copy(alpha = 0.45f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((asrFrac / (1f - osFrac).coerceAtLeast(0.01f)).coerceIn(0f, 1f))
                    .background(colors.teal),
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(
                            (mtFrac / (1f - osFrac - asrFrac).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                        )
                        .background(if (ratio > 0.88f) colors.amber else colors.accent),
                )
            }
        }

        Spacer(Modifier.height(9.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendDot(color = colors.inkTertiary.copy(alpha = 0.55f), label = "系统/播放器 ~${formatGb(osBaselineMb)}")
            LegendDot(color = colors.teal, label = "耳朵 ${formatGb(asrEstMb)}")
            LegendDot(color = if (ratio > 0.88f) colors.amber else colors.accent, label = "大脑 ${formatGb(mtEstMb)}")
        }

        if (liveAppPssMb > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "当前应用实测占用：${formatGb(liveAppPssMb)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkSecondary,
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    val colors = LocalPrismColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = colors.inkSecondary,
        )
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return String.format("%.2f GB", gb)
    val mb = bytes / (1024.0 * 1024.0)
    if (mb >= 1.0) return String.format("%.0f MB", mb)
    return String.format("%.0f KB", bytes / 1024.0)
}

fun formatSpeed(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "连接中…"
    val mb = bytesPerSec / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format("%.1f MB/s", mb) else String.format("%.0f KB/s", bytesPerSec / 1024.0)
}

private fun formatGb(mb: Int): String = String.format("%.1fG", mb / 1024f)

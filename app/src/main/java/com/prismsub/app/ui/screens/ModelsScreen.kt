package com.prismsub.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismsub.app.model.AppSettings
import com.prismsub.app.model.AsrModelSpec
import com.prismsub.app.model.DownloadStatus
import com.prismsub.app.model.MirrorMode
import com.prismsub.app.model.ModelCatalog
import com.prismsub.app.model.MtModelSpec
import com.prismsub.app.ui.components.StatusBadge
import com.prismsub.app.ui.components.StudioSectionHeader
import com.prismsub.app.ui.components.StudioSurface
import com.prismsub.app.ui.components.formatBytes
import com.prismsub.app.ui.components.formatSpeed
import com.prismsub.app.ui.theme.LocalPrismColors

@Composable
fun ModelsScreen(
    settings: AppSettings,
    statuses: Map<String, DownloadStatus>,
    importMessage: String?,
    onSetMirrorMode: (MirrorMode) -> Unit,
    onSaveCustomMirrors: (String, String) -> Unit,
    onSelectAsr: (String) -> Unit,
    onSelectMt: (String) -> Unit,
    onDownloadAsr: (AsrModelSpec) -> Unit,
    onDownloadMt: (MtModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteAsr: (AsrModelSpec) -> Unit,
    onDeleteMt: (MtModelSpec) -> Unit,
    onImportLocalGguf: () -> Unit,
) {
    val colors = LocalPrismColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Mirror & Local Import Top Bar
        StudioSurface {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("端侧模型库", style = MaterialTheme.typography.headlineSmall, color = colors.inkPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "支持断点续传；可同时存放多个模型，运行时只加载当前启用的 1 组。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.inkSecondary,
                    )
                }
                Spacer(Modifier.width(12.dp))
                FilledTonalButton(
                    onClick = onImportLocalGguf,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("导入本地 GGUF")
                }
            }

            if (!importMessage.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(importMessage, style = MaterialTheme.typography.bodySmall, color = colors.teal)
            }

            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MirrorMode.entries.forEach { mode ->
                    val selected = mode == settings.mirrorMode
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) colors.accent else colors.surfaceSubtle)
                            .clickable { onSetMirrorMode(mode) }
                            .padding(horizontal = 13.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = mode.label,
                            color = if (selected) Color.White else colors.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
            }

            if (settings.mirrorMode == MirrorMode.CUSTOM) {
                var hfText by remember(settings.customHfBase) { mutableStateOf(settings.customHfBase) }
                var ghText by remember(settings.customGhPrefix) { mutableStateOf(settings.customGhPrefix) }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = hfText,
                        onValueChange = { hfText = it },
                        label = { Text("HuggingFace 镜像基址") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = ghText,
                        onValueChange = { ghText = it },
                        label = { Text("GitHub 代理前缀") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { onSaveCustomMirrors(hfText, ghText) },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("保存")
                    }
                }
            }
        }

        // Responsive Two-Pane Models List
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isWide = maxWidth >= 820.dp
            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    MtModelsSection(
                        modifier = Modifier.weight(1.1f),
                        settings = settings,
                        statuses = statuses,
                        onSelectMt = onSelectMt,
                        onDownloadMt = onDownloadMt,
                        onCancelDownload = onCancelDownload,
                        onDeleteMt = onDeleteMt,
                    )
                    AsrModelsSection(
                        modifier = Modifier.weight(0.9f),
                        settings = settings,
                        statuses = statuses,
                        onSelectAsr = onSelectAsr,
                        onDownloadAsr = onDownloadAsr,
                        onCancelDownload = onCancelDownload,
                        onDeleteAsr = onDeleteAsr,
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    MtModelsSection(
                        modifier = Modifier.fillMaxWidth(),
                        settings = settings,
                        statuses = statuses,
                        onSelectMt = onSelectMt,
                        onDownloadMt = onDownloadMt,
                        onCancelDownload = onCancelDownload,
                        onDeleteMt = onDeleteMt,
                    )
                    AsrModelsSection(
                        modifier = Modifier.fillMaxWidth(),
                        settings = settings,
                        statuses = statuses,
                        onSelectAsr = onSelectAsr,
                        onDownloadAsr = onDownloadAsr,
                        onCancelDownload = onCancelDownload,
                        onDeleteAsr = onDeleteAsr,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun MtModelsSection(
    modifier: Modifier,
    settings: AppSettings,
    statuses: Map<String, DownloadStatus>,
    onSelectMt: (String) -> Unit,
    onDownloadMt: (MtModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteMt: (MtModelSpec) -> Unit,
) {
    StudioSurface(modifier = modifier) {
        StudioSectionHeader(title = "翻译大脑（GGUF · llama.cpp）")
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (settings.customMtPath.isNotBlank()) {
                val customSpec = ModelCatalog.findMt(ModelCatalog.CUSTOM_LOCAL_MT_ID, settings.customMtPath)
                ModelRowCard(
                    title = customSpec.name,
                    subtitle = customSpec.subtitle,
                    badge = customSpec.languagesBadge,
                    recommendedTag = "已导入",
                    sizeLabel = "本地文件",
                    ramLabel = "按文件体积估算",
                    selected = settings.selectedMtId == ModelCatalog.CUSTOM_LOCAL_MT_ID,
                    status = DownloadStatus.Ready(0L),
                    onSelect = { onSelectMt(ModelCatalog.CUSTOM_LOCAL_MT_ID) },
                    onDownload = {},
                    onCancel = {},
                    onDelete = null,
                )
            }

            ModelCatalog.mtModels.forEach { spec ->
                val status = statuses[spec.id] ?: DownloadStatus.NotInstalled
                ModelRowCard(
                    title = spec.name,
                    subtitle = spec.subtitle,
                    badge = spec.languagesBadge,
                    recommendedTag = spec.recommendedTag,
                    sizeLabel = formatBytes(spec.sizeBytes),
                    ramLabel = "约 ${String.format("%.1f", spec.estimatedRamMb / 1024f)}G 内存",
                    selected = settings.selectedMtId == spec.id,
                    status = status,
                    onSelect = { onSelectMt(spec.id) },
                    onDownload = { onDownloadMt(spec) },
                    onCancel = { onCancelDownload(spec.id) },
                    onDelete = { onDeleteMt(spec) },
                )
            }
        }
    }
}

@Composable
private fun AsrModelsSection(
    modifier: Modifier,
    settings: AppSettings,
    statuses: Map<String, DownloadStatus>,
    onSelectAsr: (String) -> Unit,
    onDownloadAsr: (AsrModelSpec) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteAsr: (AsrModelSpec) -> Unit,
) {
    StudioSurface(modifier = modifier) {
        StudioSectionHeader(title = "听写耳朵（ASR · sherpa-onnx）")
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ModelCatalog.asrModels.forEach { spec ->
                val status = statuses[spec.id] ?: DownloadStatus.NotInstalled
                ModelRowCard(
                    title = spec.name,
                    subtitle = spec.subtitle,
                    badge = spec.languagesBadge,
                    recommendedTag = spec.recommendedTag,
                    sizeLabel = formatBytes(spec.sizeBytes),
                    ramLabel = "约 ${String.format("%.1f", spec.estimatedRamMb / 1024f)}G 内存",
                    selected = settings.selectedAsrId == spec.id,
                    status = status,
                    onSelect = { onSelectAsr(spec.id) },
                    onDownload = { onDownloadAsr(spec) },
                    onCancel = { onCancelDownload(spec.id) },
                    onDelete = { onDeleteAsr(spec) },
                )
            }
        }
    }
}

@Composable
private fun ModelRowCard(
    title: String,
    subtitle: String,
    badge: String,
    recommendedTag: String?,
    sizeLabel: String,
    ramLabel: String,
    selected: Boolean,
    status: DownloadStatus,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val colors = LocalPrismColors.current
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.accentSoft.copy(alpha = 0.6f) else colors.surfaceSubtle)
            .border(
                width = if (selected) 1.2.dp else 1.dp,
                color = if (selected) colors.accent.copy(alpha = 0.55f) else Color.Transparent,
                shape = shape,
            )
            .clickable { onSelect() }
            .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!recommendedTag.isNullOrBlank()) {
                    StatusBadge(
                        text = recommendedTag,
                        containerColor = colors.tealSoft,
                        contentColor = colors.teal,
                    )
                }
            }
            if (selected) {
                StatusBadge(text = "已选用", containerColor = colors.accent, contentColor = Color.White)
            }
        }

        Spacer(Modifier.height(5.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = colors.inkSecondary,
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "$badge  ·  $sizeLabel  ·  $ramLabel",
                fontSize = 11.5.sp,
                color = colors.inkTertiary,
                modifier = Modifier.weight(1f),
            )

            Spacer(Modifier.width(8.dp))

            when (status) {
                is DownloadStatus.Ready -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!selected) {
                            FilledTonalButton(
                                onClick = onSelect,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("启用", fontSize = 12.sp)
                            }
                        }
                        if (onDelete != null) {
                            IconButton(onClick = onDelete) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "删除模型",
                                    tint = colors.inkTertiary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }

                is DownloadStatus.Downloading -> {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Rounded.Close, "取消下载", tint = colors.crimson)
                    }
                }

                is DownloadStatus.Extracting -> {
                    Text("解压中…", fontSize = 12.sp, color = colors.accent, fontWeight = FontWeight.Medium)
                }

                is DownloadStatus.NotInstalled, is DownloadStatus.Failed -> {
                    Button(
                        onClick = onDownload,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (status is DownloadStatus.Failed) "重试" else "下载", fontSize = 12.sp)
                    }
                }
            }
        }

        when (status) {
            is DownloadStatus.Downloading -> {
                val frac = if (status.totalBytes > 0) {
                    (status.downloadedBytes.toFloat() / status.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { frac },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = colors.accent,
                    trackColor = colors.hairline,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${formatBytes(status.downloadedBytes)} / ${formatBytes(status.totalBytes)}  ·  ${formatSpeed(status.speedBytesPerSec)}",
                    fontSize = 11.sp,
                    color = colors.inkSecondary,
                )
            }

            is DownloadStatus.Extracting -> {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = colors.teal,
                    trackColor = colors.hairline,
                )
                Spacer(Modifier.height(4.dp))
                Text(status.message, fontSize = 11.sp, color = colors.teal)
            }

            is DownloadStatus.Failed -> {
                Spacer(Modifier.height(6.dp))
                Text(status.reason, fontSize = 11.5.sp, color = colors.crimson)
            }

            else -> Unit
        }
    }
}

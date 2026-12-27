package com.noches.chunkoidng.ui.screens.history

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.noches.chunkoidng.R
import com.noches.chunkoidng.core.world.ConversionHistoryRecord
import com.noches.chunkoidng.core.world.Edition
import java.util.Date

/** 详情里可以展开的操作分组（同一时间只有一组展开）。 */
private enum class HistoryDetailSection { EXPORT, SEND }

/** 行内展开子列表里的一行。 */
private data class HistorySubEntry(
    val label: String,
    val supporting: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

/**
 * "存档详细信息"对话框（操作清单式 + 行内展开）。
 *
 * 标题 = 存档名；第二行 = 任务 · 来源 → 目标；2×2 事实表；已导出才有「导出位置」卡片；
 * 下方三条操作行：导出与分享 / 用其他功能打开 / 删除记录。
 * 前两条点击后在本行下方原地展开子列表（单开，再点收起，展开后自动滚动到完整可见）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HistoryDetailDialog(
    record: ConversionHistoryRecord,
    hasWorld: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onExport: (HistoryExportAction) -> Unit,
    onSend: (HistorySendAction) -> Unit,
    onDelete: () -> Unit
) {
    val exportActions = HistoryActions.exportActions(record, hasWorld)
    val sendActions = HistoryActions.sendActions(record, hasWorld)
    val exportEnabled = exportActions.isNotEmpty() && !busy
    val sendEnabled = sendActions.isNotEmpty() && !busy
    var expandedSection by remember(record.id) { mutableStateOf<HistoryDetailSection?>(null) }
    val scrollState = rememberScrollState()
    val bringIntoViewRequester = remember { BringIntoViewRequester() }

    // 某个分组不可用（缓存没了 / 开始导出）时收起它，避免停在不可用状态
    LaunchedEffect(exportEnabled, sendEnabled) {
        if (expandedSection == HistoryDetailSection.EXPORT && !exportEnabled) {
            expandedSection = null
        }
        if (expandedSection == HistoryDetailSection.SEND && !sendEnabled) {
            expandedSection = null
        }
    }

    // 展开后等新内容排版完成，再提示滚动容器把子列表整个露出来
    LaunchedEffect(expandedSection, record.id) {
        if (expandedSection == null) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        bringIntoViewRequester.bringIntoView()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Column {
                Text(
                    text = record.worldName,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.history_detail_kind_edition,
                        taskTitle(record.kind),
                        "${editionText(record.sourceEdition)} → ${targetText(record)}"
                    ),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
            ) {
                // 2×2 事实表
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    DetailFact(
                        label = stringResource(R.string.history_detail_label_duration),
                        value = stringResource(
                            R.string.history_detail_duration_value,
                            record.durationMs / 1000.0
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    DetailFact(
                        label = stringResource(R.string.history_detail_label_size),
                        value = formatSize(record.sizeBytes),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    DetailFact(
                        label = stringResource(R.string.history_detail_label_task),
                        value = taskTitle(record.kind),
                        modifier = Modifier.weight(1f)
                    )
                    DetailFact(
                        label = stringResource(R.string.history_detail_label_finished),
                        value = finishedAtText(record),
                        modifier = Modifier.weight(1f)
                    )
                }

                // 未导出时整块不显示
                record.exportedUri?.let { uri ->
                    Spacer(Modifier.height(10.dp))
                    DetailExportPosition(
                        uri = uri,
                        onCopy = { onExport(HistoryExportAction.COPY_EXPORT_URI) }
                    )
                }

                if (!hasWorld) {
                    Spacer(Modifier.height(12.dp))
                    CacheMissingBanner()
                }

                HorizontalDivider(
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                DetailActionRow(
                    icon = Icons.Outlined.Archive,
                    title = stringResource(R.string.history_detail_export_share),
                    supporting = exportSupporting(record),
                    enabled = exportEnabled,
                    expandable = true,
                    expanded = expandedSection == HistoryDetailSection.EXPORT,
                    onClick = {
                        expandedSection = if (expandedSection == HistoryDetailSection.EXPORT) {
                            null
                        } else {
                            HistoryDetailSection.EXPORT
                        }
                    }
                )
                AnimatedVisibility(
                    visible = expandedSection == HistoryDetailSection.EXPORT,
                    enter = fadeIn(animationSpec = tween(180)) + expandVertically(animationSpec = tween(180, easing = FastOutSlowInEasing)),
                    exit = fadeOut(animationSpec = tween(140)) + shrinkVertically(animationSpec = tween(140, easing = FastOutSlowInEasing))
                ) {
                    HistoryExpandedList(
                        entries = exportActions.map { action ->
                            HistorySubEntry(
                                label = action.label(),
                                supporting = action.supporting(record),
                                icon = action.icon(),
                                onClick = {
                                    expandedSection = null
                                    onExport(action)
                                }
                            )
                        },
                        modifier = Modifier.bringIntoViewRequester(bringIntoViewRequester)
                    )
                }

                DetailActionRow(
                    icon = Icons.AutoMirrored.Outlined.Send,
                    title = stringResource(R.string.history_detail_send_to),
                    supporting = sendSupporting(record, hasWorld, sendActions.size),
                    enabled = sendEnabled,
                    expandable = true,
                    expanded = expandedSection == HistoryDetailSection.SEND,
                    onClick = {
                        expandedSection = if (expandedSection == HistoryDetailSection.SEND) {
                            null
                        } else {
                            HistoryDetailSection.SEND
                        }
                    }
                )
                AnimatedVisibility(
                    visible = expandedSection == HistoryDetailSection.SEND,
                    enter = fadeIn(animationSpec = tween(180)) + expandVertically(animationSpec = tween(180, easing = FastOutSlowInEasing)),
                    exit = fadeOut(animationSpec = tween(140)) + shrinkVertically(animationSpec = tween(140, easing = FastOutSlowInEasing))
                ) {
                    HistoryExpandedList(
                        entries = sendActions.map { action ->
                            HistorySubEntry(
                                label = action.label(),
                                supporting = action.supporting(),
                                icon = action.icon(),
                                onClick = {
                                    expandedSection = null
                                    onSend(action)
                                }
                            )
                        },
                        modifier = Modifier.bringIntoViewRequester(bringIntoViewRequester)
                    )
                }

                DetailActionRow(
                    icon = Icons.Outlined.Delete,
                    title = stringResource(R.string.history_detail_delete),
                    supporting = stringResource(R.string.history_detail_delete_hint),
                    enabled = !busy,
                    danger = true,
                    onClick = onDelete
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.history_close))
            }
        }
    )
}

@Composable
private fun DetailFact(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.3.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** 「导出位置」信息块：只在已经导出过时出现。 */
@Composable
private fun DetailExportPosition(uri: String, onCopy: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.history_detail_export_card_title),
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.3.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = middleEllipsis(uri, keepStart = 26, keepEnd = 18),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = stringResource(R.string.history_detail_copy_export_uri),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 缓存缺失时的错误提示条。 */
@Composable
private fun CacheMissingBanner() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = stringResource(R.string.history_cache_missing),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

/**
 * 操作清单里的一行（图标 + 标题 + 副标题 + chevron）。
 * [expandable] 为 true 时该行可展开：展开后高亮，chevron 旋转 90° 朝下。
 */
@Composable
private fun DetailActionRow(
    icon: ImageVector,
    title: String,
    supporting: String,
    enabled: Boolean = true,
    danger: Boolean = false,
    expandable: Boolean = false,
    expanded: Boolean = false,
    onClick: () -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expandable && expanded) 90f else 0f,
        label = "history_detail_chevron"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (expandable && expanded) {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    Color.Transparent
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(26.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.Medium,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = supporting,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            modifier = Modifier
                .size(20.dp)
                .rotate(chevronRotation),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * 行内展开的子列表（审核版 C 的 A 缩进列表）：与操作行标题文字左对齐，
 * 每项 = 20dp 图标 + 14sp 标题 + 12sp 副标题。
 */
@Composable
private fun HistoryExpandedList(
    entries: List<HistorySubEntry>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 46.dp, top = 2.dp, bottom = 6.dp)
    ) {
        entries.forEach { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = entry.onClick)
                    .padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = entry.icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.label,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = entry.supporting,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** 任务标签（存档转换 / 维度与区块裁剪 / 解密 / 加密 / 投影·结构管理 / Midi 转红石音乐）。 */
@Composable
private fun taskTitle(kind: com.noches.chunkoidng.core.world.TaskKind): String =
    stringResource(kind.titleRes)

/** 完成时间：跟随系统日期 / 时间格式。 */
@Composable
private fun finishedAtText(record: ConversionHistoryRecord): String {
    val context = LocalContext.current
    val millis = if (record.finishedAt > 0L) record.finishedAt else record.createdAt
    return remember(millis) {
        val date = Date(millis)
        val datePart = DateFormat.getMediumDateFormat(context).format(date)
        val timePart = DateFormat.getTimeFormat(context).format(date)
        "$datePart $timePart"
    }
}

/** 「导出与分享」行的副标题。 */
@Composable
private fun exportSupporting(record: ConversionHistoryRecord): String {
    val base = stringResource(R.string.history_detail_export_hint)
    return if (record.targetEdition == Edition.BEDROCK) {
        base + stringResource(R.string.history_detail_export_hint_import)
    } else {
        base
    }
}

/** 「用其他功能打开」行的副标题。 */
@Composable
private fun sendSupporting(record: ConversionHistoryRecord, hasWorld: Boolean, count: Int): String =
    when {
        !hasWorld -> stringResource(R.string.history_detail_send_hint_no_cache)
        count == 0 -> stringResource(R.string.history_detail_send_hint_empty)
        record.targetEdition == Edition.NETEASE -> stringResource(R.string.history_detail_send_hint_only_decrypt)
        else -> stringResource(R.string.history_detail_send_hint_count, count)
    }

@Composable
private fun HistoryExportAction.label(): String = when (this) {
    HistoryExportAction.ARCHIVE -> stringResource(R.string.history_detail_export_archive)
    HistoryExportAction.FOLDER -> stringResource(R.string.history_detail_export_folder)
    HistoryExportAction.IMPORT_GAME -> stringResource(R.string.history_detail_import_game)
    HistoryExportAction.IMPORT_CHINESE -> stringResource(R.string.history_import_chinese)
    HistoryExportAction.IMPORT_JAVA -> stringResource(R.string.history_import_java)
    HistoryExportAction.COPY_EXPORT_URI -> stringResource(R.string.history_detail_copy_export_uri)
}

@Composable
private fun HistoryExportAction.supporting(record: ConversionHistoryRecord): String = when (this) {
    HistoryExportAction.ARCHIVE -> if (record.targetEdition == Edition.BEDROCK) {
        stringResource(R.string.history_detail_export_archive_hint_mcworld)
    } else {
        stringResource(R.string.history_detail_export_archive_hint_zip)
    }
    HistoryExportAction.FOLDER -> stringResource(R.string.history_detail_export_folder_hint)
    HistoryExportAction.IMPORT_GAME -> stringResource(R.string.history_detail_export_import_hint)
    HistoryExportAction.IMPORT_CHINESE -> stringResource(R.string.history_import_chinese_hint)
    HistoryExportAction.IMPORT_JAVA -> stringResource(R.string.history_import_java_hint)
    HistoryExportAction.COPY_EXPORT_URI -> stringResource(R.string.history_detail_copy_export_uri_hint)
}

private fun HistoryExportAction.icon(): ImageVector = when (this) {
    HistoryExportAction.ARCHIVE -> Icons.Outlined.Archive
    HistoryExportAction.FOLDER -> Icons.Outlined.Folder
    HistoryExportAction.IMPORT_GAME -> Icons.AutoMirrored.Outlined.OpenInNew
    HistoryExportAction.IMPORT_CHINESE -> Icons.Outlined.Smartphone
    HistoryExportAction.IMPORT_JAVA -> Icons.Outlined.Computer
    HistoryExportAction.COPY_EXPORT_URI -> Icons.Outlined.ContentCopy
}

@Composable
private fun HistorySendAction.label(): String = when (this) {
    HistorySendAction.CONVERTER -> stringResource(R.string.history_detail_send_converter)
    HistorySendAction.PRUNER -> stringResource(R.string.history_detail_send_pruner)
    HistorySendAction.NBT -> stringResource(R.string.history_detail_send_nbt)
    HistorySendAction.STRUCTURE -> stringResource(R.string.history_detail_send_structure)
    HistorySendAction.ENCRYPT -> stringResource(R.string.history_detail_encrypt)
    HistorySendAction.DECRYPT -> stringResource(R.string.history_detail_decrypt)
}

@Composable
private fun HistorySendAction.supporting(): String = when (this) {
    HistorySendAction.CONVERTER -> stringResource(R.string.history_detail_send_converter_hint)
    HistorySendAction.PRUNER -> stringResource(R.string.history_detail_send_pruner_hint)
    HistorySendAction.NBT -> stringResource(R.string.history_detail_send_nbt_hint)
    HistorySendAction.STRUCTURE -> stringResource(R.string.history_detail_send_structure_hint)
    HistorySendAction.ENCRYPT -> stringResource(R.string.history_detail_send_encrypt_hint)
    HistorySendAction.DECRYPT -> stringResource(R.string.history_detail_send_decrypt_hint)
}

private fun HistorySendAction.icon(): ImageVector = when (this) {
    HistorySendAction.CONVERTER -> Icons.Outlined.SwapHoriz
    HistorySendAction.PRUNER -> Icons.Outlined.ContentCut
    HistorySendAction.NBT -> Icons.Outlined.Edit
    HistorySendAction.STRUCTURE -> Icons.Outlined.Layers
    HistorySendAction.ENCRYPT -> Icons.Outlined.Lock
    HistorySendAction.DECRYPT -> Icons.Outlined.LockOpen
}

package com.ccdc321.jianwei.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ccdc321.jianwei.model.DEFAULT_FILE_ROOTS
import com.ccdc321.jianwei.model.SnapshotMeta
import com.ccdc321.jianwei.model.SnapshotOptions

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SnapshotsScreen(
    state: UiState,
    onCreate: (String, SnapshotOptions, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onSelectOld: (String) -> Unit,
    onSelectNew: (String) -> Unit,
    onExport: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onCompareLatest: () -> Unit,
    onGoCompare: () -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SnapshotMeta?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("快照对比", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "刷机或系统更新前点“保存当前快照”，更新后再保存一次即可看到版本、分区、应用与文件差异。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { showCreate = true }, enabled = !state.busy) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("保存当前快照")
                        }
                        OutlinedButton(
                            onClick = onCompareLatest,
                            enabled = state.metas.size >= 2 && !state.busy
                        ) {
                            Icon(Icons.Filled.CompareArrows, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("对比最近两次")
                        }
                    }
                    if (state.oldId != null || state.newId != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "A=${state.oldId?.takeLast(4) ?: "未选"}  B=${state.newId?.takeLast(4) ?: "未选"}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Spacer(Modifier.width(12.dp))
                            TextButton(onClick = onGoCompare) { Text("前往对比 →") }
                        }
                    }
                    if (state.busy) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(
                            state.progress,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }

        if (state.metas.isEmpty() && !state.busy) {
            item {
                Text(
                    "还没有快照。点“保存当前快照”建立第一份基线。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(state.metas, key = { it.id }) { meta ->
            SnapshotCard(
                meta = meta,
                isOld = state.oldId == meta.id,
                isNew = state.newId == meta.id,
                onSelectOld = { onSelectOld(meta.id) },
                onSelectNew = { onSelectNew(meta.id) },
                onExport = { onExport(meta.id) },
                onOpenDetail = { onOpenDetail(meta.id) },
                onDelete = { deleting = meta }
            )
        }
    }

    if (showCreate) {
        CreateSnapshotDialog(
            rootMode = state.rootMode,
            onDismiss = { showCreate = false },
            onConfirm = { label, options, compare ->
                showCreate = false
                onCreate(label, options, compare)
            }
        )
    }

    deleting?.let { meta ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除快照？") },
            text = { Text("将删除「${meta.label}」的本地存档，此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(meta.id)
                    deleting = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnapshotCard(
    meta: SnapshotMeta,
    isOld: Boolean,
    isNew: Boolean,
    onSelectOld: () -> Unit,
    onSelectNew: () -> Unit,
    onExport: () -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        onClick = onOpenDetail,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isOld || isNew)
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(meta.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                if (isOld) Badge { Text("A 旧") }
                if (isNew) { Spacer(Modifier.width(6.dp)); Badge { Text("B 新") } }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "${formatDateTime(meta.createdAt)} · ${meta.model} · Android ${meta.androidRelease} (${meta.sdkInt})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                buildString {
                    append("应用 ${meta.packageCount}")
                    append(" · 分区 ${meta.partitionCount}")
                    if (meta.fileCount > 0) append(" · 文件 ${meta.fileCount}")
                    if (meta.rootAvailable) append(" · Root")
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onOpenDetail, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("详情")
                }
                TextButton(onClick = onSelectOld, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(if (isOld) "✓ 旧版 A" else "设为旧 A")
                }
                TextButton(onClick = onSelectNew, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(if (isNew) "✓ 新版 B" else "设为新 B")
                }
                TextButton(onClick = onExport, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Filled.IosShare, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("导出")
                }
                TextButton(onClick = onDelete, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("删除")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CreateSnapshotDialog(
    rootMode: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, SnapshotOptions, Boolean) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(SnapshotOptions()) }
    var comparePrev by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("保存当前快照") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("备注（可留空，如：更新前 / CoCo V40）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                CheckRow("应用列表与版本", options.includePackages) {
                    options = options.copy(includePackages = it)
                }
                CheckRow("系统属性（getprop / build.prop）", options.includeProps) {
                    options = options.copy(includeProps = it)
                }
                CheckRow("分区容量与挂载信息", options.includePartitions) {
                    options = options.copy(includePartitions = it)
                }
                CheckRow("文件元数据扫描（较慢，默认关闭）", options.scanFiles) {
                    options = options.copy(scanFiles = it)
                }
                if (options.scanFiles) {
                    Text(
                        "扫描目录（仅记录大小/时间/权限/SELinux，不读内容）：",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(start = 8.dp, top = 4.dp)
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DEFAULT_FILE_ROOTS.forEach { r ->
                            val selected = options.fileRoots.contains(r)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val cur = options.fileRoots.toMutableList()
                                    if (selected) cur.remove(r) else cur.add(r)
                                    options = options.copy(fileRoots = cur)
                                },
                                label = { Text(r.removePrefix("/")) }
                            )
                        }
                    }
                }
                if (!rootMode) {
                    Text(
                        "未开启 Root 进阶模式：受限节点可能为空，可在“系统”页开启。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                CheckRow("保存后自动与上一版对比", comparePrev) { comparePrev = it }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(label.trim(), options, comparePrev) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun CheckRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

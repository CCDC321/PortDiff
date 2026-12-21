package com.ccdc321.jianwei.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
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
    onExport: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onCompareCurrent: (String) -> Unit,
    onImportUri: (Uri) -> Unit,
    onScanDownloads: () -> Unit,
    onQrImport: () -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SnapshotMeta?>(null) }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportUri) }

    val configuration = LocalConfiguration.current
    // 折叠内屏横屏高度只有约 360dp：左侧固定操作区，右侧快照列表独立滚动，避免主按钮被挤到屏幕外。
    val wideTwoPane = configuration.screenWidthDp >= 720

    fun launchJsonPicker() {
        filePicker.launch(arrayOf("application/json", "text/plain", "*/*"))
    }

    if (wideTwoPane) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SnapshotHeroCard(
                state = state,
                onCreateClick = { showCreate = true },
                onPickJson = ::launchJsonPicker,
                onScanDownloads = onScanDownloads,
                onQrImport = onQrImport,
                modifier = Modifier
                    .width(350.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, top = 16.dp, end = 4.dp, bottom = 24.dp)
            )
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(start = 0.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                snapshotListItems(
                    state = state,
                    onExport = onExport,
                    onOpenDetail = onOpenDetail,
                    onCompareCurrent = onCompareCurrent,
                    onDelete = { deleting = it }
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SnapshotHeroCard(
                    state = state,
                    onCreateClick = { showCreate = true },
                    onPickJson = ::launchJsonPicker,
                    onScanDownloads = onScanDownloads,
                    onQrImport = onQrImport
                )
            }
            snapshotListItems(
                state = state,
                onExport = onExport,
                onOpenDetail = onOpenDetail,
                onCompareCurrent = onCompareCurrent,
                onDelete = { deleting = it }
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
            text = { Text("将删除「${SnapshotLabels.title(meta)}」的本地存档，此操作不可恢复。") },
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

private fun LazyListScope.snapshotListItems(
    state: UiState,
    onExport: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onCompareCurrent: (String) -> Unit,
    onDelete: (SnapshotMeta) -> Unit
) {
    item {
        Text(
            "我的快照（${state.metas.size}）",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
    }

    if (state.metas.isEmpty() && !state.busy) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "还没有快照。先点上方按钮，保存当前系统作为更新前基线。",
                    Modifier.padding(18.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    items(state.metas, key = { it.id }) { meta ->
        SnapshotCard(
            meta = meta,
            busy = state.busy,
            onExport = { onExport(meta.id) },
            onOpenDetail = { onOpenDetail(meta.id) },
            onCompareCurrent = { onCompareCurrent(meta.id) },
            onDelete = { onDelete(meta) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SnapshotHeroCard(
    state: UiState,
    onCreateClick: () -> Unit,
    onPickJson: () -> Unit,
    onScanDownloads: () -> Unit,
    onQrImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("刷机 / 更新对比", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            StepText("1", "更新前保存一份快照")
            StepText("2", "更新后，在这份快照上点“对比现在”")
            StepText("3", "也可以再保存一份，或到“对比”页比较两份存档")

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onCreateClick,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("保存当前快照")
            }

            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onPickJson,
                    leadingIcon = {
                        Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("导入 JSON") }
                )
                AssistChip(
                    onClick = onScanDownloads,
                    leadingIcon = {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("扫描下载目录") }
                )
                AssistChip(
                    onClick = onQrImport,
                    leadingIcon = {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("扫码导入") }
                )
            }

            if (state.busy) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                if (state.progress.isNotBlank()) {
                    Text(
                        state.progress,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepText(number: String, text: String) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(
                number,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SnapshotCard(
    meta: SnapshotMeta,
    busy: Boolean,
    onExport: () -> Unit,
    onOpenDetail: () -> Unit,
    onCompareCurrent: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        onClick = onOpenDetail,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            val userLabel = SnapshotLabels.userLabel(meta.label)
            val hasUserLabel = userLabel != null
            val fullVersion = meta.custIncremental?.takeIf { it.isNotBlank() }
                ?: meta.displayVersion?.takeIf { it.isNotBlank() }
            val shortTag = SnapshotLabels.shortTag(meta)
            val title = SnapshotLabels.title(meta)

            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2
            )

            Spacer(Modifier.height(5.dp))
            Text(
                "${formatDateTime(meta.createdAt)} · Android ${meta.androidRelease}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (hasUserLabel && !shortTag.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        shortTag,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            if (!fullVersion.isNullOrBlank() && fullVersion != title && fullVersion != shortTag) {
                Spacer(Modifier.height(if (hasUserLabel && shortTag != null) 5.dp else 8.dp))
                Text(
                    fullVersion,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }

            Spacer(Modifier.height(6.dp))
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

            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onCompareCurrent,
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.CompareArrows,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("对比现在")
                }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onOpenDetail) { Text("详情") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onExport) {
                    Icon(Icons.Filled.IosShare, contentDescription = "导出快照")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "删除快照")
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
                if (options.includePackages) {
                    CheckRow("应用组件、权限与 Native 库", options.includeComponents) {
                        options = options.copy(includeComponents = it)
                    }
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
                    CheckRow(
                        "同时扫描下载 / 文档 / 媒体目录（建议 Root，文件可能很多）",
                        options.includeUserFiles
                    ) {
                        options = options.copy(includeUserFiles = it)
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
                CheckRow("保存后自动与上一份快照对比", comparePrev) { comparePrev = it }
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

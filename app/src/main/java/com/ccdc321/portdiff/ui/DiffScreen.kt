package com.ccdc321.portdiff.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ccdc321.portdiff.model.ChangeKind
import com.ccdc321.portdiff.model.SnapshotDiff
import java.io.File

private enum class DiffFilter(val label: String) {
    OVERVIEW("概览"),
    SYSTEM("系统"),
    PARTITION("分区"),
    PACKAGE("应用"),
    PROP("属性"),
    FILE("文件")
}

@Composable
fun DiffScreen(
    state: UiState,
    onRunDiff: () -> Unit,
    onSwap: () -> Unit,
    onExport: () -> Unit,
    onShare: (File, String) -> Unit,
    onCompareLatest: () -> Unit
) {
    val diff = state.diff
    var filter by remember { mutableStateOf(DiffFilter.OVERVIEW) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("版本对比", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "A 旧：${state.oldId?.takeLast(8) ?: "未选择"}\nB 新：${state.newId?.takeLast(8) ?: "未选择"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRunDiff,
                        enabled = state.oldId != null && state.newId != null && !state.diffBusy
                    ) { Text("开始对比") }
                    OutlinedButton(onClick = onSwap, enabled = state.oldId != null || state.newId != null) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("交换")
                    }
                    OutlinedButton(onClick = onCompareLatest, enabled = state.metas.size >= 2) {
                        Text("最近两次")
                    }
                }
                if (state.diffBusy) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }

        if (diff == null && !state.diffBusy) {
            Spacer(Modifier.height(24.dp))
            Text(
                "在“快照”页把两份存档分别设为 A（旧）和 B（新），或直接点“对比最近两次”。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Column
        }

        if (diff != null) {
            Spacer(Modifier.height(12.dp))
            SummaryRow(diff)

            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DiffFilter.entries.forEach { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(f.label) }
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = onExport) {
                    Icon(Icons.Filled.IosShare, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("导出 HTML / JSON")
                }
                state.exportFiles.forEach { f ->
                    Spacer(Modifier.width(8.dp))
                    AssistChip(
                        onClick = {
                            val mime = if (f.extension.equals("html", true)) "text/html" else "application/json"
                            onShare(f, mime)
                        },
                        label = { Text(f.name.take(22) + "…") }
                    )
                }
            }

            DiffList(filter, diff)
        }
    }
}

@Composable
private fun SummaryRow(d: SnapshotDiff) {
    val s = d.summary
    val items = listOf(
        s.deviceFields to "系统字段",
        (s.propsAdded + s.propsRemoved + s.propsModified) to "属性",
        (s.partitionsAdded + s.partitionsRemoved + s.partitionsSizeChanged) to "分区",
        (s.packagesAdded + s.packagesRemoved + s.packagesUpdated) to "应用",
        (s.filesAdded + s.filesRemoved + s.filesContentModified) to "文件实质",
        s.filesTimestampOnly to "仅时间戳"
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { (n, label) ->
            Card {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(n.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun DiffList(filter: DiffFilter, d: SnapshotDiff) {
    when (filter) {
        DiffFilter.OVERVIEW -> {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { HintCard("切换上方分类查看明细；完整报告可导出 HTML。") }
                if (d.deviceChanges.isNotEmpty()) item { SectionPreview("系统字段", d.deviceChanges.size) }
                if (d.partitionChanges.isNotEmpty()) item { SectionPreview("分区变化", d.partitionChanges.size) }
                if (d.packageChanges.isNotEmpty()) item { SectionPreview("应用变化", d.packageChanges.size) }
                if (d.propChanges.isNotEmpty()) item { SectionPreview("属性变化", d.propChanges.size) }
                if (d.fileChanges.isNotEmpty()) item { SectionPreview("文件变化", d.fileChanges.size) }
            }
        }
        DiffFilter.SYSTEM -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.deviceChanges, key = { "dev-${it.field}" }) { c ->
                ChangeCard(c.field, "${c.oldValue ?: "—"}\n→ ${c.newValue ?: "—"}", "修改", ChangeKind.MODIFIED)
            }
        }
        DiffFilter.PARTITION -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.partitionChanges, key = { "part-${it.mountPoint}" }) { c ->
                val sub = buildString {
                    append("已用 ${formatKb(c.oldUsedKb)} → ${formatKb(c.newUsedKb)}")
                    append("\n总容量 ${formatKb(c.oldTotalKb)} → ${formatKb(c.newTotalKb)}")
                    if (c.fsTypeChanged) append("\n文件系统 ${c.oldFsType} → ${c.newFsType}")
                }
                ChangeCard(c.mountPoint, sub, kindLabel(c.kind), c.kind)
            }
        }
        DiffFilter.PACKAGE -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.packageChanges, key = { "pkg-${it.packageName}" }) { c ->
                val sub = when (c.kind) {
                    ChangeKind.ADDED -> "新增 ${c.newVersionName ?: c.newVersionCode}"
                    ChangeKind.REMOVED -> "移除（原 ${c.oldVersionName ?: c.oldVersionCode}）"
                    ChangeKind.MODIFIED -> "${c.oldVersionName ?: c.oldVersionCode} → ${c.newVersionName ?: c.newVersionCode}"
                }
                ChangeCard(c.packageName, sub, kindLabel(c.kind), c.kind, mono = true)
            }
        }
        DiffFilter.PROP -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.propChanges, key = { "prop-${it.source}-${it.key}" }) { c ->
                val sub = buildString {
                    append("[${c.source}] ")
                    when (c.kind) {
                        ChangeKind.ADDED -> append(c.newValue)
                        ChangeKind.REMOVED -> append("删除：${c.oldValue}")
                        ChangeKind.MODIFIED -> append("${c.oldValue}\n→ ${c.newValue}")
                    }
                }
                ChangeCard(c.key, sub, kindLabel(c.kind), c.kind, mono = true)
            }
        }
        DiffFilter.FILE -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.fileChanges, key = { "file-${it.path}" }) { c ->
                val sub = buildString {
                    append("大小 ${c.oldSize ?: "—"} → ${c.newSize ?: "—"}")
                    if (c.modeChanged) append("\n权限 ${c.oldMode} → ${c.newMode}")
                    if (c.contextChanged) append("\nSELinux ${c.oldContext} → ${c.newContext}")
                    if (c.timestampOnly) append("\n（仅构建时间戳变化）")
                }
                val tag = when {
                    c.timestampOnly -> "时间戳"
                    else -> kindLabel(c.kind)
                }
                ChangeCard(c.path, sub, tag, c.kind, mono = true)
            }
        }
    }
}

private fun kindLabel(k: ChangeKind): String = when (k) {
    ChangeKind.ADDED -> "新增"
    ChangeKind.REMOVED -> "删除"
    ChangeKind.MODIFIED -> "修改"
}

@Composable
private fun HintCard(text: String) {
    Card(Modifier.fillMaxWidth()) {
        Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SectionPreview(title: String, count: Int) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("$count 条", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ChangeCard(
    title: String,
    subtitle: String,
    tag: String,
    kind: ChangeKind,
    mono: Boolean = false
) {
    val color = when (kind) {
        ChangeKind.ADDED -> Color(0xFF1A9E5C)
        ChangeKind.REMOVED -> Color(0xFFD83A3A)
        ChangeKind.MODIFIED -> Color(0xFFB8790B)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tag,
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    style = if (mono) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    else MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

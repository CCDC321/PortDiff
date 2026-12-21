package com.ccdc321.jianwei.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ccdc321.jianwei.model.ChangeKind
import com.ccdc321.jianwei.model.ComponentNameChange
import com.ccdc321.jianwei.model.PackageChange
import com.ccdc321.jianwei.model.PackageComponentDiff
import com.ccdc321.jianwei.model.PackageInfo
import com.ccdc321.jianwei.model.Snapshot
import com.ccdc321.jianwei.model.SnapshotDiff
import com.ccdc321.jianwei.model.SnapshotMeta
import java.io.File

private enum class DiffFilter(val label: String) {
    OVERVIEW("概览"),
    SYSTEM("系统"),
    PARTITION("分区"),
    PACKAGE("应用"),
    PROP("属性"),
    FILE("文件")
}

private enum class CompareMode(val label: String) {
    CURRENT("快照 vs 当前系统"),
    SAVED("两份快照对比")
}

private val OldColor = Color(0xFFC62828)
private val NewColor = Color(0xFF15803D)
private val ModifiedColor = Color(0xFFB8790B)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiffScreen(
    state: UiState,
    onRunDiff: () -> Unit,
    onSwap: () -> Unit,
    onExport: () -> Unit,
    onShare: (File, String) -> Unit,
    onCompareLatest: () -> Unit,
    onCompareCurrent: (String?) -> Unit,
    onSelectOld: (String) -> Unit,
    onSelectNew: (String) -> Unit,
    onSelectBaseline: (String) -> Unit,
    onClear: () -> Unit
) {
    val diff = state.diff
    var filter by remember(diff?.createdAt) { mutableStateOf(DiffFilter.OVERVIEW) }
    var mode by remember {
        mutableStateOf(if (state.newId == LIVE_SNAPSHOT_ID) CompareMode.CURRENT else CompareMode.SAVED)
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        if (diff == null) {
            CompareSetup(
                state = state,
                mode = mode,
                onModeChange = { mode = it },
                onCompareCurrent = onCompareCurrent,
                onCompareLatest = onCompareLatest,
                onSelectOld = onSelectOld,
                onSelectNew = onSelectNew,
                onSelectBaseline = onSelectBaseline
            )
            return@Column
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("对比结果", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                CompareTargetLine("旧版本", diff.oldLabel.ifBlank { shortId(diff.oldId) }, diff.oldCreatedAt, OldColor)
                CompareTargetLine("新版本", diff.newLabel.ifBlank { shortId(diff.newId) }, diff.newCreatedAt, NewColor)

                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(onClick = onRunDiff, enabled = !state.diffBusy) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (diff.newId == LIVE_SNAPSHOT_ID) "重新采集当前系统" else "重新对比")
                    }
                    if (state.newId != LIVE_SNAPSHOT_ID) {
                        OutlinedButton(onClick = onSwap, enabled = !state.diffBusy) {
                            Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("交换新旧")
                        }
                    }
                    TextButton(onClick = onClear) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("返回选择")
                    }
                }

                if (state.diffBusy || state.busy) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (state.progress.isNotBlank()) {
                        Text(state.progress, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SummaryRow(diff)

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DiffFilter.entries.forEach { f ->
                FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(onClick = onExport) {
                Icon(Icons.Filled.IosShare, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("导出报告")
            }
            state.exportFiles.forEach { f ->
                Spacer(Modifier.width(8.dp))
                AssistChip(
                    onClick = {
                        val mime = if (f.extension.equals("html", true)) "text/html" else "application/json"
                        onShare(f, mime)
                    },
                    label = { Text(f.name.take(18) + "…") }
                )
            }
        }

        DiffList(filter, diff, state.oldSnapshot, state.newSnapshot)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompareSetup(
    state: UiState,
    mode: CompareMode,
    onModeChange: (CompareMode) -> Unit,
    onCompareCurrent: (String?) -> Unit,
    onCompareLatest: () -> Unit,
    onSelectOld: (String) -> Unit,
    onSelectNew: (String) -> Unit,
    onSelectBaseline: (String) -> Unit
) {
    val metas = state.metas
    val latestId = metas.firstOrNull()?.id
    var baselineId by remember(state.oldId, latestId) {
        mutableStateOf(
            state.oldId?.takeIf { id -> id != LIVE_SNAPSHOT_ID && metas.any { it.id == id } }
                ?: latestId
        )
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("开始对比", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                if (metas.isEmpty()) "请先在“快照”页保存一份更新前快照。"
                else "选择对比方式；明细中旧值为红色，新值为绿色。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (metas.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    CompareMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = mode == m,
                            onClick = { onModeChange(m) },
                            shape = SegmentedButtonDefaults.itemShape(i, CompareMode.entries.size)
                        ) { Text(m.label) }
                    }
                }

                Spacer(Modifier.height(16.dp))
                if (mode == CompareMode.CURRENT) {
                    Text("基准快照（更新前）", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    SnapshotPicker(
                        metas = metas,
                        selectedId = baselineId,
                        onSelect = {
                            baselineId = it
                            onSelectBaseline(it)
                        }
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { onCompareCurrent(baselineId) },
                        enabled = baselineId != null && !state.busy && !state.diffBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("采集当前系统并对比")
                    }
                    Text(
                        "这里不会自动保存当前状态；需要留档时回到快照页保存。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                } else {
                    Text("旧版本快照", style = MaterialTheme.typography.labelLarge, color = OldColor)
                    Spacer(Modifier.height(6.dp))
                    SnapshotPicker(metas = metas, selectedId = state.oldId, onSelect = onSelectOld)
                    Spacer(Modifier.height(12.dp))
                    Text("新版本快照", style = MaterialTheme.typography.labelLarge, color = NewColor)
                    Spacer(Modifier.height(6.dp))
                    SnapshotPicker(metas = metas, selectedId = state.newId, onSelect = onSelectNew)
                    Spacer(Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = onCompareLatest,
                        enabled = metas.size >= 2 && !state.diffBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("自动选择最近两份") }
                    Text(
                        "选择两份不同快照后会自动开始对比。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                if (state.busy || state.diffBusy) {
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (state.progress.isNotBlank()) {
                        Text(state.progress, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnapshotPicker(
    metas: List<SnapshotMeta>,
    selectedId: String?,
    onSelect: (String) -> Unit
) {
    val selected = metas.firstOrNull { it.id == selectedId }
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected?.let { snapshotOptionText(it) } ?: "请选择快照",
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            metas.forEach { m ->
                DropdownMenuItem(
                    text = { Text(snapshotOptionText(m)) },
                    onClick = {
                        onSelect(m.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

private fun snapshotOptionText(m: SnapshotMeta): String {
    val name = m.label.ifBlank { m.romTag ?: "未命名" }
    val version = m.romTag?.takeIf { it != name }?.let { " · $it" } ?: ""
    return "$name$version · ${formatDateTime(m.createdAt)}"
}

private fun shortId(id: String): String =
    if (id == LIVE_SNAPSHOT_ID) "当前系统" else id.takeLast(8)

@Composable
private fun CompareTargetLine(role: String, label: String, time: Long, color: Color) {
    Text(
        buildString {
            append(role)
            append("：")
            append(label)
            if (time > 0L) append(" · ").append(formatDateTime(time))
        },
        style = MaterialTheme.typography.bodySmall,
        color = color,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun SummaryRow(d: SnapshotDiff) {
    val s = d.summary
    val items = listOf(
        s.deviceFields to "系统",
        (s.propsAdded + s.propsRemoved + s.propsModified) to "属性",
        (s.partitionsAdded + s.partitionsRemoved + s.partitionsSizeChanged) to "分区",
        (s.packagesAdded + s.packagesRemoved + s.packagesUpdated) to "应用",
        (s.filesAdded + s.filesRemoved + s.filesContentModified) to "文件",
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
private fun DiffList(
    filter: DiffFilter,
    d: SnapshotDiff,
    oldSnapshot: Snapshot?,
    newSnapshot: Snapshot?
) {
    var showAllPackages by remember(d.createdAt) { mutableStateOf(false) }
    when (filter) {
        DiffFilter.OVERVIEW -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { HintCard("切换分类查看明细；旧值标红，新值标绿。完整报告可导出 HTML。") }
            if (d.deviceChanges.isNotEmpty()) item { SectionPreview("系统字段", d.deviceChanges.size) }
            if (d.partitionChanges.isNotEmpty()) item { SectionPreview("分区变化", d.partitionChanges.size) }
            if (d.packageChanges.isNotEmpty()) item { SectionPreview("应用变化", d.packageChanges.size) }
            if (d.propChanges.isNotEmpty()) item { SectionPreview("属性变化", d.propChanges.size) }
            if (d.fileChanges.isNotEmpty()) item { SectionPreview("文件变化", d.fileChanges.size) }
        }
        DiffFilter.SYSTEM -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.deviceChanges, key = { "dev-${it.field}" }) { c ->
                ChangeCard(c.field, "修改", ChangeKind.MODIFIED, oldValue = c.oldValue ?: "—", newValue = c.newValue ?: "—")
            }
        }
        DiffFilter.PARTITION -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.partitionChanges, key = { "part-${it.mountPoint}" }) { c ->
                val oldLines = buildList {
                    c.oldUsedKb?.let { add("已用 ${formatKb(it)}") }
                    c.oldTotalKb?.let { add("总容量 ${formatKb(it)}") }
                    if (c.fsTypeChanged && !c.oldFsType.isNullOrBlank()) add("文件系统 ${c.oldFsType}")
                }
                val newLines = buildList {
                    c.newUsedKb?.let { add("已用 ${formatKb(it)}") }
                    c.newTotalKb?.let { add("总容量 ${formatKb(it)}") }
                    if (c.fsTypeChanged && !c.newFsType.isNullOrBlank()) add("文件系统 ${c.newFsType}")
                }
                ChangeCard(c.mountPoint, kindLabel(c.kind), c.kind, oldLines = oldLines, newLines = newLines)
            }
        }
        DiffFilter.PACKAGE -> {
            val canShowAll = oldSnapshot != null && newSnapshot != null
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !showAllPackages,
                        onClick = { showAllPackages = false },
                        label = { Text("仅变化 ${d.packageChanges.size}") }
                    )
                    FilterChip(
                        selected = showAllPackages,
                        onClick = { if (canShowAll) showAllPackages = true },
                        enabled = canShowAll,
                        label = { Text(if (canShowAll) "显示全部" else "全部需本机快照") }
                    )
                }
                if (!showAllPackages || !canShowAll) {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(d.packageChanges, key = { "pkg-${it.packageName}" }) { PackageChangeCard(it) }
                    }
                } else if (oldSnapshot != null && newSnapshot != null) {
                    val changed = d.packageChanges.associateBy { it.packageName }
                    val oldMap = oldSnapshot.packages.associateBy { it.packageName }
                    val newMap = newSnapshot.packages.associateBy { it.packageName }
                    val allNames = (oldMap.keys + newMap.keys).sortedWith(
                        compareBy { name ->
                            val p = newMap[name] ?: oldMap[name]
                            (p?.label ?: name).lowercase()
                        }
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(allNames, key = { "all-pkg-$it" }) { name ->
                            val change = changed[name]
                            if (change != null) {
                                PackageChangeCard(change)
                            } else {
                                UnchangedPackageCard(newMap[name] ?: oldMap[name]!!)
                            }
                        }
                    }
                }
            }
        }
        DiffFilter.PROP -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.propChanges, key = { "prop-${it.source}-${it.key}" }) { c ->
                val old = if (c.kind == ChangeKind.ADDED) null else c.oldValue ?: "—"
                val new = if (c.kind == ChangeKind.REMOVED) null else c.newValue ?: "—"
                ChangeCard(
                    title = c.key,
                    subtitle = "[${c.source}]",
                    tag = kindLabel(c.kind),
                    kind = c.kind,
                    oldValue = old,
                    newValue = new,
                    mono = true
                )
            }
        }
        DiffFilter.FILE -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(d.fileChanges, key = { "file-${it.path}" }) { c ->
                val oldLines = buildList {
                    c.oldSize?.let { add("大小 $it B") }
                    if (c.modeChanged && c.oldMode != null) add("权限 ${c.oldMode}")
                    if (c.contextChanged && c.oldContext != null) add("SELinux ${c.oldContext}")
                }
                val newLines = buildList {
                    c.newSize?.let { add("大小 $it B") }
                    if (c.modeChanged && c.newMode != null) add("权限 ${c.newMode}")
                    if (c.contextChanged && c.newContext != null) add("SELinux ${c.newContext}")
                }
                ChangeCard(
                    title = c.path,
                    tag = if (c.timestampOnly) "仅时间戳" else kindLabel(c.kind),
                    kind = if (c.timestampOnly) ChangeKind.MODIFIED else c.kind,
                    oldLines = oldLines,
                    newLines = newLines,
                    footer = if (c.timestampOnly) "只有修改时间变化，大小/权限/SELinux 未变。" else null,
                    mono = true
                )
            }
        }
    }
}

@Composable
private fun PackageChangeCard(c: PackageChange) {
    var expanded by remember(
        c.packageName,
        c.oldVersionCode,
        c.newVersionCode,
        c.componentDiff?.totalChanged
    ) { mutableStateOf(false) }
    var helpTopic by remember { mutableStateOf<String?>(null) }
    val componentCount = c.componentDiff?.totalChanged ?: 0

    Card(
        Modifier.fillMaxWidth().clickable {
            if (componentCount > 0) expanded = !expanded
        }
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(c.packageName, c.displayLabel, Modifier.size(42.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.displayLabel ?: c.packageName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        c.packageName,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    when (c.kind) {
                        ChangeKind.ADDED -> NewValueText("新增 ${c.newVersionName ?: c.newVersionCode ?: ""}")
                        ChangeKind.REMOVED -> OldValueText("移除 ${c.oldVersionName ?: c.oldVersionCode ?: ""}")
                        ChangeKind.MODIFIED -> {
                            OldValueText(c.oldVersionName ?: c.oldVersionCode?.toString() ?: "—")
                            NewValueText(c.newVersionName ?: c.newVersionCode?.toString() ?: "—")
                        }
                    }
                    if (componentCount > 0) {
                        Text(
                            if (expanded) "收起组件/库变化" else "组件或库变化 $componentCount 项 · 点击展开",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(kindLabel(c.kind), color = kindColor(c.kind), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            }

            if (expanded && c.componentDiff != null) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                ComponentDiffSection("Activity 页面", c.componentDiff.activities) { helpTopic = "activity" }
                ComponentDiffSection("Service 服务", c.componentDiff.services) { helpTopic = "service" }
                ComponentDiffSection("Receiver 广播", c.componentDiff.receivers) { helpTopic = "receiver" }
                ComponentDiffSection("Provider 数据共享", c.componentDiff.providers) { helpTopic = "provider" }
                ComponentDiffSection("Native 库 (.so)", c.componentDiff.nativeLibs) { helpTopic = "native" }
                ComponentDiffSection("权限", c.componentDiff.permissions) { helpTopic = "permission" }
            }
        }
    }

    helpTopic?.let { topic ->
        ComponentHelpDialog(topic, c.packageName) { helpTopic = null }
    }
}

@Composable
private fun ComponentDiffSection(
    title: String,
    change: ComponentNameChange?,
    onHelp: () -> Unit
) {
    if (change == null || change.changedCount == 0) return
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text(
                "?",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.clickable(onClick = onHelp)
            )
            Spacer(Modifier.weight(1f))
            Text(
                "+${change.added.size} / -${change.removed.size}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        change.added.take(8).forEach { NewValueText("+ $it") }
        if (change.added.size > 8) {
            Text("还有 ${change.added.size - 8} 项新增…", style = MaterialTheme.typography.labelSmall)
        }
        change.removed.take(8).forEach { OldValueText("- $it") }
        if (change.removed.size > 8) {
            Text("还有 ${change.removed.size - 8} 项删除…", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ComponentHelpDialog(topic: String, packageName: String, onDismiss: () -> Unit) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val title = when (topic) {
        "activity" -> "Activity 是什么？"
        "service" -> "Service 是什么？"
        "receiver" -> "BroadcastReceiver 是什么？"
        "provider" -> "ContentProvider 是什么？"
        "native" -> "Native 库是什么？"
        else -> "权限是什么？"
    }
    val body = when (topic) {
        "activity" -> "Activity 是应用里的一个用户界面页面。新增/删除通常对应功能页面、弹窗或第三方 SDK 页面变化。"
        "service" -> "Service 是可在后台运行的组件，常用于播放、下载、推送、定位或长连接。"
        "receiver" -> "广播接收器用于响应系统或其他应用发出的事件，例如开机完成、网络变化。"
        "provider" -> "ContentProvider 用于向系统或其他应用共享结构化数据，也可能是 SDK 的初始化/文件共享组件。"
        "native" -> "Native 库通常是 C/C++ 编译出的 .so 文件，可能属于音视频、加密、游戏引擎、AI 或性能 SDK。"
        else -> "权限是应用访问系统能力或用户数据的声明；新增敏感权限时应结合应用功能判断是否合理。"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(body, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    "可联网搜索包名与组件名，确认它属于应用自身还是第三方 SDK。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val query = java.net.URLEncoder.encode("$packageName $topic Android", "UTF-8")
                uriHandler.openUri("https://www.bing.com/search?q=$query")
            }) { Text("联网查询") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("知道了") } }
    )
}

@Composable
private fun UnchangedPackageCard(p: PackageInfo) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(p.packageName, p.label, Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.label ?: p.packageName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    p.packageName,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Text("未变", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun OldValueText(text: String) {
    Text("旧  $text", color = OldColor, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun NewValueText(text: String) {
    Text("新  $text", color = NewColor, style = MaterialTheme.typography.bodySmall)
}

private fun kindLabel(k: ChangeKind) = when (k) {
    ChangeKind.ADDED -> "新增"
    ChangeKind.REMOVED -> "删除"
    ChangeKind.MODIFIED -> "修改"
}

private fun kindColor(k: ChangeKind) = when (k) {
    ChangeKind.ADDED -> NewColor
    ChangeKind.REMOVED -> OldColor
    ChangeKind.MODIFIED -> ModifiedColor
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
    tag: String,
    kind: ChangeKind,
    subtitle: String? = null,
    oldValue: String? = null,
    newValue: String? = null,
    oldLines: List<String> = emptyList(),
    newLines: List<String> = emptyList(),
    footer: String? = null,
    mono: Boolean = false
) {
    val old = oldLines.ifEmpty { listOfNotNull(oldValue) }
    val new = newLines.ifEmpty { listOfNotNull(newValue) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tag, color = kindColor(kind), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    style = if (mono) MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    else MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            old.forEach { OldValueText(it) }
            new.forEach { NewValueText(it) }
            if (!footer.isNullOrBlank()) {
                Text(footer, style = MaterialTheme.typography.labelSmall, color = ModifiedColor)
            }
        }
    }
}

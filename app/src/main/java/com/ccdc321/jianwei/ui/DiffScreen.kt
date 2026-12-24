package com.ccdc321.jianwei.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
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
import com.ccdc321.jianwei.diff.PropertyInsights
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    var filter by remember(diff?.createdAt) { mutableStateOf(initialFilter(diff)) }
    var showRuntimeProps by remember(diff?.createdAt) { mutableStateOf(false) }
    var propQuery by remember(diff?.createdAt) { mutableStateOf("") }
    var mode by remember {
        mutableStateOf(if (state.newId == LIVE_SNAPSHOT_ID) CompareMode.CURRENT else CompareMode.SAVED)
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        if (diff == null) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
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
            }
            return@Column
        }

        val runtimePropCount = diff.propChanges.count { PropertyInsights.isRuntimeCounter(it.key) }
        val visiblePropCount = if (showRuntimeProps) {
            diff.propChanges.size
        } else {
            diff.propChanges.size - runtimePropCount
        }

        val configuration = LocalConfiguration.current
        val wideLayout = configuration.screenWidthDp >= 720
        val headerScrollState = rememberScrollState()

        val headerCard: @Composable () -> Unit = {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("对比结果", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    CompareHeaderPair(
                        oldLabel = SnapshotLabels.compareTitle(diff.oldId, state.oldSnapshot, diff.oldLabel),
                        oldTime = diff.oldCreatedAt,
                        newLabel = SnapshotLabels.compareTitle(diff.newId, state.newSnapshot, diff.newLabel),
                        newTime = diff.newCreatedAt
                    )

                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = onRunDiff,
                            enabled = !state.diffBusy,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.newId == LIVE_SNAPSHOT_ID) "重新采集" else "重新对比")
                        }
                        if (state.newId != LIVE_SNAPSHOT_ID) {
                            Spacer(Modifier.width(8.dp))
                            FilledTonalIconButton(onClick = onSwap, enabled = !state.diffBusy) {
                                Icon(Icons.Filled.SwapHoriz, contentDescription = "交换新旧")
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalIconButton(onClick = onExport) {
                            Icon(Icons.Filled.IosShare, contentDescription = "导出报告")
                        }
                    }
                    TextButton(onClick = onClear, contentPadding = PaddingValues(vertical = 4.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("选择其他快照")
                    }

                    state.exportFiles.forEach { f ->
                        AssistChip(
                            onClick = {
                                val mime = if (f.extension.equals("html", true)) "text/html" else "application/json"
                                onShare(f, mime)
                            },
                            label = { Text(f.name.take(24) + "…") },
                            modifier = Modifier.padding(top = 4.dp)
                        )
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
        }

        val filterChips: @Composable () -> Unit = {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DiffFilter.entries.forEach { f ->
                    val count = filterCount(
                        filter = f,
                        d = diff,
                        visiblePropCount = visiblePropCount
                    )
                    FilterChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = { Text(if (count == null) f.label else "${f.label} $count") }
                    )
                }
            }
        }

        val resultList: @Composable (header: (@Composable () -> Unit)?) -> Unit = { header ->
            DiffList(
                filter = filter,
                d = diff,
                oldSnapshot = state.oldSnapshot,
                newSnapshot = state.newSnapshot,
                showRuntimeProps = showRuntimeProps,
                onShowRuntimePropsChange = { showRuntimeProps = it },
                propQuery = propQuery,
                onPropQueryChange = { propQuery = it },
                runtimePropCount = runtimePropCount,
                onSelectFilter = { filter = it },
                header = header
            )
        }

        if (wideLayout) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .width(370.dp)
                        .fillMaxHeight()
                        .verticalScroll(headerScrollState)
                ) {
                    headerCard()
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    filterChips()
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        resultList(null)
                    }
                }
            }
        } else {
            // 窄屏/内屏单列：顶部“对比结果”卡片作为列表第一项随列表上滑收起，
            // 分类 chips 固定在顶部；否则卡片常驻会把应用列表挤到不足 1/3 屏。
            filterChips()
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                resultList(headerCard)
            }
        }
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
    val name = SnapshotLabels.title(m)
    val version = SnapshotLabels.shortTag(m)?.takeIf { it != name }?.let { " · $it" } ?: ""
    return "$name$version · ${formatDateTime(m.createdAt)}"
}

@Composable
private fun CompareHeaderPair(
    oldLabel: String,
    oldTime: Long,
    newLabel: String,
    newTime: Long
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CompareHeaderSide(
            role = "旧版本",
            label = oldLabel,
            time = oldTime,
            color = OldColor,
            modifier = Modifier.weight(1f)
        )
        Text(
            "→",
            modifier = Modifier.padding(horizontal = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold
        )
        CompareHeaderSide(
            role = "新版本",
            label = newLabel,
            time = newTime,
            color = NewColor,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CompareHeaderSide(
    role: String,
    label: String,
    time: Long,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .background(color.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(role, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 2)
        if (time > 0L) {
            Text(
                formatDateTime(time),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private fun initialFilter(d: SnapshotDiff?): DiffFilter {
    if (d == null) return DiffFilter.OVERVIEW
    val hasMeaningfulPropChange = d.propChanges.any {
        !PropertyInsights.isRuntimeCounter(it.key)
    }
    return when {
        d.packageChanges.isNotEmpty() -> DiffFilter.PACKAGE
        hasMeaningfulPropChange -> DiffFilter.PROP
        d.partitionChanges.isNotEmpty() -> DiffFilter.PARTITION
        d.fileChanges.isNotEmpty() -> DiffFilter.FILE
        d.deviceChanges.isNotEmpty() -> DiffFilter.SYSTEM
        else -> DiffFilter.OVERVIEW
    }
}

private fun filterCount(
    filter: DiffFilter,
    d: SnapshotDiff,
    visiblePropCount: Int
): Int? = when (filter) {
    DiffFilter.OVERVIEW -> null
    DiffFilter.SYSTEM -> d.deviceChanges.size
    DiffFilter.PARTITION -> d.partitionChanges.size
    DiffFilter.PACKAGE -> d.packageChanges.size
    DiffFilter.PROP -> visiblePropCount
    DiffFilter.FILE -> d.fileChanges.size
}

private fun LazyListScope.diffHeader(header: (@Composable () -> Unit)?) {
    if (header != null) {
        item(key = "diff-header") {
            header()
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun DiffList(
    filter: DiffFilter,
    d: SnapshotDiff,
    oldSnapshot: Snapshot?,
    newSnapshot: Snapshot?,
    showRuntimeProps: Boolean,
    onShowRuntimePropsChange: (Boolean) -> Unit,
    propQuery: String,
    onPropQueryChange: (String) -> Unit,
    runtimePropCount: Int,
    onSelectFilter: (DiffFilter) -> Unit,
    header: (@Composable () -> Unit)? = null
) {
    var showAllPackages by remember(d.createdAt) { mutableStateOf(false) }
    var packageQuery by remember(d.createdAt) { mutableStateOf("") }
    val importantPropCount = d.propChanges.size - runtimePropCount
    when (filter) {
        DiffFilter.OVERVIEW -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            diffHeader(header)
            item { HintCard("每行按“旧版本 → 新版本”对照；点击上方分类可筛选明细，完整报告可导出 HTML。") }
            if (d.packageChanges.isNotEmpty()) item { SectionPreview("应用变化", d.packageChanges.size) { onSelectFilter(DiffFilter.PACKAGE) } }
            if (importantPropCount > 0) item { SectionPreview("属性重点变化", importantPropCount) { onSelectFilter(DiffFilter.PROP) } }
            if (d.partitionChanges.isNotEmpty()) item { SectionPreview("分区变化", d.partitionChanges.size) { onSelectFilter(DiffFilter.PARTITION) } }
            if (d.fileChanges.isNotEmpty()) item { SectionPreview("文件变化", d.fileChanges.size) { onSelectFilter(DiffFilter.FILE) } }
            if (d.deviceChanges.isNotEmpty()) item { SectionPreview("系统字段", d.deviceChanges.size) { onSelectFilter(DiffFilter.SYSTEM) } }
            if (runtimePropCount > 0) {
                item {
                    HintCard(
                        "另有 $runtimePropCount 条 cache_key 运行时缓存计数，已默认折叠；" +
                            "进入“属性”分类并打开“包含运行时缓存”可查看，导出的 JSON/HTML 仍保留全量。"
                    )
                }
            }
            if (listOf(
                    d.deviceChanges.size,
                    d.partitionChanges.size,
                    d.packageChanges.size,
                    importantPropCount,
                    d.fileChanges.size
                ).sum() == 0
            ) {
                item {
                    HintCard(
                        if (runtimePropCount > 0) {
                            "没有发现配置、应用、分区或文件的实质变化；当前仅检测到 $runtimePropCount 条运行时缓存计数变化。"
                        } else {
                            "没有发现可展示的差异。"
                        }
                    )
                }
            }
        }
        DiffFilter.SYSTEM -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            diffHeader(header)
            if (d.deviceChanges.isEmpty()) item { HintCard("系统版本字段没有差异。") }
            items(d.deviceChanges, key = { "dev-${it.field}" }) { c ->
                ChangeCard(c.field, "修改", ChangeKind.MODIFIED, oldValue = c.oldValue ?: "—", newValue = c.newValue ?: "—")
            }
        }
        DiffFilter.PARTITION -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            diffHeader(header)
            if (d.partitionChanges.isEmpty()) item { HintCard("分区容量、文件系统或挂载状态没有差异。") }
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
            val query = packageQuery.trim()
            val filteredChanges = d.packageChanges.filter { c ->
                query.isBlank() ||
                    c.packageName.contains(query, ignoreCase = true) ||
                    c.displayLabel?.contains(query, ignoreCase = true) == true ||
                    c.oldVersionName?.contains(query, ignoreCase = true) == true ||
                    c.newVersionName?.contains(query, ignoreCase = true) == true
            }
            val oldMap = oldSnapshot?.packages?.associateBy { it.packageName }.orEmpty()
            val newMap = newSnapshot?.packages?.associateBy { it.packageName }.orEmpty()
            val changedMap = d.packageChanges.associateBy { it.packageName }
            val allNames = (oldMap.keys + newMap.keys).sortedWith(
                compareBy { name ->
                    val p = newMap[name] ?: oldMap[name]
                    (p?.label ?: name).lowercase()
                }
            ).filter { name ->
                if (query.isBlank()) true else {
                    val p = newMap[name] ?: oldMap[name]
                    name.contains(query, ignoreCase = true) ||
                        p?.label?.contains(query, ignoreCase = true) == true ||
                        p?.versionName?.contains(query, ignoreCase = true) == true
                }
            }
            Column(Modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = packageQuery,
                    onValueChange = { packageQuery = it },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    placeholder = { Text("搜索应用名 / 包名 / 版本") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (packageQuery.isNotBlank()) {
                            TextButton(onClick = { packageQuery = "" }) { Text("清空") }
                        }
                    },
                    singleLine = true
                )
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !showAllPackages,
                        onClick = { showAllPackages = false },
                        label = {
                            Text(
                                if (query.isBlank()) "仅变化 ${d.packageChanges.size}"
                                else "仅变化 ${filteredChanges.size}/${d.packageChanges.size}"
                            )
                        }
                    )
                    FilterChip(
                        selected = showAllPackages,
                        onClick = { if (canShowAll) showAllPackages = true },
                        enabled = canShowAll,
                        label = { Text(if (canShowAll) "显示全部" else "全部需本机快照") }
                    )
                }
                if (!showAllPackages || !canShowAll) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        diffHeader(header)
                        if (filteredChanges.isEmpty()) {
                            item {
                                HintCard(
                                    when {
                                        query.isNotBlank() && d.packageChanges.isNotEmpty() ->
                                            "没有匹配“$query”的变化应用。"
                                        else -> "应用版本、组件、权限和 Native 库没有检测到差异。"
                                    }
                                )
                            }
                        }
                        items(filteredChanges, key = { "pkg-${it.packageName}" }) { PackageChangeCard(it) }
                    }
                } else if (oldSnapshot != null && newSnapshot != null) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        diffHeader(header)
                        if (allNames.isEmpty()) {
                            item {
                                HintCard(
                                    if (query.isNotBlank()) "没有匹配“$query”的应用。"
                                    else "没有可显示的应用。"
                                )
                            }
                        }
                        items(allNames, key = { "all-pkg-$it" }) { name ->
                            val change = changedMap[name]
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
        DiffFilter.PROP -> {
            val query = propQuery.trim()
            val filteredProps = d.propChanges.asSequence()
                .filter { showRuntimeProps || !PropertyInsights.isRuntimeCounter(it.key) }
                .filter { c ->
                    query.isBlank() ||
                        c.key.contains(query, ignoreCase = true) ||
                        c.source.contains(query, ignoreCase = true) ||
                        (c.oldValue?.contains(query, ignoreCase = true) == true) ||
                        (c.newValue?.contains(query, ignoreCase = true) == true)
                }
                .toList()

            Column(Modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = propQuery,
                    onValueChange = onPropQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索属性名、值或来源") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showRuntimeProps,
                        onClick = { onShowRuntimePropsChange(false) },
                        label = { Text("重点变化 $importantPropCount") }
                    )
                    FilterChip(
                        selected = showRuntimeProps,
                        onClick = { onShowRuntimePropsChange(true) },
                        label = { Text("全部含缓存 $runtimePropCount") }
                    )
                }
                if (!showRuntimeProps && query.isBlank() && runtimePropCount > 0) {
                    Text(
                        "已隐藏 $runtimePropCount 条 cache_key 服务缓存计数；这些值会随运行状态变化，不代表 ROM 配置。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    diffHeader(header)
                    items(filteredProps, key = { "prop-${it.source}-${it.key}" }) { c ->
                        val old = if (c.kind == ChangeKind.ADDED) null else c.oldValue ?: "—"
                        val new = if (c.kind == ChangeKind.REMOVED) null else c.newValue ?: "—"
                        ChangeCard(
                            title = c.key,
                            subtitle = buildString {
                                append("[${c.source}]")
                                if (PropertyInsights.isRuntimeCounter(c.key)) {
                                    append(" · 运行时缓存计数")
                                }
                            },
                            tag = kindLabel(c.kind),
                            kind = c.kind,
                            oldValue = old,
                            newValue = new,
                            mono = true
                        )
                    }
                    if (filteredProps.isEmpty()) {
                        item {
                            HintCard(
                                when {
                                    query.isNotBlank() -> "没有匹配“$query”的属性；可清空搜索或打开运行时缓存。"
                                    !showRuntimeProps && runtimePropCount == d.propChanges.size ->
                                        "当前只有运行时缓存计数变化，已默认折叠；需要核对时可打开“全部含缓存”。"
                                    else -> "没有可显示的属性变化。"
                                }
                            )
                        }
                    }
                }
            }
        }
        DiffFilter.FILE -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            diffHeader(header)
            if (d.fileChanges.isEmpty()) item { HintCard("本次没有采集到文件变化；文件扫描需在快照采集时启用对应目录。") }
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
                    if (!c.displayLabel.isNullOrBlank() && c.displayLabel != c.packageName) {
                        Text(
                            c.packageName,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    when (c.kind) {
                        ChangeKind.ADDED -> DiffSingleValue("新增版本", c.newVersionName ?: c.newVersionCode?.toString() ?: "—", NewColor)
                        ChangeKind.REMOVED -> DiffSingleValue("移除版本", c.oldVersionName ?: c.oldVersionCode?.toString() ?: "—", OldColor)
                        ChangeKind.MODIFIED -> DiffPair(
                            oldValue = c.oldVersionName ?: c.oldVersionCode?.toString() ?: "—",
                            newValue = c.newVersionName ?: c.newVersionCode?.toString() ?: "—",
                            compact = true
                        )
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
                if (!p.label.isNullOrBlank() && p.label != p.packageName) {
                    Text(
                        p.packageName,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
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

@Composable
private fun DiffPair(
    oldValue: String,
    newValue: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    compact: Boolean = false
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        DiffValueBox(
            label = "旧",
            value = oldValue,
            color = OldColor,
            mono = mono,
            compact = compact,
            modifier = Modifier.weight(1f)
        )
        Text(
            "→",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelMedium
        )
        DiffValueBox(
            label = "新",
            value = newValue,
            color = NewColor,
            mono = mono,
            compact = compact,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DiffSingleValue(label: String, value: String, color: Color) {
    DiffValueBox(
        label = label,
        value = value,
        color = color,
        mono = false,
        compact = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun DiffValueBox(
    label: String,
    value: String,
    color: Color,
    mono: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    var expanded by remember(value) { mutableStateOf(false) }
    Column(
        modifier
            .background(color.copy(alpha = 0.07f), RoundedCornerShape(9.dp))
            .padding(horizontal = 9.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            value,
            color = color,
            style = if (compact) {
                MaterialTheme.typography.labelMedium
            } else {
                MaterialTheme.typography.bodySmall
            }.let {
                if (mono) it.copy(fontFamily = FontFamily.Monospace) else it
            },
            maxLines = if (expanded) Int.MAX_VALUE else if (compact) 2 else 4,
            modifier = Modifier.clickable { expanded = !expanded }
        )
    }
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
private fun SectionPreview(title: String, count: Int, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("$count 条 · 查看", color = MaterialTheme.colorScheme.primary)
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
            Spacer(Modifier.height(8.dp))
            DiffPair(
                oldValue = old.joinToString("\n").ifBlank { if (kind == ChangeKind.ADDED) "无" else "—" },
                newValue = new.joinToString("\n").ifBlank { if (kind == ChangeKind.REMOVED) "无" else "—" },
                mono = mono
            )
            if (!footer.isNullOrBlank()) {
                Text(footer, style = MaterialTheme.typography.labelSmall, color = ModifiedColor)
            }
        }
    }
}

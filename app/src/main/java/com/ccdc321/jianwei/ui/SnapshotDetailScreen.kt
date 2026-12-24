package com.ccdc321.jianwei.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ccdc321.jianwei.collect.FileClassifier
import com.ccdc321.jianwei.model.AppPathSize
import com.ccdc321.jianwei.model.PackageInfo
import com.ccdc321.jianwei.model.Snapshot

private enum class DetailTab(val title: String) {
    Overview("概览"),
    Props("属性"),
    Apps("应用"),
    Parts("分区"),
    Files("文件")
}

private const val LIST_LIMIT = 500

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SnapshotDetailScreen(
    snapshot: Snapshot,
    onBack: () -> Unit,
    onExport: (String) -> Unit,
    onDelete: (String) -> Unit,
    probingPackage: String? = null,
    pathSizes: Map<String, List<AppPathSize>> = emptyMap(),
    onProbePaths: (String, List<String>, Boolean) -> Unit = { _, _, _ -> }
) {
    var tab by remember { mutableStateOf(DetailTab.Overview) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(SnapshotLabels.title(snapshot), maxLines = 1)
                        Text(
                            buildString {
                                SnapshotLabels.shortTag(snapshot)
                                    ?.takeIf { it != SnapshotLabels.title(snapshot) }
                                    ?.let { append(it).append(" · ") }
                                append(formatDateTime(snapshot.createdAt))
                            },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { onExport(snapshot.id) }) {
                        Icon(Icons.Filled.IosShare, contentDescription = "导出 JSON")
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "删除")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = tab.ordinal) {
                DetailTab.entries.forEach { t ->
                    Tab(
                        selected = tab == t,
                        onClick = { tab = t },
                        text = { Text(t.title) }
                    )
                }
            }
            when (tab) {
                DetailTab.Overview -> OverviewTab(snapshot)
                DetailTab.Props -> PropsTab(snapshot)
                DetailTab.Apps -> AppsTab(
                    snapshot = snapshot,
                    probingPackage = probingPackage,
                    pathSizes = pathSizes,
                    onProbePaths = onProbePaths
                )
                DetailTab.Parts -> PartsTab(snapshot)
                DetailTab.Files -> FilesTab(snapshot)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除快照？") },
            text = { Text("将删除「${SnapshotLabels.title(snapshot)}」的本地存档，此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(snapshot.id)
                    onBack()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun OverviewTab(s: Snapshot) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("快照信息", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    InfoRow("备注", s.note.ifBlank { null })
                    InfoRow("采集时间", formatFullTime(s.createdAt))
                    InfoRow(
                        "统计",
                        "应用 ${s.packages.size} · 属性 ${s.props.size} · 分区 ${s.partitions.size}" +
                            if (s.files.isNotEmpty()) " · 文件 ${s.files.size}" else ""
                    )
                    InfoRow("Root 采集", if (s.rootAvailable) "已使用 su" else "未使用 Root")
                    if (s.packagesFromRootShell) {
                        InfoRow("应用来源", "PackageManager 名称优先，Root shell 补全缺失包")
                    }
                }
            }
        }

        if (s.warnings.isNotEmpty()) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("采集提示", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        s.warnings.forEach { w ->
                            Text(
                                "· $w",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }

        val custom = s.device.custIncremental ?: s.device.modVersion
        if (!custom.isNullOrBlank()) {
            item {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("ROM 定制版本", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            custom,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val mi = listOfNotNull(
                            s.device.hyperOsVersion?.takeIf { it.isNotBlank() },
                            s.device.miuiVersionName?.takeIf { it.isNotBlank() }
                        ).joinToString(" · ")
                        if (mi.isNotBlank()) {
                            Text(mi, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("系统信息", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    val d = s.device
                    InfoRow("品牌 / 厂商", "${d.brand} ${d.manufacturer}".trim())
                    InfoRow("型号", d.model)
                    InfoRow("市场名称", d.marketName)
                    InfoRow("设备代号", d.device)
                    InfoRow("Android 版本", d.androidRelease)
                    InfoRow("SDK", d.sdkInt.takeIf { it > 0 }?.toString())
                    InfoRow("安全补丁", d.securityPatch)
                    InfoRow("构建号 ID", d.buildId)
                    InfoRow("展示版本号", d.displayId)
                    InfoRow("增量版本", d.incremental)
                    InfoRow("Fingerprint", d.fingerprint)
                    InfoRow("内核版本", d.kernelVersion, highlight = true)
                    InfoRow("内核完整信息", d.kernelFull)
                    InfoRow("基带版本", d.radioVersion)
                    InfoRow("Bootloader", d.bootloader)
                    InfoRow("硬件平台", d.hardware)
                    InfoRow("SoC", d.socModel)
                    InfoRow("ABI", d.supportedAbis.joinToString(", "))
                    InfoRow("构建类型 / 标签", listOfNotNull(d.buildType, d.tags).joinToString(" / "))
                    InfoRow("构建时间", formatFullTime(d.buildTimeMs))
                }
            }
        }

        if (s.device.buildPartitions.isNotEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("分区构建指纹", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        s.device.buildPartitions.forEach { p ->
                            Column(Modifier.padding(vertical = 6.dp)) {
                                Text(p.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    p.fingerprint ?: "—",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true
    )
}

@Composable
private fun PropsTab(s: Snapshot) {
    val sources = remember(s) {
        listOf("all" to "运行时 getprop") +
            s.partitionProps.keys.sorted().map { it to it }
    }
    var source by remember(s) { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }

    val entries = remember(s, source, query) {
        val base: List<Pair<String, String>> = when (source) {
            "all" -> s.props.entries.map { it.key to it.value }
            else -> s.partitionProps[source].orEmpty().entries.map { it.key to it.value }
        }
        val q = query.trim().lowercase()
        base.filter { q.isBlank() || it.first.lowercase().contains(q) || it.second.lowercase().contains(q) }
            .sortedBy { it.first }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SearchField(query, { query = it }, "搜索属性名或值，如 incremental / CoCo")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            sources.forEach { (key, label) ->
                FilterChip(selected = source == key, onClick = { source = key }, label = { Text(label) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "匹配 ${entries.size} 项" + if (entries.size > LIST_LIMIT) "，仅显示前 $LIST_LIMIT，请细化搜索" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(entries.take(LIST_LIMIT), key = { "${it.first}" }) { (k, v) ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Text(
                            k,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            v.ifBlank { " " },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

private enum class AppSort(val label: String) {
    Name("名称"),
    Size("占用"),
    Update("更新时间"),
    Install("安装时间")
}

@Composable
private fun AppsTab(
    snapshot: Snapshot,
    probingPackage: String?,
    pathSizes: Map<String, List<AppPathSize>>,
    onProbePaths: (String, List<String>, Boolean) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(AppSort.Update) }
    var ascending by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<PackageInfo?>(null) }

    val apps = remember(snapshot, query, sort, ascending) {
        val q = query.trim().lowercase()
        val filtered = snapshot.packages.filter {
            q.isBlank() || it.packageName.lowercase().contains(q) ||
                it.label?.lowercase()?.contains(q) == true ||
                it.versionName?.lowercase()?.contains(q) == true
        }
        val sorted = when (sort) {
            AppSort.Name -> filtered.sortedBy { (it.label ?: it.packageName).lowercase() }
            AppSort.Size -> filtered.sortedBy { it.totalBytes ?: -1L }
            AppSort.Update -> filtered.sortedBy { it.lastUpdateTime }
            AppSort.Install -> filtered.sortedBy { it.firstInstallTime }
        }
        if (ascending) sorted else sorted.reversed()
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SearchField(query, { query = it }, "搜索应用名 / 包名 / 版本")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppSort.entries.forEach { mode ->
                val isSelected = sort == mode
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (isSelected) {
                            ascending = !ascending
                        } else {
                            sort = mode
                            // 名称默认 A→Z；数值/时间默认新→旧、大→小。
                            ascending = mode == AppSort.Name
                        }
                    },
                    label = {
                        Text(buildString {
                            append(mode.label)
                            if (isSelected) append(if (ascending) " ↑" else " ↓")
                        })
                    }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "共 ${snapshot.packages.size} 个，匹配 ${apps.size} 个" +
                if (apps.size > LIST_LIMIT) "，仅显示前 $LIST_LIMIT" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(apps.take(LIST_LIMIT), key = { it.packageName }) { p ->
                Card(
                    Modifier.fillMaxWidth().clickable { selected = p }
                ) {
                    Row(
                        Modifier.padding(10.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(p.packageName, p.label)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                p.label ?: p.packageName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            if (!p.label.isNullOrBlank() && p.label != p.packageName) {
                                Text(
                                    p.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Text(
                                listOfNotNull(
                                    p.versionName,
                                    p.versionCode.takeIf { c -> c > 0 }?.let { "($it)" },
                                    if (p.isSystem) "系统" else null,
                                    p.totalBytes?.let { formatBytes(it) }
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    selected?.let { p ->
        AppDetailDialog(
            pkg = p,
            rootAvailable = snapshot.rootAvailable,
            probing = probingPackage == p.packageName,
            paths = pathSizes[p.packageName],
            onProbe = { onProbePaths(p.packageName, p.sourceDirs, snapshot.rootAvailable) },
            onDismiss = { selected = null }
        )
    }
}

@Composable
private fun AppDetailDialog(
    pkg: PackageInfo,
    rootAvailable: Boolean,
    probing: Boolean,
    paths: List<AppPathSize>?,
    onProbe: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(pkg.packageName, pkg.label, Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(pkg.label ?: pkg.packageName, fontWeight = FontWeight.Bold)
                        if (!pkg.label.isNullOrBlank() && pkg.label != pkg.packageName) {
                            Text(
                                pkg.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                InfoRow("版本", listOfNotNull(pkg.versionName, pkg.versionCode.takeIf { it > 0 }?.let { "($it)" }).joinToString(" "))
                InfoRow("首次安装", formatFullTime(pkg.firstInstallTime))
                InfoRow("最后更新", formatFullTime(pkg.lastUpdateTime))
                InfoRow("APK 占用", formatBytes(pkg.apkBytes))
                InfoRow("数据占用", formatBytes(pkg.dataBytes))
                InfoRow("缓存占用", formatBytes(pkg.cacheBytes))
                pkg.components?.let { c ->
                    Spacer(Modifier.height(8.dp))
                    Text("组件与库", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "页面 ${c.activities.size} · 服务 ${c.services.size} · 广播 ${c.receivers.size}\n" +
                            "Provider ${c.providers.size} · Native ${c.nativeLibs.size} · 权限 ${c.permissions.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text("存储路径", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))

                val displayPaths = paths ?: pkg.sourceDirs.map {
                    AppPathSize(path = it, category = "APK / Split", bytes = pkg.apkBytes)
                }
                Column(
                    Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (displayPaths.isEmpty()) {
                        Text(
                            "暂无路径信息，可点下方按钮通过 Root 实时统计。",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    displayPaths.forEach { item ->
                        Column(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    item.category,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    when {
                                        item.bytes != null -> formatBytes(item.bytes)
                                        item.exists == false -> "不存在"
                                        else -> "未统计"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                item.path,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            item.error?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                        HorizontalDivider()
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onProbe, enabled = !probing) {
                        Text(if (probing) "统计中…" else "Root 实时统计全部路径")
                    }
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                if (!rootAvailable) {
                    Text(
                        "当前快照未使用 Root；/data/data 与 Android/data 等私有路径可能无法统计。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PartsTab(s: Snapshot) {
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(s.partitions.sortedBy { it.name }, key = { it.mountPoint }) { p ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(
                            listOf(p.fsType, if (p.readOnly == true) "RO" else "RW")
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Text(p.mountPoint, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "已用 ${formatKb(p.usedKb)} / 总计 ${formatKb(p.totalKb)}" +
                            (p.byName?.let { " · by-name/$it" } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FilesTab(s: Snapshot) {
    if (s.files.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                "该快照未开启文件元数据扫描。新建快照时勾选“文件扫描”即可记录增删改。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("全部") }
    val files = remember(s, query, category) {
        val q = query.trim().lowercase()
        s.files.filter {
            (q.isBlank() || it.path.lowercase().contains(q)) &&
                (category == "全部" || FileClassifier.classify(it.path) == category)
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SearchField(query, { query = it }, "搜索文件路径")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FileClassifier.categories.forEach { c ->
                FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "共 ${s.files.size} 个，匹配 ${files.size} 个" +
                if (files.size > LIST_LIMIT) "，仅显示前 $LIST_LIMIT" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(files.take(LIST_LIMIT), key = { it.path }) { f ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(f.path, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    Text(
                        "${FileClassifier.classify(f.path)} · ${formatBytes(f.size)} · " +
                            "${f.mode ?: "?"} · ${f.selinuxContext ?: "-"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

package com.ccdc321.jianwei.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
    onDelete: (String) -> Unit
) {
    var tab by remember { mutableStateOf(DetailTab.Overview) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(snapshot.label, maxLines = 1)
                        Text(
                            formatDateTime(snapshot.createdAt),
                            style = MaterialTheme.typography.labelSmall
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
                DetailTab.Apps -> AppsTab(snapshot)
                DetailTab.Parts -> PartsTab(snapshot)
                DetailTab.Files -> FilesTab(snapshot)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除快照？") },
            text = { Text("将删除「${snapshot.label}」的本地存档，此操作不可恢复。") },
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
                        InfoRow("应用来源", "Root shell 枚举（versionCode）")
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
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

@Composable
private fun AppsTab(s: Snapshot) {
    var query by remember { mutableStateOf("") }
    val apps = remember(s, query) {
        val q = query.trim().lowercase()
        s.packages.filter {
            q.isBlank() || it.packageName.lowercase().contains(q) ||
                (it.versionName?.lowercase()?.contains(q) == true)
        }.sortedBy { it.packageName }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SearchField(query, { query = it }, "搜索包名 / 版本名")
        Text(
            "共 ${s.packages.size} 个，匹配 ${apps.size} 个" +
                if (apps.size > LIST_LIMIT) "，仅显示前 $LIST_LIMIT" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(apps.take(LIST_LIMIT), key = { it.packageName }) { p ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(10.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.packageName, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                listOfNotNull(
                                    p.versionName,
                                    p.versionCode.takeIf { c -> c > 0 }?.let { "($it)" },
                                    if (p.isSystem) "系统" else null
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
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
    val files = remember(s, query) {
        val q = query.trim().lowercase()
        s.files.filter { q.isBlank() || it.path.lowercase().contains(q) }
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        SearchField(query, { query = it }, "搜索文件路径")
        Text(
            "共 ${s.files.size} 个，匹配 ${files.size} 个" +
                if (files.size > LIST_LIMIT) "，仅显示前 $LIST_LIMIT" else "",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(files.take(LIST_LIMIT), key = { it.path }) { f ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(f.path, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    Text(
                        "${formatBytes(f.size)} · ${f.mode ?: "?"} · ${f.selinuxContext ?: "-"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

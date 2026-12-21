package com.ccdc321.jianwei.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ccdc321.jianwei.model.DeviceInfo
import com.ccdc321.jianwei.model.RomLabels
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { JianweiTheme { JianweiApp() } }
    }
}

private enum class Tab(val title: String, val icon: ImageVector) {
    Snapshots("快照", Icons.Filled.Inventory2),
    Diff("对比", Icons.Filled.Difference),
    System("系统", Icons.Filled.Info)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JianweiTheme(content: @Composable () -> Unit) {
    // 固定活力橙品牌色，不跟随系统动态取色，避免桌面图标与应用内风格割裂。
    val colors = lightColorScheme(
        primary = Color(0xFFE8590C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFE1CF),
        onPrimaryContainer = Color(0xFF5C1F00),
        secondary = Color(0xFFFF8A2A),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFE9D8),
        onSecondaryContainer = Color(0xFF512300),
        tertiary = Color(0xFFFFB15C),
        background = Color(0xFFFFFAF6),
        onBackground = Color(0xFF241914),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF241914),
        surfaceVariant = Color(0xFFF7EDE6),
        onSurfaceVariant = Color(0xFF6F5B50),
        outline = Color(0xFFD9C6BA),
        error = Color(0xFFD83A3A)
    )
    MaterialTheme(colorScheme = colors, content = content)
}

fun shareFile(context: Context, file: File, mime: String) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "分享 / 导出"))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JianweiApp(vm: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val state by vm.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.Snapshots) }
    val tabBackStack = remember { mutableStateListOf<Tab>() }
    var exportTarget by remember { mutableStateOf<String?>(null) }
    val snackbarHost = remember { SnackbarHostState() }
    val topVersion = state.device?.let {
        RomLabels.shortTag(it) ?: RomLabels.fullVersion(it)
    }
    val configuration = LocalConfiguration.current
    val wideNavigation = configuration.screenWidthDp >= 720

    fun openTab(target: Tab, autoEnsureDiff: Boolean = true) {
        if (target == tab) return
        tabBackStack.add(tab)
        tab = target
        if (target == Tab.Diff && autoEnsureDiff) vm.ensureDiff()
    }

    BackHandler(enabled = state.detail != null || tab != Tab.Snapshots) {
        when {
            state.detail != null -> vm.closeDetail()
            tabBackStack.isNotEmpty() -> tab = tabBackStack.removeAt(tabBackStack.lastIndex)
            else -> tab = Tab.Snapshots
        }
    }

    LaunchedEffect(state.shareFile) {
        val f = state.shareFile
        if (f != null) {
            shareFile(context = context, file = f, mime = "application/json")
            vm.consumeShareFile()
        }
    }

    LaunchedEffect(state.message) {
        val msg = state.message
        if (!msg.isNullOrBlank()) {
            snackbarHost.showSnackbar(msg, duration = SnackbarDuration.Long)
            vm.clearMessage()
        }
    }

    // 保存后自动对比完成时，直接跳到对比页，并保留快照页返回栈。
    LaunchedEffect(state.diff) {
        if (state.diff != null && tab != Tab.Diff) {
            tabBackStack.add(tab)
            tab = Tab.Diff
        }
    }

    Scaffold(
        topBar = {
            if (state.detail == null) {
                TopAppBar(title = {
                    Column {
                        Text(stringResource(com.ccdc321.jianwei.R.string.app_name))
                        if (!topVersion.isNullOrBlank()) {
                            Text(
                                topVersion,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                })
            }
        },
        bottomBar = {
            if (state.detail == null && !wideNavigation) {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { openTab(t) },
                            icon = { Icon(t.icon, contentDescription = t.title) },
                            label = { Text(t.title) }
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHost) }
    ) { padding ->
        Row(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.detail == null && wideNavigation) {
                NavigationRail {
                    Tab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t,
                            onClick = { openTab(t) },
                            icon = { Icon(t.icon, contentDescription = t.title) },
                            label = { Text(t.title) }
                        )
                    }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
            val detail = state.detail
            if (detail != null) {
                SnapshotDetailScreen(
                    snapshot = detail,
                    onBack = vm::closeDetail,
                    onExport = { exportTarget = it },
                    onDelete = vm::deleteSnapshot,
                    probingPackage = state.probingPackage,
                    pathSizes = state.pathSizes,
                    onProbePaths = vm::probeAppPaths
                )
            } else when (tab) {
                Tab.Snapshots -> SnapshotsScreen(
                    state = state,
                    onCreate = vm::createSnapshot,
                    onDelete = vm::deleteSnapshot,
                    onExport = { exportTarget = it },
                    onOpenDetail = vm::openDetail,
                    onCompareCurrent = { id ->
                        vm.compareWithCurrent(id)
                        openTab(Tab.Diff, autoEnsureDiff = false)
                    },
                    onImportUri = vm::importSnapshotUri,
                    onScanDownloads = vm::scanDownloadFolder,
                    onQrImport = vm::beginQrImport
                )
                Tab.Diff -> DiffScreen(
                    state = state,
                    onRunDiff = { vm.runDiff() },
                    onSwap = vm::swapSelection,
                    onExport = vm::exportCurrentDiff,
                    onShare = { f, mime -> shareFile(vm.getApplication(), f, mime) },
                    onCompareLatest = vm::compareLatest,
                    onCompareCurrent = { id -> vm.compareWithCurrent(id) },
                    onSelectOld = vm::selectOld,
                    onSelectNew = vm::selectNew,
                    onSelectBaseline = vm::selectCurrentBaseline,
                    onClear = vm::clearDiff
                )
                Tab.System -> SystemScreen(
                    device = state.device,
                    rootMode = state.rootMode,
                    rootGranted = state.rootAvailable,
                    rootChecking = state.rootChecking,
                    rootMessage = state.rootMessage,
                    onRootModeChange = vm::setRootMode,
                    onRefresh = vm::refreshDevice,
                    onRecheckRoot = { vm.probeRoot(showMessage = true) }
                )
            }
            }
        }
    }

    exportTarget?.let { id ->
        ExportOptionsDialog(
            title = "快照 $id",
            onDismiss = { exportTarget = null },
            onDownload = { vm.saveSnapshotToDownloads(id) },
            onShare = { vm.shareSnapshot(id) },
            onQr = { vm.showSnapshotQr(id) }
        )
    }

    state.qrExportChunks?.let { chunks ->
        QrExportDialog(
            title = state.qrExportTitle,
            chunks = chunks,
            onDismiss = vm::dismissQrExport
        )
    }

    if (state.qrImportActive) {
        QrImportDialog(
            hint = state.qrImportHint,
            onScanned = vm::onQrScanned,
            onCancel = vm::cancelQrImport
        )
    }
}

@Composable
internal fun InfoRow(label: String, value: String?, highlight: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        Text(
            value?.takeIf { it.isNotBlank() } ?: "—",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            color = if (highlight) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface
        )
    }
    HorizontalDivider()
}

@Composable
fun SystemScreen(
    device: DeviceInfo?,
    rootMode: Boolean,
    rootGranted: Boolean,
    rootChecking: Boolean,
    rootMessage: String?,
    onRootModeChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onRecheckRoot: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("进阶 Root 模式", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    if (rootChecking) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                    }
                    Switch(
                        checked = rootMode || rootChecking,
                        enabled = !rootChecking,
                        onCheckedChange = onRootModeChange
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        rootChecking -> "正在执行 su id 验证；只有确认真正获得 uid=0，开关才会保持打开。"
                        rootGranted -> "已确认获得 su 授权：可采集分区块设备、受限 build.prop、应用体积/路径与文件上下文。"
                        rootMessage != null -> rootMessage
                        else -> "默认关闭。关闭时不调用 su、不弹授权，仍可采集系统版本、基带、内核、分区指纹、属性、挂载容量与应用列表。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (rootGranted) MaterialTheme.colorScheme.onSurfaceVariant
                    else if (rootMessage != null && !rootGranted) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = onRecheckRoot,
                        enabled = !rootChecking,
                        label = { Text(if (rootGranted) "重新检测 Root" else "检测并请求 Root") },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (rootGranted) Color(0xFFFFE7D1) else Color(0xFFF0F1F5)
                        )
                    )
                    AssistChip(onClick = onRefresh, label = { Text("刷新系统信息") })
                }
            }
        }

        val customVersion = device?.custIncremental ?: device?.modVersion
        if (!customVersion.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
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
                        customVersion,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!device?.hyperOsVersion.isNullOrBlank() || !device?.miuiVersionName.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            listOfNotNull(
                                device?.hyperOsVersion?.takeIf { it.isNotBlank() },
                                device?.miuiVersionName?.takeIf { it.isNotBlank() }
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "来自 ro.miui.cust_incremental / ro.modversion，是移植包写入的定制标识；" +
                            "标准增量版本与 Fingerprint 仍可能保留底包官方值。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("系统信息", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                InfoRow("品牌 / 厂商", "${device?.brand ?: ""} ${device?.manufacturer ?: ""}".trim())
                InfoRow("型号", device?.model)
                InfoRow("市场名称", device?.marketName)
                InfoRow("设备代号", device?.device)
                InfoRow("Android 版本", device?.androidRelease)
                InfoRow("SDK / API Level", device?.sdkInt?.takeIf { it > 0 }?.toString())
                InfoRow("安全补丁级别", device?.securityPatch)
                InfoRow("构建号 ID", device?.buildId)
                InfoRow("展示版本号", device?.displayId)
                InfoRow("增量版本", device?.incremental)
                InfoRow("Fingerprint", device?.fingerprint)
                InfoRow("内核版本", device?.kernelVersion, highlight = true)
                InfoRow("内核完整信息", device?.kernelFull)
                InfoRow("基带版本", device?.radioVersion)
                InfoRow("Bootloader", device?.bootloader)
                InfoRow("硬件平台", device?.hardware)
                InfoRow("SoC 型号", device?.socModel)
                InfoRow("支持 ABI", device?.supportedAbis?.joinToString(", "))
                InfoRow("构建类型 / 标签", listOfNotNull(device?.buildType, device?.tags).joinToString(" / "))
                InfoRow("构建时间", formatFullTime(device?.buildTimeMs ?: 0L))
                InfoRow("采集时间", formatFullTime(device?.collectedAt ?: 0L))
            }
        }

        if (!device?.buildPartitions.isNullOrEmpty()) {
            Spacer(Modifier.height(12.dp))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("分区构建指纹（免 Root）", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    device!!.buildPartitions.forEach { p ->
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(p.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                p.fingerprint ?: "—",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (p.timeMs > 0) {
                                Text(
                                    formatDateTime(p.timeMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("数据与隐私", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "所有快照仅保存在本应用私有目录，不会联网上传。导出的 JSON/HTML 可自行存档或分享。" +
                        "文件扫描只记录路径、大小、时间、权限与 SELinux 上下文，不读取文件内容（build.prop 等小配置除外）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

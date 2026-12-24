package com.ccdc321.jianwei.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ccdc321.jianwei.collect.AppPathProbe
import com.ccdc321.jianwei.collect.SnapshotCollector
import com.ccdc321.jianwei.collect.SystemInfoCollector
import com.ccdc321.jianwei.data.ExportStore
import com.ccdc321.jianwei.data.QrCodec
import com.ccdc321.jianwei.data.SettingsStore
import com.ccdc321.jianwei.data.SnapshotCompat
import com.ccdc321.jianwei.data.SnapshotRepository
import com.ccdc321.jianwei.diff.DiffEngine
import com.ccdc321.jianwei.model.AppPathSize
import com.ccdc321.jianwei.model.DeviceInfo
import com.ccdc321.jianwei.model.Snapshot
import com.ccdc321.jianwei.model.SnapshotDiff
import com.ccdc321.jianwei.model.SnapshotMeta
import com.ccdc321.jianwei.model.SnapshotOptions
import com.ccdc321.jianwei.report.HtmlReport
import com.ccdc321.jianwei.root.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** “当前系统临时采集”在对比状态中的虚拟 ID，不落库。 */
const val LIVE_SNAPSHOT_ID = "live-current"

data class UiState(
    val busy: Boolean = false,
    val progress: String = "",
    val metas: List<SnapshotMeta> = emptyList(),
    val device: DeviceInfo? = null,
    /** 进阶 Root 开关（仅在真实探测到 uid=0 后保持开启）。 */
    val rootMode: Boolean = false,
    /** 实际是否已获得 su（仅 rootMode 开启后探测）。 */
    val rootAvailable: Boolean = false,
    val rootChecking: Boolean = false,
    val rootMessage: String? = null,
    val oldId: String? = null,
    val newId: String? = null,
    val diff: SnapshotDiff? = null,
    /** 当前对比使用的完整快照，用于“显示全部应用”等无需重新读盘的界面状态。 */
    val oldSnapshot: Snapshot? = null,
    val newSnapshot: Snapshot? = null,
    val diffBusy: Boolean = false,
    /** 单快照详情页当前展示的快照。 */
    val detail: Snapshot? = null,
    val detailBusy: Boolean = false,
    val message: String? = null,
    val exportFiles: List<File> = emptyList(),
    /** 一次性分享文件事件，UI 消费后清空。 */
    val shareFile: File? = null,
    /** 二维码导出分片；非空时显示二维码弹窗。 */
    val qrExportChunks: List<String>? = null,
    val qrExportTitle: String = "",
    /** 扫码导入进度/错误提示。 */
    val qrImportHint: String? = null,
    val qrImportActive: Boolean = false,
    /** 应用详情实时路径占用。 */
    val probingPackage: String? = null,
    val pathSizes: Map<String, List<AppPathSize>> = emptyMap()
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = SnapshotRepository(app)
    private val settings = SettingsStore(app)
    private val collector = SnapshotCollector(app)

    private val _state = MutableStateFlow(UiState(rootMode = settings.rootModeEnabled))
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val qrAssembler = QrCodec.Assembler()

    init {
        refreshList()
        refreshDevice()
        autoScanDownloads()
        // 仅当用户此前主动开启 Root 模式时才探测，避免首启弹 su。
        if (settings.rootModeEnabled) {
            probeRoot(showMessage = false)
        }
    }

    fun refreshList() {
        viewModelScope.launch {
            val metas = withContext(Dispatchers.IO) { repository.listMeta() }
            _state.update { it.copy(metas = metas) }
        }
    }

    fun refreshDevice() {
        viewModelScope.launch {
            val device = withContext(Dispatchers.IO) { SystemInfoCollector.collect() }
            _state.update { it.copy(device = device) }
        }
    }

    fun setRootMode(enabled: Boolean) {
        if (!enabled) {
            settings.rootModeEnabled = false
            _state.update {
                it.copy(rootMode = false, rootAvailable = false, rootChecking = false, rootMessage = null)
            }
            return
        }
        probeRoot(showMessage = true)
    }

    /** 真实执行 su id；只有 uid=0 才把开关持久化为开启。 */
    fun probeRoot(showMessage: Boolean) {
        if (_state.value.rootChecking) return
        viewModelScope.launch {
            _state.update { it.copy(rootChecking = true, rootMessage = "正在请求 Root 授权…") }
            val status = withContext(Dispatchers.IO) {
                runCatching { Shell.probe(force = true) }.getOrNull()
            }
            val granted = status?.granted == true
            settings.rootModeEnabled = granted
            _state.update {
                it.copy(
                    rootChecking = false,
                    rootMode = granted,
                    rootAvailable = granted,
                    rootMessage = if (granted) "Root 已就绪：${status?.suPath}" else status?.message,
                    message = if (showMessage) {
                        if (granted) "Root 已就绪（${status?.suPath}）。"
                        else "Root 开关未开启：${status?.message ?: "未获得 su 授权"}"
                    } else it.message
                )
            }
        }
    }

    /**
     * 采集并保存快照。
     * @param compareWithPrevious 保存后自动与上一版快照对比（系统更新/刷机前后的主流程）。
     */
    fun createSnapshot(
        label: String,
        options: SnapshotOptions,
        compareWithPrevious: Boolean
    ) {
        if (_state.value.busy) return
        viewModelScope.launch {
            val previousId = _state.value.metas.firstOrNull()?.id
            _state.update { it.copy(busy = true, progress = "准备中…", message = null, exportFiles = emptyList()) }
            try {
                val snapshot = collector.collect(label, options, _state.value.rootMode) { p ->
                    _state.update { it.copy(progress = p) }
                }
                withContext(Dispatchers.IO) { repository.save(snapshot) }
                _state.update {
                    it.copy(
                        busy = false,
                        progress = "",
                        message = "快照已保存：${SnapshotLabels.title(snapshot)}" +
                            if (snapshot.warnings.isNotEmpty()) "\n注意：${snapshot.warnings.joinToString("；")}" else ""
                    )
                }
                refreshList()
                if (compareWithPrevious && previousId != null && previousId != snapshot.id) {
                    _state.update { it.copy(oldId = previousId, newId = snapshot.id) }
                    runDiff(previousId, snapshot.id)
                }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, progress = "", message = "采集失败：${e.message}") }
            }
        }
    }

    fun deleteSnapshot(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.delete(id) }
            _state.update {
                it.copy(
                    metas = it.metas.filterNot { m -> m.id == id },
                    oldId = it.oldId?.takeUnless { x -> x == id },
                    newId = it.newId?.takeUnless { x -> x == id },
                    diff = it.diff?.takeUnless { d -> d.oldId == id || d.newId == id },
                    detail = it.detail?.takeUnless { s -> s.id == id }
                )
            }
        }
    }

    fun openDetail(id: String) {
        viewModelScope.launch {
            _state.update { it.copy(detailBusy = true) }
            val snapshot = withContext(Dispatchers.IO) {
                val loaded = repository.load(id) ?: return@withContext null
                val labels = mergedLabels(listOf(loaded))
                resolveSnapshotLabels(loaded, labels)
            }
            _state.update {
                it.copy(
                    detailBusy = false,
                    detail = snapshot,
                    message = if (snapshot == null) "快照文件缺失或已损坏。" else null
                )
            }
        }
    }

    /** 合并持久应用名缓存与给定快照中的名称，供旧快照/已卸载应用回填显示名。 */
    private fun mergedLabels(snapshots: List<Snapshot>): Map<String, String> {
        val labels = repository.labelCache().toMutableMap()
        snapshots.forEach { s ->
            s.packages.forEach { p ->
                val label = p.label?.trim()?.takeIf { it.isNotBlank() && it != p.packageName }
                if (label != null && !labels.containsKey(p.packageName)) {
                    labels[p.packageName] = label
                }
            }
        }
        repository.rememberLabels(snapshots.flatMap { it.packages })
        return labels
    }

    private fun resolveSnapshotLabels(s: Snapshot, labels: Map<String, String>): Snapshot {
        if (s.packages.none { it.label == null && labels.containsKey(it.packageName) }) return s
        return s.copy(
            packages = s.packages.map { p ->
                if (p.label == null) labels[p.packageName]?.let { p.copy(label = it) } ?: p else p
            }
        )
    }

    fun closeDetail() = _state.update { it.copy(detail = null) }

    fun selectOld(id: String) {
        _state.update { it.copy(oldId = id, diff = null) }
        autoRunIfBothSelected()
    }

    fun selectNew(id: String) {
        _state.update { it.copy(newId = id, diff = null) }
        autoRunIfBothSelected()
    }

    fun swapSelection() {
        _state.update { it.copy(oldId = it.newId, newId = it.oldId, diff = null) }
        autoRunIfBothSelected()
    }

    /** 当前系统对比模式下选择基线；只记录旧快照，不触发不存在的 B 快照对比。 */
    fun selectCurrentBaseline(id: String) {
        _state.update { it.copy(oldId = id, newId = null, diff = null) }
    }

    fun clearDiff() {
        _state.update {
            it.copy(
                diff = null,
                diffBusy = false,
                progress = "",
                oldId = null,
                newId = null,
                oldSnapshot = null,
                newSnapshot = null
            )
        }
    }

    private fun autoRunIfBothSelected() {
        val s = _state.value
        val o = s.oldId
        val n = s.newId
        if (o != null && n != null && o != n && n != LIVE_SNAPSHOT_ID && !s.diffBusy) {
            runDiff(o, n)
        }
    }

    /** 进入对比页时：已有 A/B 就自动算；否则尝试使用最近两份；只有一份则等待“对比当前系统”。 */
    fun ensureDiff() {
        val s = _state.value
        if (s.diffBusy) return
        if (s.diff != null) return
        val o = s.oldId
        val n = s.newId
        if (o != null && n != null && n != LIVE_SNAPSHOT_ID && o != n) {
            runDiff(o, n)
        } else if (n != LIVE_SNAPSHOT_ID && s.metas.size >= 2) {
            compareLatest()
        }
    }

    /** 一键对比最近两次快照（按保存时间倒序的前两条）。 */
    fun compareLatest() {
        val metas = _state.value.metas
        if (metas.size < 2) {
            _state.update { it.copy(message = "至少需要两个快照才能对比。") }
            return
        }
        val n = metas[0].id
        val o = metas[1].id
        _state.update { it.copy(oldId = o, newId = n) }
        runDiff(o, n)
    }

    /**
     * 不保存第二份快照，直接采集当前运行系统并与指定存档对比。
     * 适合“我已有更新前基线，想先看看当前状态，再决定是否存档”的场景。
     */
    fun compareWithCurrent(savedId: String? = null) {
        if (_state.value.busy || _state.value.diffBusy) return
        val baselineId = savedId
            ?: _state.value.oldId
            ?: _state.value.metas.minByOrNull { it.createdAt }?.id
        if (baselineId == null) {
            _state.update { it.copy(message = "请先保存至少一份基线快照。") }
            return
        }
        _state.update {
            it.copy(
                busy = true,
                diffBusy = true,
                progress = "正在采集当前系统并与基线对比…",
                message = null,
                exportFiles = emptyList(),
                diff = null,
                oldSnapshot = null,
                newSnapshot = null,
                oldId = baselineId,
                newId = LIVE_SNAPSHOT_ID
            )
        }
        viewModelScope.launch {
            try {
                val old = withContext(Dispatchers.IO) { repository.load(baselineId) }
                    ?: error("基线快照缺失")
                val current = collector.collect(
                    label = "当前系统（未保存）",
                    options = old.options,
                    useRoot = _state.value.rootMode
                ) { p -> _state.update { it.copy(progress = p) } }
                val resolved = withContext(Dispatchers.IO) {
                    val labels = mergedLabels(listOf(old, current))
                    resolveSnapshotLabels(old, labels) to resolveSnapshotLabels(current, labels)
                }
                val oldSnapshot = resolved.first
                val newSnapshot = resolved.second
                val diff = withContext(Dispatchers.Default) { DiffEngine.diff(oldSnapshot, newSnapshot) }
                _state.update {
                    it.copy(
                        busy = false,
                        diffBusy = false,
                        progress = "",
                        diff = diff,
                        oldSnapshot = oldSnapshot,
                        newSnapshot = newSnapshot,
                        message = "已用当前系统与「${SnapshotLabels.title(old)}」对比；当前状态尚未保存为快照。"
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        busy = false,
                        diffBusy = false,
                        progress = "",
                        message = "当前系统对比失败：${e.message}"
                    )
                }
            }
        }
    }

    fun runDiff(oldId: String? = _state.value.oldId, newId: String? = _state.value.newId) {
        if (oldId == null || newId == null) {
            _state.update { it.copy(message = "请先选择旧快照(A)和新快照(B)") }
            return
        }
        if (newId == LIVE_SNAPSHOT_ID) {
            compareWithCurrent(oldId)
            return
        }
        if (oldId == newId) {
            _state.update { it.copy(message = "旧快照和新快照不能是同一个") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(diffBusy = true, message = null, exportFiles = emptyList()) }
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val old = repository.load(oldId) ?: error("旧快照文件缺失")
                    val new = repository.load(newId) ?: error("新快照文件缺失")
                    val labels = mergedLabels(listOf(old, new))
                    val oldResolved = resolveSnapshotLabels(old, labels)
                    val newResolved = resolveSnapshotLabels(new, labels)
                    DiffEngine.diff(oldResolved, newResolved) to (oldResolved to newResolved)
                }
                _state.update {
                    it.copy(
                        diffBusy = false,
                        diff = loaded.first,
                        oldSnapshot = loaded.second.first,
                        newSnapshot = loaded.second.second
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(diffBusy = false, message = "对比失败：${e.message}") }
            }
        }
    }

    fun exportCurrentDiff() {
        val diff = _state.value.diff ?: return
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) {
                val json = repository.exportDiff(diff)
                val html = repository.exportHtml(HtmlReport.render(diff), diff.oldId, diff.newId)
                listOf(html, json)
            }
            _state.update {
                it.copy(
                    exportFiles = files,
                    message = "已导出 HTML 报告与 JSON，可点击文件分享。"
                )
            }
        }
    }

    fun exportSnapshot(id: String) {
        shareSnapshot(id)
    }

    private suspend fun loadJson(id: String): Pair<Snapshot, String> {
        val s = repository.load(id) ?: error("快照缺失")
        val json = SnapshotCompat.json.encodeToString(Snapshot.serializer(), s)
        return s to json
    }

    private fun fileNameFor(s: Snapshot): String {
        val time = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(s.createdAt))
        val model = s.device.model.ifBlank { "device" }.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "DiffLens_${time}_${model}.json"
    }

    /** 保存到公共 下载/DiffLens，并在消息中给出可见路径。 */
    fun saveSnapshotToDownloads(id: String) {
        viewModelScope.launch {
            try {
                val path = withContext(Dispatchers.IO) {
                    val (s, json) = loadJson(id)
                    ExportStore.saveToDownloads(getApplication(), fileNameFor(s), json)
                }
                _state.update { it.copy(message = "JSON 已保存到：$path") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "保存到下载目录失败：${e.message}") }
            }
        }
    }

    /** 生成应用私有目录文件并调起系统分享。 */
    fun shareSnapshot(id: String) {
        viewModelScope.launch {
            try {
                val f = withContext(Dispatchers.IO) {
                    val (s, json) = loadJson(id)
                    repository.exportSnapshot(s).also { it.writeText(json) }
                }
                _state.update { it.copy(shareFile = f) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "导出失败：${e.message}") }
            }
        }
    }

    fun consumeShareFile() = _state.update { it.copy(shareFile = null) }

    fun showSnapshotQr(id: String) {
        viewModelScope.launch {
            try {
                val chunks = withContext(Dispatchers.IO) {
                    val (_, json) = loadJson(id)
                    QrCodec.encodeChunks(json)
                }
                _state.update {
                    it.copy(
                        qrExportChunks = chunks,
                        qrExportTitle = if (chunks.size == 1) "快照二维码" else "快照二维码（${chunks.size} 帧，自动轮播）"
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(message = "生成二维码失败：${e.message}") }
            }
        }
    }

    fun dismissQrExport() = _state.update { it.copy(qrExportChunks = null) }

    // ---------------- 导入 ----------------

    fun importSnapshotUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) { repository.importUri(uri) }
                refreshList()
                _state.update {
                    it.copy(message = "已导入快照：${SnapshotLabels.title(parsed.snapshot)}" +
                        (parsed.warnings.takeIf { w -> w.isNotEmpty() }?.let { w -> "\n${w.joinToString("\n")}" } ?: ""))
                }
            } catch (e: Exception) {
                _state.update { it.copy(message = "导入失败：${e.message}") }
            }
        }
    }

    fun importSnapshotText(text: String) {
        viewModelScope.launch {
            try {
                val parsed = withContext(Dispatchers.IO) { repository.importJson(text) }
                refreshList()
                _state.update { it.copy(message = "已导入快照：${SnapshotLabels.title(parsed.snapshot)}") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "二维码内容不是有效快照：${e.message}") }
            }
        }
    }

    fun scanDownloadFolder() {
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) { repository.scanPublicDownloads() }
            refreshList()
            _state.update {
                it.copy(
                    message = if (imported.isEmpty())
                        "未在 下载/DiffLens 中发现可导入的新 JSON（其他目录可用“选择文件导入”）。"
                    else "已从下载目录导入/更新 ${imported.size} 份快照。"
                )
            }
        }
    }

    /** 启动时静默扫描本应用导出目录；只有确实导入内容时才提示。 */
    private fun autoScanDownloads() {
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching { repository.scanPublicDownloads() }.getOrDefault(emptyList())
            }
            if (imported.isNotEmpty()) {
                refreshList()
                _state.update { it.copy(message = "已自动导入下载目录中的 ${imported.size} 份快照。") }
            }
        }
    }

    fun beginQrImport() {
        qrAssembler.reset()
        _state.update { it.copy(qrImportActive = true, qrImportHint = "将摄像头对准快照二维码；分片码请逐帧扫描，不要关闭。") }
    }

    fun cancelQrImport() {
        qrAssembler.reset()
        _state.update { it.copy(qrImportActive = false, qrImportHint = null) }
    }

    /** 扫码器每识别一帧调用；返回是否已完成。 */
    fun onQrScanned(raw: String) {
        when (val r = qrAssembler.feed(raw)) {
            is QrCodec.FeedResult.Progress ->
                _state.update { it.copy(qrImportHint = "已接收 ${r.received}/${r.total} 帧，请继续扫描…") }
            is QrCodec.FeedResult.Error ->
                _state.update { it.copy(qrImportHint = r.message) }
            is QrCodec.FeedResult.Complete -> {
                qrAssembler.reset()
                _state.update { it.copy(qrImportActive = false, qrImportHint = null) }
                importSnapshotText(r.json)
            }
        }
    }

    // ---------------- 应用路径占用 ----------------

    fun probeAppPaths(pkg: String, sourceDirs: List<String>, snapshotRoot: Boolean) {
        if (_state.value.probingPackage != null) return
        viewModelScope.launch {
            _state.update { it.copy(probingPackage = pkg) }
            val paths = withContext(Dispatchers.IO) {
                AppPathProbe.probe(pkg, sourceDirs, rootAvailable = snapshotRoot || _state.value.rootAvailable)
            }
            _state.update {
                it.copy(
                    probingPackage = null,
                    pathSizes = it.pathSizes + (pkg to paths)
                )
            }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}

package com.ccdc321.jianwei.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ccdc321.jianwei.collect.SnapshotCollector
import com.ccdc321.jianwei.collect.SystemInfoCollector
import com.ccdc321.jianwei.data.SettingsStore
import com.ccdc321.jianwei.data.SnapshotRepository
import com.ccdc321.jianwei.diff.DiffEngine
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

data class UiState(
    val busy: Boolean = false,
    val progress: String = "",
    val metas: List<SnapshotMeta> = emptyList(),
    val device: DeviceInfo? = null,
    /** 进阶 Root 开关（用户主动开启）。 */
    val rootMode: Boolean = false,
    /** 实际是否已获得 su（仅 rootMode 开启后探测）。 */
    val rootAvailable: Boolean = false,
    val oldId: String? = null,
    val newId: String? = null,
    val diff: SnapshotDiff? = null,
    val diffBusy: Boolean = false,
    /** 单快照详情页当前展示的快照。 */
    val detail: Snapshot? = null,
    val detailBusy: Boolean = false,
    val message: String? = null,
    val exportFiles: List<File> = emptyList()
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = SnapshotRepository(app)
    private val settings = SettingsStore(app)
    private val collector = SnapshotCollector(app)

    private val _state = MutableStateFlow(UiState(rootMode = settings.rootModeEnabled))
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        refreshList()
        refreshDevice()
        // 仅当用户此前主动开启 Root 模式时才探测，避免首启弹 su。
        if (settings.rootModeEnabled) {
            viewModelScope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { Shell.hasRoot() }.getOrDefault(false) }
                _state.update { it.copy(rootAvailable = r) }
            }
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
        settings.rootModeEnabled = enabled
        _state.update { it.copy(rootMode = enabled, rootAvailable = if (!enabled) false else it.rootAvailable) }
        if (enabled) {
            viewModelScope.launch {
                _state.update { it.copy(progress = "检查 Root 授权…") }
                val r = withContext(Dispatchers.IO) { runCatching { Shell.hasRoot() }.getOrDefault(false) }
                _state.update {
                    it.copy(
                        rootAvailable = r,
                        progress = "",
                        message = if (r) "Root 已就绪，将采集分区与受限信息。"
                        else "未获得 su 授权：仍会以普通权限采集可读信息。"
                    )
                }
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
                        message = "快照已保存：${snapshot.label}" +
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
            val snapshot = withContext(Dispatchers.IO) { repository.load(id) }
            _state.update {
                it.copy(
                    detailBusy = false,
                    detail = snapshot,
                    message = if (snapshot == null) "快照文件缺失或已损坏。" else null
                )
            }
        }
    }

    fun closeDetail() = _state.update { it.copy(detail = null) }

    fun selectOld(id: String) = _state.update { it.copy(oldId = id) }
    fun selectNew(id: String) = _state.update { it.copy(newId = id) }
    fun swapSelection() = _state.update { it.copy(oldId = it.newId, newId = it.oldId) }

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

    fun runDiff(oldId: String? = _state.value.oldId, newId: String? = _state.value.newId) {
        if (oldId == null || newId == null) {
            _state.update { it.copy(message = "请先选择旧快照(A)和新快照(B)") }
            return
        }
        if (oldId == newId) {
            _state.update { it.copy(message = "旧快照和新快照不能是同一个") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(diffBusy = true, message = null, exportFiles = emptyList()) }
            try {
                val diff = withContext(Dispatchers.Default) {
                    val old = repository.load(oldId) ?: error("旧快照文件缺失")
                    val new = repository.load(newId) ?: error("新快照文件缺失")
                    DiffEngine.diff(old, new)
                }
                _state.update { it.copy(diffBusy = false, diff = diff) }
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
        viewModelScope.launch {
            val f = withContext(Dispatchers.IO) {
                val s = repository.load(id) ?: error("快照缺失")
                repository.exportSnapshot(s)
            }
            _state.update { it.copy(exportFiles = listOf(f), message = "已导出快照 JSON，可分享。") }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}

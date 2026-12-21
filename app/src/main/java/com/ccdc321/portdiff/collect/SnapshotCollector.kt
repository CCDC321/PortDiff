package com.ccdc321.portdiff.collect

import android.content.Context
import com.ccdc321.portdiff.model.DeviceInfo
import com.ccdc321.portdiff.model.Snapshot
import com.ccdc321.portdiff.model.SnapshotOptions
import com.ccdc321.portdiff.root.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

class SnapshotCollector(private val appContext: Context) {

    /**
     * @param useRoot 是否使用进阶 Root 模式。false 时仅以普通 shell 采集
     *        （getprop、/proc/mounts、df 等通常仍可读），不会调用 su。
     */
    suspend fun collect(
        label: String,
        options: SnapshotOptions,
        useRoot: Boolean,
        onProgress: (String) -> Unit = {}
    ): Snapshot = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val id = "${now}-${Random.nextInt(1000, 9999)}"
        val warnings = mutableListOf<String>()

        onProgress("采集系统版本 / 内核 / 基带…")
        val device = SystemInfoCollector.collect(now)

        var rootAvailable = false
        var dump: RootDump? = null
        val needShell = options.includeProps || options.includePartitions || options.scanFiles
        if (needShell) {
            rootAvailable = if (useRoot) {
                onProgress("进阶模式：检查 Root 授权…")
                val granted = runCatching { Shell.hasRoot() }.getOrDefault(false)
                if (!granted) {
                    warnings += "已开启 Root 模式但未获得 su 授权，已按普通权限采集可读部分。"
                }
                granted
            } else {
                onProgress("以普通权限采集属性 / 挂载 / 容量…")
                false
            }

            dump = runCatching { RootCollector.collect(options, asRoot = rootAvailable) }
                .onFailure { warnings += "系统级采集异常: ${it.message}" }
                .getOrNull()
            dump?.warnings?.let { warnings += it }
        }

        val packages = if (options.includePackages) {
            onProgress("枚举已安装应用…")
            runCatching { PackageCollector.collect(appContext) }
                .onFailure { warnings += "应用列表采集失败: ${it.message}" }
                .getOrDefault(emptyList())
        } else {
            emptyList()
        }

        onProgress("组装快照…")
        Snapshot(
            id = id,
            label = label.ifBlank { defaultLabel(now, device) },
            note = options.note,
            createdAt = now,
            rootAvailable = rootAvailable,
            options = options,
            device = device,
            props = if (options.includeProps) dump?.props.orEmpty() else emptyMap(),
            partitionProps = if (options.includeProps) dump?.partitionProps.orEmpty() else emptyMap(),
            partitions = if (options.includePartitions) dump?.partitions.orEmpty() else emptyList(),
            packages = packages,
            files = if (options.scanFiles) dump?.files.orEmpty() else emptyList(),
            warnings = warnings.distinct()
        )
    }

    private fun defaultLabel(now: Long, d: DeviceInfo): String {
        val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(now))
        return "${d.model.ifBlank { d.device }} Android ${d.androidRelease} · $date"
    }
}

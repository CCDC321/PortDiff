package com.ccdc321.jianwei.collect

import android.content.Context
import com.ccdc321.jianwei.model.DeviceInfo
import com.ccdc321.jianwei.model.Snapshot
import com.ccdc321.jianwei.model.SnapshotOptions
import com.ccdc321.jianwei.model.USER_FILE_ROOTS
import com.ccdc321.jianwei.root.Shell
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
        var device = SystemInfoCollector.collect(now)

        val effectiveOptions = if (options.scanFiles && options.includeUserFiles) {
            options.copy(fileRoots = (options.fileRoots + USER_FILE_ROOTS).distinct())
        } else options

        var rootAvailable = false
        var dump: RootDump? = null
        val needShell = effectiveOptions.includeProps || effectiveOptions.includePartitions ||
            effectiveOptions.scanFiles || (effectiveOptions.includePackages && useRoot)
        if (needShell) {
            rootAvailable = if (useRoot) {
                onProgress("进阶模式：检查 Root 授权…")
                val status = runCatching { Shell.probe(force = true) }.getOrNull()
                val granted = status?.granted == true
                if (!granted) {
                    warnings += status?.message
                        ?: "已开启 Root 模式但未获得 su 授权，已按普通权限采集可读部分。"
                }
                granted
            } else {
                onProgress("以普通权限采集属性 / 挂载 / 容量…")
                false
            }

            dump = runCatching {
                RootCollector.collect(
                    effectiveOptions,
                    asRoot = rootAvailable,
                    selfPackage = appContext.packageName
                )
            }
                .onFailure { warnings += "系统级采集异常: ${it.message}" }
                .getOrNull()
            dump?.warnings?.let { warnings += it }
            dump?.kernelVersionLine?.let {
                device = SystemInfoCollector.withKernelFull(device, it)
            }
        }

        var packagesFromRootShell = false
        var packageAccessLimited = false
        val packages = if (options.includePackages) {
            onProgress("枚举已安装应用…")
            val pmPackages = runCatching {
                PackageCollector.collect(appContext, options.includeComponents)
            }
                .onFailure { warnings += "应用列表采集失败: ${it.message}" }
                .getOrDefault(emptyList())
            val rootPackages = dump?.rootPackages.orEmpty()
            val onlySelf = pmPackages.isNotEmpty() &&
                pmPackages.all { it.packageName == appContext.packageName }

            when {
                // HyperOS 等 ROM 隐私管控下 PackageManager 可能只返回自身；
                // root shell 的 pm 枚举更全，用它兜底。
                rootAvailable && rootPackages.size > pmPackages.size -> {
                    packagesFromRootShell = true
                    warnings += "应用列表通过 Root shell 枚举（含 versionCode；versionName/安装时间受系统限制暂缺）。"
                    rootPackages
                }
                onlySelf || pmPackages.size <= 1 -> {
                    packageAccessLimited = true
                    if (rootAvailable) {
                        warnings += "应用列表疑似被系统“获取应用列表”管控拦截，Root 枚举也未成功；可在系统设置中手动允许本应用读取应用列表。"
                    } else {
                        warnings += "应用列表被系统隐私管控拦截（如 HyperOS“获取应用列表”），仅能看到本应用；在系统页开启 Root 模式后可自动绕过，或到系统设置手动允许。"
                    }
                    pmPackages
                }
                else -> pmPackages
            }
        } else {
            emptyList()
        }

        onProgress("组装快照…")
        Snapshot(
            id = id,
            label = label.ifBlank { defaultLabel(now, device) },
            note = effectiveOptions.note,
            createdAt = now,
            rootAvailable = rootAvailable,
            options = effectiveOptions,
            device = device,
            props = if (options.includeProps) dump?.props.orEmpty() else emptyMap(),
            partitionProps = if (options.includeProps) dump?.partitionProps.orEmpty() else emptyMap(),
            partitions = if (options.includePartitions) dump?.partitions.orEmpty() else emptyList(),
            packages = packages,
            files = if (options.scanFiles) dump?.files.orEmpty() else emptyList(),
            packageAccessLimited = packageAccessLimited,
            packagesFromRootShell = packagesFromRootShell,
            warnings = warnings.distinct()
        )
    }

    private fun defaultLabel(now: Long, d: DeviceInfo): String {
        val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(now))
        return "${d.model.ifBlank { d.device }} Android ${d.androidRelease} · $date"
    }
}

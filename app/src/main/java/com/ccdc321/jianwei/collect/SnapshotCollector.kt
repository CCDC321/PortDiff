package com.ccdc321.jianwei.collect

import android.content.Context
import com.ccdc321.jianwei.model.DeviceInfo
import com.ccdc321.jianwei.model.Snapshot
import com.ccdc321.jianwei.model.SnapshotOptions
import com.ccdc321.jianwei.model.PackageInfo as PdPackageInfo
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
            val pmByName = pmPackages.associateBy { it.packageName }
            val rootByName = rootPackages.associateBy { it.packageName }
            val rootExtra = rootPackages.count { it.packageName !in pmByName }
            // 注意：不能用 rootPackages 整体覆盖 pmPackages。root 的 pm list 只有包名和
            // versionCode，没有应用名/versionName/图标；一旦存在少量 PM 看不到的包就整体替换，
            // 会把所有可见应用的名称也清空。这里按包名合并：PM 信息优先，root 只补缺失包。
            val mergedPackages = LinkedHashMap<String, PdPackageInfo>(pmPackages.size + rootPackages.size)
            rootPackages.forEach { mergedPackages[it.packageName] = it }
            pmPackages.forEach { pm ->
                val root = rootByName[pm.packageName]
                mergedPackages[pm.packageName] = if (root == null) pm else pm.copy(
                    versionName = pm.versionName ?: root.versionName,
                    versionCode = if (pm.versionCode != 0L) pm.versionCode else root.versionCode,
                    isSystem = pm.isSystem || root.isSystem
                )
            }
            val mergedList = mergedPackages.values.sortedWith(
                compareBy { (it.label ?: it.packageName).lowercase() }
            )

            when {
                // HyperOS 等 ROM 隐私管控下 PackageManager 可能只返回自身或少部分应用；
                // root shell 的 pm 枚举更全，只用于补齐缺失包，保留 PM 已有的应用名。
                rootAvailable && rootPackages.isNotEmpty() &&
                    (rootPackages.size > pmPackages.size || onlySelf || pmPackages.size <= 1) -> {
                    packagesFromRootShell = rootExtra > 0 || pmPackages.size <= 1
                    if (pmPackages.size <= 1) packageAccessLimited = true
                    if (rootExtra > 0) {
                        warnings += "应用列表已合并 Root shell 兜底：PackageManager 可见 ${pmPackages.size} 个，Root 补全 $rootExtra 个包名/版本信息；应用名优先保留 PackageManager 结果。"
                    }
                    mergedList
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
            label = label.ifBlank { defaultLabel(now) },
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

    private fun defaultLabel(now: Long): String {
        // 机型代号对用户辨认快照没有帮助；UI 还会优先展示 ROM 版本，这里只保留时间兜底。
        return java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(now))
    }
}

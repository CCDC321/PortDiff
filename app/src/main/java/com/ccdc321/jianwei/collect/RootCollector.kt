package com.ccdc321.jianwei.collect

import com.ccdc321.jianwei.model.FileEntry
import com.ccdc321.jianwei.model.PackageInfo as PdPackageInfo
import com.ccdc321.jianwei.model.PartitionInfo
import com.ccdc321.jianwei.model.SnapshotOptions
import com.ccdc321.jianwei.root.Shell

/** root / shell 采集到的原始系统数据。 */
data class RootDump(
    val props: Map<String, String> = emptyMap(),
    val partitionProps: Map<String, Map<String, String>> = emptyMap(),
    val partitions: List<PartitionInfo> = emptyList(),
    val files: List<FileEntry> = emptyList(),
    val kernelVersionLine: String? = null,
    /** root shell 兜底枚举的应用（通常只有包名与 versionCode）。 */
    val rootPackages: List<PdPackageInfo> = emptyList(),
    val warnings: List<String> = emptyList()
)

/**
 * 通过一段 shell 脚本一次性采集：
 *  - 全量 getprop
 *  - /proc/mounts、df -Pk、/dev/block/by-name
 *  - 各分区 build.prop
 *  - 关键分区文件元数据（find -exec stat，不读文件内容，速度快、无哈希开销）
 *
 * 输出用唯一标记分段，Kotlin 侧逐行状态机解析。root 不可用时退化为普通 shell，
 * 大部分只读系统信息仍可获得，受限节点进入 warnings。
 */
object RootCollector {

    private const val SEP = "@@PDSEP@@"
    private const val M_PROPS = "@@PD_PROPS@@"
    private const val M_MOUNTS = "@@PD_MOUNTS@@"
    private const val M_DF = "@@PD_DF@@"
    private const val M_BYNAME = "@@PD_BYNAME@@"
    private const val M_BPROP = "@@PD_BPROP@@"
    private const val M_FILES = "@@PD_FILES@@"
    private const val M_KERNEL = "@@PD_KERNEL@@"
    private const val M_PKGS = "@@PD_PKGS@@"
    private const val M_PKGSYS = "@@PD_PKGSYS@@"
    private const val M_END = "@@PD_END@@"

    private val KNOWN_PARTS = setOf(
        "system", "vendor", "product", "system_ext", "odm",
        "system_dlkm", "vendor_dlkm", "mi_ext", "data"
    )

    fun collect(
        options: SnapshotOptions,
        asRoot: Boolean,
        selfPackage: String? = null
    ): RootDump {
        val roots = if (options.scanFiles) {
            options.fileRoots.filter { it.isNotBlank() }.distinct()
        } else {
            emptyList()
        }
        val script = buildScript(options, roots, asRoot, selfPackage)
        val result = Shell.exec(script, asRoot = asRoot, timeoutSec = 900L)

        val warnings = mutableListOf<String>()
        if (result.timedOut) warnings += "采集脚本超时，结果可能不完整。"
        if (!result.isSuccess && result.stderr.isNotBlank()) {
            warnings += "shell 退出码 ${result.exitCode}: ${result.stderr.take(500)}"
        }

        return parse(result.stdout, roots, warnings)
    }

    private fun buildScript(
        options: SnapshotOptions,
        fileRoots: List<String>,
        asRoot: Boolean,
        selfPackage: String?
    ): String {
        val sb = StringBuilder()
        // 内核完整串：应用域直读 /proc/version 会被 SELinux 拒，root 下可直接 cat。
        sb.appendLine("echo '$M_KERNEL'")
        sb.appendLine("cat /proc/version 2>/dev/null")
        if (options.includeProps) {
            sb.appendLine("echo '$M_PROPS'")
            sb.appendLine("getprop 2>/dev/null")
        }
        if (options.includePartitions) {
            sb.appendLine("echo '$M_MOUNTS'")
            sb.appendLine("cat /proc/mounts 2>/dev/null")
            sb.appendLine("echo '$M_DF'")
            sb.appendLine("df -Pk 2>/dev/null")
            sb.appendLine("echo '$M_BYNAME'")
            sb.appendLine("ls -l /dev/block/by-name 2>/dev/null")
        }
        if (options.includeProps) {
            sb.appendLine("for PD_P in \\")
            val propPaths = listOf(
                "/system/build.prop",
                "/system/system/build.prop",
                "/vendor/build.prop",
                "/product/etc/build.prop",
                "/system_ext/etc/build.prop",
                "/odm/etc/build.prop",
                "/vendor_dlkm/etc/build.prop",
                "/system_dlkm/etc/build.prop",
                "/mi_ext/etc/build.prop"
            )
            propPaths.forEachIndexed { i, p ->
                val end = if (i == propPaths.lastIndex) "; do" else " \\"
                sb.appendLine("  \"$p\"$end")
            }
            sb.appendLine("  if [ -f \"\$PD_P\" ]; then echo \"$M_BPROP \$PD_P\"; cat \"\$PD_P\" 2>/dev/null; fi")
            sb.appendLine("done")
        }
        if (fileRoots.isNotEmpty()) {
            // 若 stat 支持 SELinux 上下文(%C)则追加该列；toybox 老版本不支持时自动降级为 6 列。
            sb.appendLine("PD_FMT='%n$SEP%s$SEP%Y$SEP%a$SEP%u$SEP%g'")
            sb.appendLine("if stat -c '%C' / >/dev/null 2>&1; then PD_FMT=\"\$PD_FMT$SEP%C\"; fi")
            sb.appendLine("for PD_R in \\")
            fileRoots.forEachIndexed { i, r ->
                val end = if (i == fileRoots.lastIndex) "; do" else " \\"
                sb.appendLine("  \"$r\"$end")
            }
            sb.appendLine("  if [ -d \"\$PD_R\" ]; then")
            sb.appendLine("    echo \"$M_FILES \$PD_R\"")
            sb.appendLine("    find \"\$PD_R\" -xdev -type f -exec stat -c \"\$PD_FMT\" {} + 2>/dev/null")
            sb.appendLine("  fi")
            sb.appendLine("done")
        }
        if (asRoot && options.includePackages) {
            // HyperOS/MIUI 的“获取应用列表”隐私管控对应 MIUIOP 10022，
            // 即使授予 QUERY_ALL_PACKAGES 也可能只返回自身。root 下 best-effort
            // 放行本应用该 appop（不同版本 op id 可能不同，失败直接忽略），
            // 同时用 root 的 pm 做不依赖 PackageManager 的兜底枚举。
            if (!selfPackage.isNullOrBlank()) {
                // HyperOS/MIUI“获取应用列表”数字 op；不同版本可能不同，失败忽略。
                sb.appendLine("appops set '$selfPackage' 10022 allow 2>/dev/null")
                // StorageStatsManager 需要“使用情况访问权限”，对应 GET_USAGE_STATS。
                sb.appendLine("appops set '$selfPackage' GET_USAGE_STATS allow 2>/dev/null")
                sb.appendLine("appops set '$selfPackage' android:get_usage_stats allow 2>/dev/null")
            }
            sb.appendLine("echo '$M_PKGS'")
            sb.appendLine("pm list packages --show-versioncode 2>/dev/null")
            sb.appendLine("echo '$M_PKGSYS'")
            sb.appendLine("pm list packages -s 2>/dev/null")
        }
        sb.appendLine("echo '$M_END'")
        return sb.toString()
    }

    // ---------------- 解析 ----------------

    private enum class Section { NONE, PROPS, MOUNTS, DF, BYNAME, BPROP, FILES, KERNEL, PKGS, PKGSYS }

    private fun parse(
        output: String,
        scannedRoots: List<String>,
        warnings: MutableList<String>
    ): RootDump {
        var section = Section.NONE
        var currentPath: String? = null

        val props = LinkedHashMap<String, String>()
        val mounts = mutableListOf<MountRow>()
        val df = HashMap<String, DfRow>()
        val byName = HashMap<String, String>()
        val partitionProps = LinkedHashMap<String, MutableMap<String, String>>()
        val files = mutableListOf<FileEntry>()
        var kernelLine: String? = null
        val pkgVersionCode = LinkedHashMap<String, Long>()
        val sysPackages = HashSet<String>()

        fun flushPropMap() {
            currentPath = null
        }

        output.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd('\r')
            when {
                line.startsWith(M_PROPS) -> { section = Section.PROPS; return@forEach }
                line.startsWith(M_MOUNTS) -> { section = Section.MOUNTS; return@forEach }
                line.startsWith(M_DF) -> { section = Section.DF; return@forEach }
                line.startsWith(M_BYNAME) -> { section = Section.BYNAME; return@forEach }
                line.startsWith(M_BPROP) -> {
                    section = Section.BPROP
                    currentPath = line.removePrefix(M_BPROP).trim()
                    val key = partitionKeyFromPropPath(currentPath)
                    partitionProps.getOrPut(key) { LinkedHashMap() }
                    return@forEach
                }
                line.startsWith(M_FILES) -> {
                    section = Section.FILES
                    currentPath = line.removePrefix(M_FILES).trim()
                    return@forEach
                }
                line.startsWith(M_KERNEL) -> { section = Section.KERNEL; return@forEach }
                line.startsWith(M_PKGSYS) -> { section = Section.PKGSYS; return@forEach }
                line.startsWith(M_PKGS) -> { section = Section.PKGS; return@forEach }
                line.startsWith(M_END) -> { section = Section.NONE; return@forEach }
            }

            when (section) {
                Section.PROPS -> parseGetpropLine(line)?.let { (k, v) -> props[k] = v }
                Section.MOUNTS -> parseMountLine(line)?.let { mounts += it }
                Section.DF -> parseDfLine(line)?.let { df[it.mountPoint] = it }
                Section.BYNAME -> parseByNameLine(line)?.let { (n, t) -> byName[n] = t }
                Section.BPROP -> {
                    val path = currentPath
                    if (path != null) {
                        val key = partitionKeyFromPropPath(path)
                        parsePropFileLine(line)?.let { (k, v) ->
                            partitionProps.getOrPut(key) { LinkedHashMap() }[k] = v
                        }
                    }
                }
                Section.FILES -> parseFileLine(line, currentPath)?.let { files += it }
                Section.KERNEL -> {
                    if (kernelLine == null && line.contains("Linux version")) kernelLine = line.trim()
                }
                Section.PKGS -> parsePkgCodeLine(line)?.let { (name, code) ->
                    pkgVersionCode[name] = code ?: 0L
                }
                Section.PKGSYS -> parsePackageNameLine(line)?.let { sysPackages += it }
                Section.NONE -> Unit
            }
        }

        if (scannedRoots.isNotEmpty() && files.isEmpty()) {
            warnings += "未获取到文件清单：可能是 Root 未授权、目录不存在，或 find/stat 输出不兼容。"
        }

        val partitions = buildPartitions(mounts, df, byName)
        val rootPackages = pkgVersionCode.keys.map { name ->
            PdPackageInfo(
                packageName = name,
                versionName = null,
                versionCode = pkgVersionCode[name] ?: 0L,
                isSystem = name in sysPackages
            )
        }.sortedBy { it.packageName }
        return RootDump(
            props = props,
            partitionProps = partitionProps,
            partitions = partitions,
            files = files,
            kernelVersionLine = kernelLine,
            rootPackages = rootPackages,
            warnings = warnings
        )
    }

    private fun parsePackageNameLine(line: String): String? {
        val t = line.trim()
        if (!t.startsWith("package:")) return null
        return t.removePrefix("package:").trim().substringBefore(' ').takeIf { it.isNotBlank() }
    }

    private fun parsePkgCodeLine(line: String): Pair<String, Long?>? {
        val name = parsePackageNameLine(line) ?: return null
        val code = Regex("versionCode:(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull()
        return name to code
    }

    private data class MountRow(
        val device: String,
        val mountPoint: String,
        val fsType: String,
        val options: String
    )

    private data class DfRow(
        val mountPoint: String,
        val totalKb: Long,
        val usedKb: Long,
        val availKb: Long
    )

    private fun parseGetpropLine(line: String): Pair<String, String>? {
        // [key]: [value]，value 中可能含 ]，因此 key 非贪婪、value 取到最后一个 ]。
        if (!line.startsWith("[")) return null
        val keyEnd = line.indexOf("]:")
        if (keyEnd <= 1) return null
        val key = line.substring(1, keyEnd)
        val rest = line.substring(keyEnd + 2).trim()
        val value = if (rest.startsWith("[") && rest.endsWith("]")) {
            rest.substring(1, rest.length - 1)
        } else {
            rest
        }
        return key to value
    }

    private fun parsePropFileLine(line: String): Pair<String, String>? {
        val t = line.trim()
        if (t.isEmpty() || t.startsWith("#")) return null
        val eq = t.indexOf('=')
        if (eq <= 0) return null
        val key = t.substring(0, eq).trim()
        var value = t.substring(eq + 1).trim()
        if ((value.startsWith("\"") && value.endsWith("\"")) ||
            (value.startsWith("'") && value.endsWith("'"))
        ) {
            value = value.substring(1, value.length - 1)
        }
        return key to value
    }

    private fun parseMountLine(line: String): MountRow? {
        val p = line.split("\\s+".toRegex())
        if (p.size < 4) return null
        return MountRow(p[0], unescapeMount(p[1]), p[2], p[3])
    }

    private fun unescapeMount(s: String): String =
        s.replace("\\040", " ").replace("\\011", "\t")

    private fun parseDfLine(line: String): DfRow? {
        val p = line.trim().split("\\s+".toRegex())
        if (p.size < 6) return null
        // 跳过表头
        if (p[0].startsWith("Filesystem", ignoreCase = true)) return null
        val total = p[1].toLongOrNull() ?: return null
        val used = p[2].toLongOrNull() ?: return null
        val avail = p[3].toLongOrNull() ?: return null
        return DfRow(p[5], total, used, avail)
    }

    private fun parseByNameLine(line: String): Pair<String, String>? {
        if (!line.contains("->")) return null
        val arrow = line.indexOf("->")
        val left = line.substring(0, arrow).trim().split("\\s+".toRegex())
        val right = line.substring(arrow + 2).trim()
        val name = left.lastOrNull()?.substringAfterLast('/') ?: return null
        val target = right.substringAfterLast('/')
        if (name.isEmpty() || target.isEmpty()) return null
        return name to target
    }

    private fun parseFileLine(line: String, root: String?): FileEntry? {
        if (!line.contains(SEP)) return null
        val p = line.split(SEP)
        if (p.size < 6) return null
        val path = p[0]
        if (path.isBlank()) return null
        return FileEntry(
            path = path,
            size = p[1].toLongOrNull() ?: 0L,
            mtimeSec = p[2].toLongOrNull() ?: 0L,
            mode = p[3].takeIf { it.isNotBlank() },
            uid = p[4].takeIf { it.isNotBlank() },
            gid = p[5].takeIf { it.isNotBlank() },
            selinuxContext = p.getOrNull(6)?.takeIf { it.isNotBlank() },
            partition = root
        )
    }

    private fun partitionKeyFromPropPath(path: String?): String {
        if (path == null) return "unknown"
        val segs = path.trimStart('/').split('/').filter { it.isNotEmpty() }
        if (segs.isEmpty()) return "root"
        // /system/system/build.prop 仍归属 system。
        if (segs[0] == "system" && segs.getOrNull(1) == "system") return "system"
        return segs[0]
    }

    private fun buildPartitions(
        mounts: List<MountRow>,
        df: Map<String, DfRow>,
        byName: Map<String, String>
    ): List<PartitionInfo> {
        // 同一分区可能有多个挂载点（overlay/bind），按短名保留路径最短的真实挂载。
        val bestByNameTarget = byName.values.toSet()
        val merged = LinkedHashMap<String, PartitionInfo>()

        for (m in mounts) {
            if (m.mountPoint.startsWith("/apex")) continue
            if (m.fsType in setOf("tmpfs", "proc", "sysfs", "devpts", "selinuxfs", "cgroup", "cgroup2", "pstore", "tracefs", "debugfs", "bpf", "configfs", "fusectl", "mqueue", "devtmpfs", "securityfs", "ramfs")) continue
            val short = shortPartitionName(m.mountPoint) ?: continue
            val d = df[m.mountPoint]
            val blockBase = m.device.substringAfterLast('/')
            val matchedByName = byName.entries.firstOrNull { (_, target) ->
                target == blockBase || blockBase.contains(target)
            }?.key ?: if (blockBase in bestByNameTarget) blockBase else null

            val info = PartitionInfo(
                name = short,
                mountPoint = m.mountPoint,
                fsType = m.fsType,
                blockDevice = m.device,
                totalKb = d?.totalKb,
                usedKb = d?.usedKb,
                availKb = d?.availKb,
                readOnly = m.options.split(",").contains("ro"),
                byName = matchedByName
            )
            val existing = merged[short]
            if (existing == null || m.mountPoint.length < existing.mountPoint.length) {
                merged[short] = info
            }
        }
        return merged.values.sortedBy { it.name }
    }

    private fun shortPartitionName(mountPoint: String): String? {
        if (mountPoint == "/") return "root"
        val segs = mountPoint.trim('/').split('/').filter { it.isNotEmpty() }
        if (segs.isEmpty()) return null
        // /mnt/vendor/mi_ext、/mnt/vendor/mi_ext/... 形式
        if (segs[0] == "mnt" && segs.size >= 3 && segs[1] == "vendor") {
            return segs[2].takeIf { it in KNOWN_PARTS }
        }
        val last = segs.last()
        if (last in KNOWN_PARTS) return last
        val first = segs.first()
        if (first in KNOWN_PARTS) return first
        return null
    }
}

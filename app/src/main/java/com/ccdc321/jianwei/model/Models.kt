package com.ccdc321.jianwei.model

import kotlinx.serialization.Serializable

/** 快照数据结构版本；后续字段演进时用于迁移。 */
const val SNAPSHOT_SCHEMA_VERSION = 1

/** 默认扫描的只读系统分区挂载点（MIX Fold 3 / 高通平台动态分区口径）。 */
val DEFAULT_FILE_ROOTS = listOf(
    "/system",
    "/vendor",
    "/product",
    "/system_ext",
    "/odm",
    "/system_dlkm",
    "/vendor_dlkm",
    "/mi_ext"
)

@Serializable
data class SnapshotOptions(
    val includePackages: Boolean = true,
    val includeProps: Boolean = true,
    val includePartitions: Boolean = true,
    /** 是否递归采集文件元数据（较慢，且文件清单可能较大）。 */
    val scanFiles: Boolean = false,
    val fileRoots: List<String> = DEFAULT_FILE_ROOTS,
    val note: String = ""
)

@Serializable
data class BuildPartitionInfo(
    val name: String,
    val fingerprint: String? = null,
    val timeMs: Long = 0L
)

@Serializable
data class DeviceInfo(
    val brand: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val device: String = "",
    /** ro.product.marketname，如 Xiaomi MIX Fold 3。 */
    val marketName: String? = null,
    val androidRelease: String = "",
    val sdkInt: Int = 0,
    val securityPatch: String? = null,
    val fingerprint: String? = null,
    val buildId: String? = null,
    /** ro.build.display.id，设置里的展示版本号。 */
    val displayId: String? = null,
    val incremental: String? = null,
    /** HyperOS/MIUI 定制增量号，如 4.0.100.1_By_CoCoV61G.XEQCNXM。 */
    val custIncremental: String? = null,
    /** ro.mi.os.version.name，如 OS4.0。 */
    val hyperOsVersion: String? = null,
    /** ro.miui.ui.version.name，如 V816。 */
    val miuiVersionName: String? = null,
    /** ro.modversion，部分 ROM 的第三方版本标记。 */
    val modVersion: String? = null,
    val kernelVersion: String? = null,
    /** /proc/version 完整工具链信息（可能需要 root 才能读取）。 */
    val kernelFull: String? = null,
    val radioVersion: String? = null,
    val bootloader: String? = null,
    val hardware: String? = null,
    val buildType: String? = null,
    val tags: String? = null,
    val buildTimeMs: Long = 0L,
    val socModel: String? = null,
    val supportedAbis: List<String> = emptyList(),
    /** API 29+ 公开接口返回的各分区指纹/构建时间，免 root。 */
    val buildPartitions: List<BuildPartitionInfo> = emptyList(),
    val collectedAt: Long = 0L
)

@Serializable
data class PartitionInfo(
    /** 由挂载点/by-name 推导出的短名，如 system、vendor_dlkm。 */
    val name: String,
    val mountPoint: String,
    val fsType: String = "",
    val blockDevice: String = "",
    val totalKb: Long? = null,
    val usedKb: Long? = null,
    val availKb: Long? = null,
    val readOnly: Boolean? = null,
    /** /dev/block/by-name 中对应的逻辑分区名（尽力匹配，可能为空）。 */
    val byName: String? = null
)

@Serializable
data class FileEntry(
    val path: String,
    val size: Long,
    val mtimeSec: Long,
    /** 八进制权限位，如 644。 */
    val mode: String? = null,
    val uid: String? = null,
    val gid: String? = null,
    val selinuxContext: String? = null,
    /** 所属扫描根/分区，如 /product。 */
    val partition: String? = null,
    /** 预留：小文件内容哈希；v0.1 默认不逐文件计算。 */
    val sha256: String? = null
)

@Serializable
data class PackageInfo(
    val packageName: String,
    val versionName: String? = null,
    val versionCode: Long = 0L,
    val firstInstallTime: Long = 0L,
    val lastUpdateTime: Long = 0L,
    val isSystem: Boolean = false,
    val enabled: Boolean = true
)

@Serializable
data class Snapshot(
    val schemaVersion: Int = SNAPSHOT_SCHEMA_VERSION,
    val id: String,
    val label: String,
    val note: String = "",
    val createdAt: Long,
    val rootAvailable: Boolean = false,
    val options: SnapshotOptions = SnapshotOptions(),
    val device: DeviceInfo = DeviceInfo(),
    /** 全量 getprop 键值。 */
    val props: Map<String, String> = emptyMap(),
    /** 各分区 build.prop，键为分区短名。 */
    val partitionProps: Map<String, Map<String, String>> = emptyMap(),
    val partitions: List<PartitionInfo> = emptyList(),
    val packages: List<PackageInfo> = emptyList(),
    val files: List<FileEntry> = emptyList(),
    /** 应用列表是否被 ROM 隐私管控拦截（典型：HyperOS MIUIOP 10022）。 */
    val packageAccessLimited: Boolean = false,
    /** 应用列表是否来自 root shell 兜底枚举（通常只有包名/versionCode）。 */
    val packagesFromRootShell: Boolean = false,
    val warnings: List<String> = emptyList()
)

/** 快照列表页使用的轻量索引项，避免每次解析整个大 JSON。 */
@Serializable
data class SnapshotMeta(
    val id: String,
    val label: String,
    val createdAt: Long,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val rootAvailable: Boolean,
    val packageCount: Int,
    val fileCount: Int,
    val partitionCount: Int
)

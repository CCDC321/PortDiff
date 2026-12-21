package com.ccdc321.jianwei.model

import kotlinx.serialization.Serializable

/** 快照数据结构版本；后续字段演进时用于迁移。 */
const val SNAPSHOT_SCHEMA_VERSION = 2

/** 对外 JSON 封装格式名与格式版本（与内部模型 schemaVersion 区分）。 */
const val SNAPSHOT_FORMAT = "jianwei-snapshot"
const val SNAPSHOT_FORMAT_VERSION = 2
const val APP_VERSION_NAME = "0.2.1"

/** 用户可见文件目录（Root 文件扫描/下载整理用）。 */
val USER_FILE_ROOTS = listOf(
    "/storage/emulated/0/Download",
    "/storage/emulated/0/Documents",
    "/storage/emulated/0/Android/media"
)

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
    /** 是否采集四大组件、权限和 native 库列表（应用对比更细，但存档会变大）。 */
    val includeComponents: Boolean = true,
    /** 是否递归采集文件元数据（较慢，且文件清单可能较大）。 */
    val scanFiles: Boolean = false,
    val fileRoots: List<String> = DEFAULT_FILE_ROOTS,
    /** 是否额外扫描下载/文档/媒体等用户目录（通常需要 Root 才能读全）。 */
    val includeUserFiles: Boolean = false,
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

/** 应用清单中的可分析组件；仅记录类名/库名，不读取组件内容。 */
@Serializable
data class AppComponents(
    val activities: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    val receivers: List<String> = emptyList(),
    val providers: List<String> = emptyList(),
    val nativeLibs: List<String> = emptyList(),
    val permissions: List<String> = emptyList()
)

@Serializable
data class PackageInfo(
    val packageName: String,
    /** 系统界面显示的应用名（可能是中文资源）；root shell 兜底时为空。 */
    val label: String? = null,
    val versionName: String? = null,
    val versionCode: Long = 0L,
    val firstInstallTime: Long = 0L,
    val lastUpdateTime: Long = 0L,
    val isSystem: Boolean = false,
    val enabled: Boolean = true,
    /** APK 与 split APK 路径。 */
    val sourceDirs: List<String> = emptyList(),
    /** StorageStats 口径：APK/资源占用（字节）。 */
    val apkBytes: Long? = null,
    /** StorageStats 口径：应用数据占用（字节，不含缓存）。 */
    val dataBytes: Long? = null,
    val cacheBytes: Long? = null,
    /** 外部存储 Android/data、obb、media 等估算占用（字节，可能需 Root 实时统计）。 */
    val externalBytes: Long? = null,
    /** 四大组件、权限与 native 库；旧 JSON 或关闭组件采集时为 null。 */
    val components: AppComponents? = null
) {
    /** 已采集到的总占用；未知项按 0 处理，全部未知时为 null。 */
    val totalBytes: Long?
        get() {
            val parts = listOfNotNull(apkBytes, dataBytes, cacheBytes, externalBytes)
            return if (parts.isEmpty()) null else parts.sum()
        }
}

/** 应用详情中单个存储路径的实时占用（按需通过 Root du 计算）。 */
@Serializable
data class AppPathSize(
    val path: String,
    val category: String,
    val exists: Boolean = true,
    val bytes: Long? = null,
    val error: String? = null
)

@Serializable
data class Snapshot(
    /** 封装格式标识，导入时用于识别是不是鉴微快照。 */
    val format: String = SNAPSHOT_FORMAT,
    /** 对外格式版本；未来发生不兼容结构调整时递增并写迁移。 */
    val formatVersion: Int = SNAPSHOT_FORMAT_VERSION,
    /** 生成该 JSON 的 App 版本名，仅用于展示/排查。 */
    val appVersion: String? = APP_VERSION_NAME,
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
    val partitionCount: Int,
    /** 索引结构版本；旧索引缺少新增字段时用于触发重建。 */
    val metaVersion: Int = 1,
    /** 从定制版本属性解析出的短版本，如 CoCoV63。 */
    val romTag: String? = null,
    /** 完整定制增量号，如 4.0.100.1_By_CoCoV63.XEQCNXM。 */
    val custIncremental: String? = null,
    /** 系统展示版本/官方增量号兜底。 */
    val displayVersion: String? = null,
    /** 市场名称，如 Xiaomi MIX Fold 3。 */
    val marketName: String? = null
)

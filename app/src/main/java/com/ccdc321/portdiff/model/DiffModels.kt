package com.ccdc321.portdiff.model

import kotlinx.serialization.Serializable

@Serializable
enum class ChangeKind { ADDED, REMOVED, MODIFIED }

@Serializable
data class FieldChange(
    val field: String,
    val oldValue: String?,
    val newValue: String?
)

@Serializable
data class PropChange(
    val key: String,
    val kind: ChangeKind,
    val oldValue: String? = null,
    val newValue: String? = null,
    /** 归属分区；全局 getprop 为 "all"。 */
    val source: String = "all"
)

@Serializable
data class PartitionChange(
    val mountPoint: String,
    val name: String,
    val kind: ChangeKind,
    val oldUsedKb: Long? = null,
    val newUsedKb: Long? = null,
    val oldTotalKb: Long? = null,
    val newTotalKb: Long? = null,
    val fsTypeChanged: Boolean = false,
    val oldFsType: String? = null,
    val newFsType: String? = null,
    val readOnlyChanged: Boolean = false
) {
    val usedDeltaKb: Long?
        get() = if (oldUsedKb != null && newUsedKb != null) newUsedKb - oldUsedKb else null
}

@Serializable
data class PackageChange(
    val packageName: String,
    val kind: ChangeKind,
    val oldVersionName: String? = null,
    val newVersionName: String? = null,
    val oldVersionCode: Long? = null,
    val newVersionCode: Long? = null,
    val oldSystem: Boolean? = null,
    val newSystem: Boolean? = null
)

@Serializable
data class FileChange(
    val path: String,
    val partition: String? = null,
    val kind: ChangeKind,
    val oldSize: Long? = null,
    val newSize: Long? = null,
    val oldMode: String? = null,
    val newMode: String? = null,
    val oldContext: String? = null,
    val newContext: String? = null,
    val oldMtime: Long? = null,
    val newMtime: Long? = null,
    val sizeChanged: Boolean = false,
    val modeChanged: Boolean = false,
    val contextChanged: Boolean = false,
    val mtimeChanged: Boolean = false,
    val hashChanged: Boolean = false,
    /** 仅 mtime 不同（常见于整包重刷的构建时间戳），大小/权限/上下文均未变。 */
    val timestampOnly: Boolean = false
)

@Serializable
data class DiffSummary(
    val deviceFields: Int = 0,
    val propsAdded: Int = 0,
    val propsRemoved: Int = 0,
    val propsModified: Int = 0,
    val partitionsAdded: Int = 0,
    val partitionsRemoved: Int = 0,
    val partitionsSizeChanged: Int = 0,
    val packagesAdded: Int = 0,
    val packagesRemoved: Int = 0,
    val packagesUpdated: Int = 0,
    val filesAdded: Int = 0,
    val filesRemoved: Int = 0,
    val filesContentModified: Int = 0,
    val filesTimestampOnly: Int = 0
) {
    val totalChanges: Int
        get() = deviceFields + propsAdded + propsRemoved + propsModified +
            partitionsAdded + partitionsRemoved + partitionsSizeChanged +
            packagesAdded + packagesRemoved + packagesUpdated +
            filesAdded + filesRemoved + filesContentModified + filesTimestampOnly
}

@Serializable
data class SnapshotDiff(
    val oldId: String,
    val newId: String,
    val oldLabel: String,
    val newLabel: String,
    val createdAt: Long,
    val oldCreatedAt: Long,
    val newCreatedAt: Long,
    val summary: DiffSummary,
    val deviceChanges: List<FieldChange> = emptyList(),
    val propChanges: List<PropChange> = emptyList(),
    val partitionChanges: List<PartitionChange> = emptyList(),
    val packageChanges: List<PackageChange> = emptyList(),
    val fileChanges: List<FileChange> = emptyList()
)

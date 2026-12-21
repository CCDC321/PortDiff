package com.ccdc321.jianwei.ui

import com.ccdc321.jianwei.model.RomLabels
import com.ccdc321.jianwei.model.Snapshot
import com.ccdc321.jianwei.model.SnapshotMeta

/**
 * 快照在列表、详情、对比页中的统一命名规则。
 *
 * 自动生成的旧标题可能是“机型 Android 版本 · 时间”，新版本只保留时间；
 * 这些都不应被当成用户备注。界面主标题优先用户输入，其次 ROM 短标签。
 */
object SnapshotLabels {
    private val legacyAutoLabel = Regex(
        """^.*\sAndroid\s+\d+(?:\.\d+)*.*[·•]\s*\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}.*$"""
    )
    private val dateOnlyLabel = Regex(
        """^\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}(?::\d{2})?$"""
    )

    fun isAutoLabel(label: String?): Boolean {
        val value = label?.trim().orEmpty()
        return value.isBlank() ||
            legacyAutoLabel.matches(value) ||
            dateOnlyLabel.matches(value)
    }

    fun shortTag(meta: SnapshotMeta): String? =
        meta.romTag?.takeIf { it.isNotBlank() }
            ?: RomLabels.extract(meta.custIncremental)
            ?: RomLabels.extract(meta.displayVersion)

    fun shortTag(snapshot: Snapshot): String? =
        RomLabels.shortTag(snapshot.device)

    fun userLabel(label: String?): String? =
        label?.trim()?.takeUnless { isAutoLabel(it) }

    fun title(meta: SnapshotMeta): String {
        userLabel(meta.label)?.let { return it }
        return shortTag(meta)
            ?: meta.custIncremental?.takeIf { it.isNotBlank() }
            ?: meta.displayVersion?.takeIf { it.isNotBlank() }
            ?: "未命名快照"
    }

    fun title(snapshot: Snapshot): String {
        userLabel(snapshot.label)?.let { return it }
        return shortTag(snapshot)
            ?: RomLabels.fullVersion(snapshot.device)
            ?: "未命名快照"
    }

    fun compareTitle(
        snapshotId: String?,
        snapshot: Snapshot?,
        fallbackLabel: String?
    ): String {
        if (snapshotId == LIVE_SNAPSHOT_ID) return "当前系统（未保存）"
        snapshot?.let { return title(it) }
        userLabel(fallbackLabel)?.let { return it }
        return RomLabels.extract(fallbackLabel) ?: "系统快照"
    }
}

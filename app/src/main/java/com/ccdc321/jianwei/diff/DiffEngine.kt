package com.ccdc321.jianwei.diff

import com.ccdc321.jianwei.model.ChangeKind
import com.ccdc321.jianwei.model.ComponentNameChange
import com.ccdc321.jianwei.model.DiffSummary
import com.ccdc321.jianwei.model.PackageComponentDiff
import com.ccdc321.jianwei.model.FieldChange
import com.ccdc321.jianwei.model.FileChange
import com.ccdc321.jianwei.model.PackageChange
import com.ccdc321.jianwei.model.PartitionChange
import com.ccdc321.jianwei.model.PropChange
import com.ccdc321.jianwei.model.Snapshot
import com.ccdc321.jianwei.model.SnapshotDiff

object DiffEngine {

    fun diff(old: Snapshot, new: Snapshot): SnapshotDiff {
        val deviceChanges = diffDevice(old, new)
        val propChanges = diffProps(old, new)
        val partitionChanges = diffPartitions(old, new)
        val packageChanges = diffPackages(old, new)
        val fileChanges = diffFiles(old, new)

        var pAdd = 0; var pRem = 0; var pMod = 0
        partitionChanges.forEach {
            when (it.kind) {
                ChangeKind.ADDED -> pAdd++
                ChangeKind.REMOVED -> pRem++
                ChangeKind.MODIFIED -> pMod++
            }
        }

        var pkgAdd = 0; var pkgRem = 0; var pkgUpd = 0
        packageChanges.forEach {
            when (it.kind) {
                ChangeKind.ADDED -> pkgAdd++
                ChangeKind.REMOVED -> pkgRem++
                ChangeKind.MODIFIED -> pkgUpd++
            }
        }

        var fAdd = 0; var fRem = 0; var fContent = 0; var fTimeOnly = 0
        fileChanges.forEach {
            when (it.kind) {
                ChangeKind.ADDED -> fAdd++
                ChangeKind.REMOVED -> fRem++
                ChangeKind.MODIFIED -> {
                    if (it.timestampOnly) fTimeOnly++ else fContent++
                }
            }
        }

        val summary = DiffSummary(
            deviceFields = deviceChanges.size,
            propsAdded = propChanges.count { it.kind == ChangeKind.ADDED },
            propsRemoved = propChanges.count { it.kind == ChangeKind.REMOVED },
            propsModified = propChanges.count { it.kind == ChangeKind.MODIFIED },
            partitionsAdded = pAdd,
            partitionsRemoved = pRem,
            partitionsSizeChanged = pMod,
            packagesAdded = pkgAdd,
            packagesRemoved = pkgRem,
            packagesUpdated = pkgUpd,
            filesAdded = fAdd,
            filesRemoved = fRem,
            filesContentModified = fContent,
            filesTimestampOnly = fTimeOnly
        )

        return SnapshotDiff(
            oldId = old.id,
            newId = new.id,
            oldLabel = old.label,
            newLabel = new.label,
            createdAt = System.currentTimeMillis(),
            oldCreatedAt = old.createdAt,
            newCreatedAt = new.createdAt,
            summary = summary,
            deviceChanges = deviceChanges,
            propChanges = propChanges,
            partitionChanges = partitionChanges,
            packageChanges = packageChanges,
            fileChanges = fileChanges
        )
    }

    private fun diffDevice(old: Snapshot, new: Snapshot): List<FieldChange> {
        val o = old.device
        val n = new.device
        val fmt: (Long) -> String? = { t ->
            if (t <= 0L) null
            else java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(java.util.Date(t))
        }
        val fields = mutableListOf(
            "品牌" to (o.brand to n.brand),
            "型号" to (o.model to n.model),
            "市场名称" to (o.marketName to n.marketName),
            "设备代号" to (o.device to n.device),
            "Android 版本" to (o.androidRelease to n.androidRelease),
            "SDK" to (o.sdkInt.toString() to n.sdkInt.toString()),
            "安全补丁" to (o.securityPatch to n.securityPatch),
            "Fingerprint" to (o.fingerprint to n.fingerprint),
            "构建号 ID" to (o.buildId to n.buildId),
            "展示版本" to (o.displayId to n.displayId),
            "增量版本" to (o.incremental to n.incremental),
            "ROM 定制版本" to (o.custIncremental to n.custIncremental),
            "HyperOS 版本" to (o.hyperOsVersion to n.hyperOsVersion),
            "MIUI 版本" to (o.miuiVersionName to n.miuiVersionName),
            "ModVersion" to (o.modVersion to n.modVersion),
            "内核" to (o.kernelVersion to n.kernelVersion),
            "基带" to (o.radioVersion to n.radioVersion),
            "Bootloader" to (o.bootloader to n.bootloader),
            "硬件平台" to (o.hardware to n.hardware),
            "构建类型" to (o.buildType to n.buildType),
            "构建标签" to (o.tags to n.tags),
            "构建时间" to (fmt(o.buildTimeMs) to fmt(n.buildTimeMs)),
            "SoC 型号" to (o.socModel to n.socModel),
            "ABI" to (o.supportedAbis.joinToString(",") to n.supportedAbis.joinToString(","))
        )

        // 免 root 的分区指纹（Build.getFingerprintedPartitions）。
        val op = o.buildPartitions.associateBy { it.name }
        val np = n.buildPartitions.associateBy { it.name }
        ((op.keys + np.keys).sorted()).forEach { name ->
            val of = op[name]?.fingerprint
            val nf = np[name]?.fingerprint
            if (of != nf) {
                fields += "分区指纹 · $name" to (of to nf)
            }
        }

        return fields.mapNotNull { (label, pair) ->
            val ov = pair.first?.takeIf { it.isNotBlank() }
            val nv = pair.second?.takeIf { it.isNotBlank() }
            if (ov != nv) FieldChange(label, ov, nv) else null
        }
    }

    private fun flattenProps(s: Snapshot): Map<String, Pair<String, String>> {
        // key = source + \u0000 + propKey，value = source to value
        val map = LinkedHashMap<String, Pair<String, String>>()
        s.props.forEach { (k, v) -> map["all\u0000$k"] = "all" to v }
        s.partitionProps.forEach { (source, kv) ->
            kv.forEach { (k, v) -> map["$source\u0000$k"] = source to v }
        }
        return map
    }

    private fun diffProps(old: Snapshot, new: Snapshot): List<PropChange> {
        val o = flattenProps(old)
        val n = flattenProps(new)
        val keys = (o.keys + n.keys).sorted()
        return keys.mapNotNull { composite ->
            val (source, key) = composite.split("\u0000", limit = 2).let { it[0] to it[1] }
            val ov = o[composite]?.second
            val nv = n[composite]?.second
            when {
                ov == null && nv != null ->
                    PropChange(key, ChangeKind.ADDED, newValue = nv, source = source)
                ov != null && nv == null ->
                    PropChange(key, ChangeKind.REMOVED, oldValue = ov, source = source)
                ov != nv ->
                    PropChange(key, ChangeKind.MODIFIED, ov, nv, source)
                else -> null
            }
        }
    }

    private fun diffPartitions(old: Snapshot, new: Snapshot): List<PartitionChange> {
        val o = old.partitions.associateBy { it.mountPoint }
        val n = new.partitions.associateBy { it.mountPoint }
        val mounts = (o.keys + n.keys).sorted()
        return mounts.mapNotNull { mp ->
            val ov = o[mp]
            val nv = n[mp]
            when {
                ov == null && nv != null -> PartitionChange(
                    mountPoint = mp, name = nv.name, kind = ChangeKind.ADDED,
                    newUsedKb = nv.usedKb, newTotalKb = nv.totalKb,
                    newFsType = nv.fsType, readOnlyChanged = false
                )
                ov != null && nv == null -> PartitionChange(
                    mountPoint = mp, name = ov.name, kind = ChangeKind.REMOVED,
                    oldUsedKb = ov.usedKb, oldTotalKb = ov.totalKb,
                    oldFsType = ov.fsType
                )
                ov != null && nv != null -> {
                    val sizeChanged = ov.usedKb != nv.usedKb || ov.totalKb != nv.totalKb
                    val fsChanged = ov.fsType != nv.fsType
                    val roChanged = ov.readOnly != nv.readOnly
                    if (sizeChanged || fsChanged || roChanged) {
                        PartitionChange(
                            mountPoint = mp,
                            name = nv.name,
                            kind = ChangeKind.MODIFIED,
                            oldUsedKb = ov.usedKb,
                            newUsedKb = nv.usedKb,
                            oldTotalKb = ov.totalKb,
                            newTotalKb = nv.totalKb,
                            fsTypeChanged = fsChanged,
                            oldFsType = ov.fsType,
                            newFsType = nv.fsType,
                            readOnlyChanged = roChanged
                        )
                    } else null
                }
                else -> null
            }
        }
    }

    private fun diffPackages(old: Snapshot, new: Snapshot): List<PackageChange> {
        val o = old.packages.associateBy { it.packageName }
        val n = new.packages.associateBy { it.packageName }
        val names = (o.keys + n.keys).sorted()
        return names.mapNotNull { pkg ->
            val ov = o[pkg]
            val nv = n[pkg]
            when {
                ov == null && nv != null -> PackageChange(
                    packageName = pkg,
                    kind = ChangeKind.ADDED,
                    newVersionName = nv.versionName,
                    newVersionCode = nv.versionCode,
                    newSystem = nv.isSystem,
                    displayLabel = nv.label
                )
                ov != null && nv == null -> PackageChange(
                    packageName = pkg,
                    kind = ChangeKind.REMOVED,
                    oldVersionName = ov.versionName,
                    oldVersionCode = ov.versionCode,
                    oldSystem = ov.isSystem,
                    displayLabel = ov.label
                )
                ov != null && nv != null -> {
                    val versionChanged = ov.versionCode != nv.versionCode ||
                        ov.versionName != nv.versionName
                    val components = diffComponents(ov.components, nv.components)
                    if (versionChanged || components != null) {
                        PackageChange(
                            packageName = pkg,
                            kind = ChangeKind.MODIFIED,
                            oldVersionName = ov.versionName,
                            newVersionName = nv.versionName,
                            oldVersionCode = ov.versionCode,
                            newVersionCode = nv.versionCode,
                            oldSystem = ov.isSystem,
                            newSystem = nv.isSystem,
                            displayLabel = nv.label ?: ov.label,
                            componentDiff = components
                        )
                    } else null
                }
                else -> null
            }
        }
    }

    private fun diffStringList(old: List<String>?, new: List<String>?): ComponentNameChange? {
        if (old == null || new == null) return null
        val oldSet = old.toSet()
        val newSet = new.toSet()
        val added = (newSet - oldSet).sorted()
        val removed = (oldSet - newSet).sorted()
        return if (added.isEmpty() && removed.isEmpty()) null
        else ComponentNameChange(added = added, removed = removed)
    }

    private fun diffComponents(
        old: com.ccdc321.jianwei.model.AppComponents?,
        new: com.ccdc321.jianwei.model.AppComponents?
    ): PackageComponentDiff? {
        // 旧快照没有组件字段时不能把“未采集”当成删除。
        if (old == null || new == null) return null
        val diff = PackageComponentDiff(
            activities = diffStringList(old.activities, new.activities),
            services = diffStringList(old.services, new.services),
            receivers = diffStringList(old.receivers, new.receivers),
            providers = diffStringList(old.providers, new.providers),
            nativeLibs = diffStringList(old.nativeLibs, new.nativeLibs),
            permissions = diffStringList(old.permissions, new.permissions)
        )
        return if (diff.totalChanged == 0) null else diff
    }

    private fun diffFiles(old: Snapshot, new: Snapshot): List<FileChange> {
        val o = old.files.associateBy { it.path }
        val n = new.files.associateBy { it.path }
        val paths = (o.keys + n.keys).sorted()
        return paths.mapNotNull { path ->
            val ov = o[path]
            val nv = n[path]
            when {
                ov == null && nv != null -> FileChange(
                    path = path, partition = nv.partition, kind = ChangeKind.ADDED,
                    newSize = nv.size, newMode = nv.mode, newContext = nv.selinuxContext,
                    newMtime = nv.mtimeSec
                )
                ov != null && nv == null -> FileChange(
                    path = path, partition = ov.partition, kind = ChangeKind.REMOVED,
                    oldSize = ov.size, oldMode = ov.mode, oldContext = ov.selinuxContext,
                    oldMtime = ov.mtimeSec
                )
                ov != null && nv != null -> {
                    val sizeChanged = ov.size != nv.size
                    val modeChanged = ov.mode != nv.mode
                    val contextChanged = ov.selinuxContext != nv.selinuxContext
                    val mtimeChanged = ov.mtimeSec != nv.mtimeSec
                    val hashChanged = ov.sha256 != null && nv.sha256 != null &&
                        ov.sha256 != nv.sha256
                    if (sizeChanged || modeChanged || contextChanged || mtimeChanged || hashChanged) {
                        val timestampOnly = mtimeChanged &&
                            !sizeChanged && !modeChanged && !contextChanged && !hashChanged
                        FileChange(
                            path = path,
                            partition = nv.partition ?: ov.partition,
                            kind = ChangeKind.MODIFIED,
                            oldSize = ov.size, newSize = nv.size,
                            oldMode = ov.mode, newMode = nv.mode,
                            oldContext = ov.selinuxContext, newContext = nv.selinuxContext,
                            oldMtime = ov.mtimeSec, newMtime = nv.mtimeSec,
                            sizeChanged = sizeChanged,
                            modeChanged = modeChanged,
                            contextChanged = contextChanged,
                            mtimeChanged = mtimeChanged,
                            hashChanged = hashChanged,
                            timestampOnly = timestampOnly
                        )
                    } else null
                }
                else -> null
            }
        }
    }
}

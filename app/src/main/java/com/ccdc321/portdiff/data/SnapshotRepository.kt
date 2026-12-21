package com.ccdc321.portdiff.data

import android.content.Context
import com.ccdc321.portdiff.model.Snapshot
import com.ccdc321.portdiff.model.SnapshotDiff
import com.ccdc321.portdiff.model.SnapshotMeta
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 快照以透明 JSON 存储：
 *   filesDir/snapshots/<id>/snapshot.json
 *   filesDir/snapshots/index.json
 * 不引入数据库与 KSP，便于直接导出、Git 存档或被 PC 端脚本解析；
 * 后续若快照数量/文件条目成为查询瓶颈，再迁移到 Room。
 */
class SnapshotRepository(context: Context) {

    private val rootDir: File = File(context.filesDir, "snapshots").apply { mkdirs() }
    private val indexFile: File = File(rootDir, "index.json")
    private val exportDir: File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    @Synchronized
    fun listMeta(): List<SnapshotMeta> {
        val cached = runCatching {
            if (indexFile.exists()) {
                json.decodeFromString<List<SnapshotMeta>>(indexFile.readText())
            } else null
        }.getOrNull()

        if (cached != null) return cached.sortedByDescending { it.createdAt }

        // 索引缺失/损坏时从各快照重建。
        val rebuilt = rootDir.listFiles { f -> f.isDirectory }?.mapNotNull { dir ->
            runCatching {
                val f = File(dir, "snapshot.json")
                if (!f.exists()) return@runCatching null
                toMeta(json.decodeFromString<Snapshot>(f.readText()))
            }.getOrNull()
        } ?: emptyList()
        writeIndex(rebuilt)
        return rebuilt.sortedByDescending { it.createdAt }
    }

    @Synchronized
    fun save(snapshot: Snapshot) {
        val dir = File(rootDir, snapshot.id).apply { mkdirs() }
        File(dir, "snapshot.json").writeText(json.encodeToString(snapshot))
        val metas = listMeta().filterNot { it.id == snapshot.id } + toMeta(snapshot)
        writeIndex(metas)
    }

    fun load(id: String): Snapshot? = runCatching {
        val f = File(rootDir, "$id/snapshot.json")
        if (!f.exists()) null else json.decodeFromString<Snapshot>(f.readText())
    }.getOrNull()

    @Synchronized
    fun delete(id: String) {
        File(rootDir, id).deleteRecursively()
        writeIndex(listMeta().filterNot { it.id == id })
    }

    fun exportDiff(diff: SnapshotDiff): File {
        val file = File(exportDir, "portdiff_${diff.oldId}_vs_${diff.newId}.json")
        file.writeText(json.encodeToString(diff))
        return file
    }

    fun exportHtml(html: String, oldId: String, newId: String): File {
        val file = File(exportDir, "portdiff_${oldId}_vs_${newId}.html")
        file.writeText(html)
        return file
    }

    fun exportSnapshot(snapshot: Snapshot): File {
        val file = File(exportDir, "snapshot_${snapshot.id}.json")
        file.writeText(json.encodeToString(snapshot))
        return file
    }

    fun exportDir(): File = exportDir

    private fun writeIndex(metas: List<SnapshotMeta>) {
        runCatching { indexFile.writeText(json.encodeToString(metas)) }
    }

    private fun toMeta(s: Snapshot): SnapshotMeta = SnapshotMeta(
        id = s.id,
        label = s.label,
        createdAt = s.createdAt,
        model = s.device.model,
        androidRelease = s.device.androidRelease,
        sdkInt = s.device.sdkInt,
        rootAvailable = s.rootAvailable,
        packageCount = s.packages.size,
        fileCount = s.files.size,
        partitionCount = s.partitions.size
    )
}

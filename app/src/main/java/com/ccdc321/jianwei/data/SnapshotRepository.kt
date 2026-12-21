package com.ccdc321.jianwei.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.ccdc321.jianwei.model.RomLabels
import com.ccdc321.jianwei.model.Snapshot
import com.ccdc321.jianwei.model.SnapshotDiff
import com.ccdc321.jianwei.model.SnapshotMeta
import kotlinx.serialization.encodeToString
import java.io.File

/**
 * 快照以透明 JSON 存储：
 *   filesDir/snapshots/<id>/snapshot.json
 *   filesDir/snapshots/index.json
 * 不引入数据库与 KSP，便于直接导出、Git 存档或被 PC 端脚本解析；
 * 后续若快照数量/文件条目成为查询瓶颈，再迁移到 Room。
 */
class SnapshotRepository(context: Context) {

    companion object {
        private const val CURRENT_META_VERSION = 2
    }

    private val appContext: Context = context.applicationContext
    private val rootDir: File = File(appContext.filesDir, "snapshots").apply { mkdirs() }
    private val indexFile: File = File(rootDir, "index.json")
    private val exportDir: File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "exports").apply { mkdirs() }

    private val json = SnapshotCompat.json

    @Synchronized
    fun listMeta(): List<SnapshotMeta> {
        val cached = runCatching {
            if (indexFile.exists()) {
                json.decodeFromString<List<SnapshotMeta>>(indexFile.readText())
            } else null
        }.getOrNull()

        if (cached != null && cached.all { it.metaVersion >= CURRENT_META_VERSION }) {
            return cached.sortedByDescending { it.createdAt }
        }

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

    /** 导入一段快照 JSON；相同 id 视为同一份快照并覆盖更新。 */
    @Synchronized
    fun importJson(text: String): ParsedSnapshot {
        val parsed = SnapshotCompat.parse(text)
        save(parsed.snapshot)
        return parsed
    }

    /** 从 SAF 选中的 Uri 读取并导入。 */
    fun importUri(uri: Uri): ParsedSnapshot {
        val text = appContext.contentResolver.openInputStream(uri)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        } ?: error("无法读取所选文件")
        return importJson(text)
    }

    /**
     * 扫描公共“下载/DiffLens”目录中本应用导出的 JSON（MediaStore 可见部分）。
     * Root 场景下跨应用放入的文件可由调用方先复制到本目录或通过 SAF 选择。
     */
    fun scanPublicDownloads(): List<ParsedSnapshot> {
        val texts = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME)
            val selection =
                "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND " +
                    "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
            appContext.contentResolver.query(
                collection,
                projection,
                selection,
                arrayOf("%${ExportStore.PUBLIC_DIR}%", "%.json"),
                "${MediaStore.Downloads.DATE_MODIFIED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val uri = Uri.withAppendedPath(collection, id.toString())
                    runCatching {
                        appContext.contentResolver.openInputStream(uri)?.use { input ->
                            texts += input.readBytes().toString(Charsets.UTF_8)
                        }
                    }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS
                ),
                ExportStore.PUBLIC_DIR
            )
            dir.listFiles { f -> f.isFile && f.extension.equals("json", true) }
                ?.sortedByDescending { it.lastModified() }
                ?.forEach { runCatching { texts += it.readText() } }
        }

        return texts.mapNotNull { runCatching { importJson(it) }.getOrNull() }
    }

    fun exportDiff(diff: SnapshotDiff): File {
        val file = File(exportDir, "jianwei_${diff.oldId}_vs_${diff.newId}.json")
        file.writeText(json.encodeToString(diff))
        return file
    }

    fun exportHtml(html: String, oldId: String, newId: String): File {
        val file = File(exportDir, "jianwei_${oldId}_vs_${newId}.html")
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
        partitionCount = s.partitions.size,
        metaVersion = CURRENT_META_VERSION,
        romTag = RomLabels.shortTag(s.device),
        custIncremental = RomLabels.fullVersion(s.device),
        displayVersion = s.device.displayId ?: s.device.incremental,
        marketName = s.device.marketName
    )
}

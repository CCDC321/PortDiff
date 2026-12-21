package com.ccdc321.jianwei.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * 把快照写到用户可见的公共下载目录：下载/DiffLens/。
 * API 29+ 通过 MediaStore，无需存储权限；API 26-28 直接写公共 Download（需旧版存储权限）。
 */
object ExportStore {

    const val PUBLIC_DIR = "DiffLens"

    fun saveToDownloads(context: Context, fileName: String, content: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStore(context, fileName, content)
        } else {
            saveLegacy(fileName, content)
        }
    }

    private fun saveViaMediaStore(context: Context, fileName: String, content: String): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS + File.separator + PUBLIC_DIR
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values)
            ?: error("无法创建下载目录文件（MediaStore insert 失败）")
        resolver.openOutputStream(uri, "w")?.use { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        } ?: error("无法写入下载文件")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        runCatching { resolver.update(uri, values, null, null) }
        return "下载/$PUBLIC_DIR/$fileName"
    }

    private fun saveLegacy(fileName: String, content: String): String {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            PUBLIC_DIR
        )
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, fileName)
        file.writeText(content, Charsets.UTF_8)
        return file.absolutePath
    }
}

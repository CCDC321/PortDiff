package com.ccdc321.jianwei.collect

import com.ccdc321.jianwei.model.AppPathSize
import com.ccdc321.jianwei.root.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 按需实时统计某个 App 的多份存储路径占用。
 * 普通应用无权遍历 /data/data/<other> 与 Android/data，因此这里走已解析的 Root su + du。
 */
object AppPathProbe {

    private const val MARK = "@@JW_PATH@@"

    suspend fun probe(
        packageName: String,
        sourceDirs: List<String>,
        rootAvailable: Boolean
    ): List<AppPathSize> = withContext(Dispatchers.IO) {
        val targets = linkedMapOf<String, String>()
        sourceDirs.forEachIndexed { i, p ->
            if (p.isNotBlank()) targets["APK / Split ${i + 1}"] = p
        }
        targets["内部数据 /data/data"] = "/data/data/$packageName"
        targets["设备保护数据 user_de"] = "/data/user_de/0/$packageName"
        targets["外部数据 Android/data"] = "/storage/emulated/0/Android/data/$packageName"
        targets["OBB 数据包"] = "/storage/emulated/0/Android/obb/$packageName"
        targets["外部媒体 Android/media"] = "/storage/emulated/0/Android/media/$packageName"

        if (!rootAvailable) {
            return@withContext targets.map { (cat, path) ->
                AppPathSize(category = cat, path = path, exists = java.io.File(path).exists(), bytes = null)
            }
        }

        val script = buildString {
            targets.forEach { (cat, rawPath) ->
                val path = shellQuote(rawPath)
                val c = shellQuote(cat)
                appendLine("if [ -e $path ]; then")
                appendLine("  JW_KB=\$(du -sk $path 2>/dev/null | awk '{print \$1}')")
                appendLine("  echo \"$MARK$c\t$rawPath\t\${JW_KB:-0}\"")
                appendLine("else")
                appendLine("  echo \"$MARK$c\t$rawPath\tMISSING\"")
                appendLine("fi")
            }
        }

        val result = Shell.exec(script, asRoot = true, timeoutSec = 120L)
        val parsed = result.stdout.lineSequence()
            .filter { it.startsWith(MARK) }
            .mapNotNull { line ->
                val body = line.removePrefix(MARK)
                val parts = body.split('\t')
                if (parts.size < 3) return@mapNotNull null
                val cat = parts[0]
                val path = parts[1]
                val value = parts[2].trim()
                if (value == "MISSING") {
                    AppPathSize(path = path, category = cat, exists = false, bytes = 0L)
                } else {
                    AppPathSize(
                        path = path,
                        category = cat,
                        exists = true,
                        bytes = value.toLongOrNull()?.times(1024L)
                    )
                }
            }
            .toList()

        // du 没输出时（授权失效/超时）保留路径并附带错误，避免 UI 一直转圈无反馈。
        if (parsed.isEmpty()) {
            targets.map { (cat, path) ->
                AppPathSize(
                    path = path,
                    category = cat,
                    bytes = null,
                    error = result.stderr.take(200).ifBlank { "root du 无输出" }
                )
            }
        } else {
            val byPath = parsed.associateBy { it.path }
            targets.map { (cat, path) -> byPath[path] ?: AppPathSize(path, cat, bytes = null) }
        }
    }

    private fun shellQuote(s: String): String =
        "'" + s.replace("'", "'\\''") + "'"
}

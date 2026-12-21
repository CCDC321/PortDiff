package com.ccdc321.jianwei.data

import com.ccdc321.jianwei.model.SNAPSHOT_FORMAT_VERSION
import com.ccdc321.jianwei.model.Snapshot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

data class ParsedSnapshot(
    val snapshot: Snapshot,
    val warnings: List<String> = emptyList(),
    val sourceFormatVersion: Int = 1
)

/**
 * 快照 JSON 版本兼容入口。
 *
 * 策略：
 *  - kotlinx 反序列化开启 ignoreUnknownKeys：新版多出的字段被旧版忽略，旧版不会崩；
 *  - 所有新增字段都必须有默认值：新版可读旧版 JSON；
 *  - formatVersion 跨度较大或发生字段重命名时，在这里做显式迁移；
 *  - 来自更新主版本的 JSON 仍尝试解析，但提示部分信息可能被忽略。
 */
object SnapshotCompat {

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
        isLenient = true
    }

    fun parse(text: String): ParsedSnapshot {
        val trimmed = text.trimStart()
        require(trimmed.startsWith("{")) { "不是有效的快照 JSON 文件" }

        val element = json.parseToJsonElement(trimmed)
        val obj = element as? JsonObject
        val formatVersion = (obj?.get("formatVersion") as? JsonPrimitive)?.intOrNull
            ?: (obj?.get("schemaVersion") as? JsonPrimitive)?.intOrNull
            ?: 1
        val format = (obj?.get("format") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

        val warnings = mutableListOf<String>()
        if (format != null && format != "jianwei-snapshot") {
            warnings += "文件格式标识为 $format，已尝试按鉴微快照解析。"
        }
        if (formatVersion > SNAPSHOT_FORMAT_VERSION) {
            warnings += "该快照来自更新的格式版本 v$formatVersion；当前版本会忽略尚不认识的新字段，建议升级鉴微后查看完整信息。"
        }

        // 未来迁移示例：
        // val migrated = when { formatVersion < 3 -> migrateV2ToV3(trimmed); else -> trimmed }
        val snapshot = json.decodeFromString<Snapshot>(trimmed)
        return ParsedSnapshot(snapshot, warnings, formatVersion)
    }
}

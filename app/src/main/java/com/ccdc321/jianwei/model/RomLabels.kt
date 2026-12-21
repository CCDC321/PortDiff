package com.ccdc321.jianwei.model

/**
 * 从系统属性中提取用户真正关心的移植包版本短名。
 * 例：4.0.100.1_By_CoCoV63.XEQCNXM -> CoCoV63。
 */
object RomLabels {

    private val byPattern = Regex("""By_([^.\s/]+)""", RegexOption.IGNORE_CASE)
    private val cocoPattern = Regex("""(CoCo[ _-]?[Vv]?[0-9][A-Za-z0-9._-]*)""")
    private val namedVersionPattern =
        Regex("""\b([A-Za-z][A-Za-z0-9_-]{1,24}[Vv]\d+[A-Za-z0-9._-]*)""")

    fun shortTag(device: DeviceInfo): String? {
        val candidates = listOfNotNull(
            device.custIncremental,
            device.modVersion,
            device.incremental,
            device.displayId,
            device.fingerprint
        )
        for (text in candidates) {
            extract(text)?.let { return clean(it) }
        }
        return null
    }

    fun extract(text: String?): String? {
        if (text.isNullOrBlank()) return null
        byPattern.find(text)?.groupValues?.getOrNull(1)?.let { return it }
        cocoPattern.find(text)?.groupValues?.getOrNull(1)?.let { return it }
        namedVersionPattern.find(text)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }

    private fun clean(value: String): String =
        value.trim().trimEnd('.', '_', '-').replace(" ", "")

    /** 列表副标题使用的完整版本：优先移植定制号，其次 ROM 版本/展示号。 */
    fun fullVersion(device: DeviceInfo): String? =
        device.custIncremental?.takeIf { it.isNotBlank() }
            ?: device.modVersion?.takeIf { it.isNotBlank() }
            ?: device.displayId?.takeIf { it.isNotBlank() }
            ?: device.incremental?.takeIf { it.isNotBlank() }
}

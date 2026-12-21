package com.ccdc321.jianwei.collect

/**
 * 基于路径/扩展名的本地启发式分类。只做归类，不读取文件内容、不联网。
 * 用于文件扫描结果快速筛选“下载/视频/安装包/日志/临时文件”等。
 */
object FileClassifier {

    val categories = listOf(
        "全部", "下载/临时", "视频", "音频", "图片", "安装包", "压缩包",
        "文档", "日志", "系统库/框架", "内核/固件", "配置", "其他"
    )

    fun classify(path: String): String {
        val p = path.lowercase()
        val name = p.substringAfterLast('/')
        val ext = name.substringAfterLast('.', "").takeIf { it.isNotBlank() }

        if ("/download/" in "/$p/" || "/downloads/" in "/$p/" ||
            name.endsWith(".crdownload") || name.endsWith(".part") ||
            name.endsWith(".tmp") || name.endsWith(".temp") ||
            "/cache/" in p || "/tmp/" in p
        ) return "下载/临时"

        return when (ext) {
            "mp4", "mkv", "mov", "avi", "webm", "flv", "ts", "m4v", "3gp" -> "视频"
            "mp3", "flac", "wav", "aac", "ogg", "m4a", "opus" -> "音频"
            "jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp" -> "图片"
            "apk", "apks", "xapk", "aab", "ipa" -> "安装包"
            "zip", "rar", "7z", "tar", "gz", "xz", "bz2", "zst" -> "压缩包"
            "txt", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "md" -> "文档"
            "log", "trace", "bugreport" -> "日志"
            "so", "jar", "dex", "odex", "vdex", "oat", "art", "aar" -> "系统库/框架"
            "ko", "img", "bin", "fw", "firmware", "dtbo" -> "内核/固件"
            "prop", "xml", "conf", "cfg", "ini", "json", "rc", "fstab" -> "配置"
            else -> "其他"
        }
    }
}

package com.ccdc321.jianwei.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateTimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
private val fullTimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

fun formatDateTime(t: Long): String =
    if (t <= 0) "—" else dateTimeFmt.format(Date(t))

fun formatFullTime(t: Long): String =
    if (t <= 0) "—" else fullTimeFmt.format(Date(t))

/** KB 数值转易读容量。 */
fun formatKb(kb: Long?): String {
    if (kb == null) return "—"
    return when {
        kb >= 1024L * 1024L -> String.format(Locale.US, "%.2f GB", kb / 1024.0 / 1024.0)
        kb >= 1024L -> String.format(Locale.US, "%.1f MB", kb / 1024.0)
        else -> "$kb KB"
    }
}

fun formatBytes(bytes: Long?): String {
    if (bytes == null) return "—"
    return when {
        bytes >= 1024L * 1024L * 1024L ->
            String.format(Locale.US, "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
        bytes >= 1024L * 1024L ->
            String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

package com.ccdc321.portdiff.data

import android.content.Context

/**
 * 轻量偏好存储（SharedPreferences）。
 * Root 是用户主动开启的“进阶模式”，默认关闭，避免每次进应用都触发 su 授权弹窗。
 */
class SettingsStore(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("portdiff_settings", Context.MODE_PRIVATE)

    var rootModeEnabled: Boolean
        get() = sp.getBoolean(KEY_ROOT_MODE, false)
        set(value) = sp.edit().putBoolean(KEY_ROOT_MODE, value).apply()

    var scanFilesByDefault: Boolean
        get() = sp.getBoolean(KEY_SCAN_FILES, false)
        set(value) = sp.edit().putBoolean(KEY_SCAN_FILES, value).apply()

    companion object {
        private const val KEY_ROOT_MODE = "root_mode_enabled"
        private const val KEY_SCAN_FILES = "scan_files_by_default"
    }
}

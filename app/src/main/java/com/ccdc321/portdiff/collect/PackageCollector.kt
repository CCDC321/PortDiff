package com.ccdc321.portdiff.collect

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build
import com.ccdc321.portdiff.model.PackageInfo as PdPackageInfo

object PackageCollector {

    fun collect(context: Context): List<PdPackageInfo> {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(0)
        return apps.mapNotNull { app ->
            runCatching {
                val pi = pm.getPackageInfo(app.packageName, 0)
                PdPackageInfo(
                    packageName = app.packageName,
                    versionName = pi.versionName,
                    versionCode = versionCode(pi),
                    firstInstallTime = pi.firstInstallTime,
                    lastUpdateTime = pi.lastUpdateTime,
                    isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    enabled = app.enabled
                )
            }.getOrNull()
        }.sortedBy { it.packageName }
    }

    @Suppress("DEPRECATION")
    private fun versionCode(pi: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pi.longVersionCode
        } else {
            pi.versionCode.toLong()
        }
}

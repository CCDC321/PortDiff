package com.ccdc321.jianwei.collect

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import com.ccdc321.jianwei.model.AppComponents
import com.ccdc321.jianwei.model.PackageInfo as PdPackageInfo
import java.io.File

object PackageCollector {

    fun collect(context: Context, includeComponents: Boolean = true): List<PdPackageInfo> {
        val pm = context.packageManager
        val statsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
        val user = Process.myUserHandle()
        val storageUuid = StorageManager.UUID_DEFAULT
        val packageFlags = if (includeComponents) {
            PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or
                PackageManager.GET_PERMISSIONS
        } else 0

        return pm.getInstalledApplications(0).mapNotNull { app ->
            runCatching {
                val pi = getPackageInfo(pm, app.packageName, packageFlags)
                val label = runCatching { app.loadLabel(pm)?.toString() }.getOrNull()
                    ?.takeIf { it.isNotBlank() && it != app.packageName }

                var apkBytes: Long? = null
                var dataBytes: Long? = null
                var cacheBytes: Long? = null
                // 需要 PACKAGE_USAGE_STATS（AppOps GET_USAGE_STATS）。Root 模式会 best-effort 放行。
                if (statsManager != null) {
                    runCatching {
                        val stats = statsManager.queryStatsForPackage(storageUuid, app.packageName, user)
                        apkBytes = stats.appBytes
                        dataBytes = stats.dataBytes
                        cacheBytes = stats.cacheBytes
                    }
                }

                val sourceDirs = buildList {
                    app.sourceDir?.takeIf { it.isNotBlank() }?.let { add(it) }
                    app.splitSourceDirs?.forEach { p ->
                        if (!p.isNullOrBlank() && p !in this) add(p)
                    }
                }

                PdPackageInfo(
                    packageName = app.packageName,
                    label = label,
                    versionName = pi.versionName,
                    versionCode = versionCode(pi),
                    firstInstallTime = pi.firstInstallTime,
                    lastUpdateTime = pi.lastUpdateTime,
                    isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    enabled = app.enabled,
                    sourceDirs = sourceDirs,
                    apkBytes = apkBytes,
                    dataBytes = dataBytes,
                    cacheBytes = cacheBytes,
                    components = if (includeComponents) collectComponents(app, pi) else null
                )
            }.getOrNull()
        }.sortedBy { (it.label ?: it.packageName) }
    }

    private fun collectComponents(app: ApplicationInfo, pi: PackageInfo): AppComponents {
        val nativeLibs = runCatching {
            app.nativeLibraryDir
                ?.let { File(it).listFiles() }
                ?.filter { it.isFile && it.name.endsWith(".so", ignoreCase = true) }
                ?.map { it.name }
                ?.sorted()
                .orEmpty()
        }.getOrDefault(emptyList())

        return AppComponents(
            activities = pi.activities?.mapNotNull { it.name }?.sorted().orEmpty(),
            services = pi.services?.mapNotNull { it.name }?.sorted().orEmpty(),
            receivers = pi.receivers?.mapNotNull { it.name }?.sorted().orEmpty(),
            providers = pi.providers?.mapNotNull { it.name }?.sorted().orEmpty(),
            nativeLibs = nativeLibs,
            permissions = pi.requestedPermissions?.toList()?.sorted().orEmpty()
        )
    }

    private fun getPackageInfo(pm: PackageManager, packageName: String, flags: Int): PackageInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                packageName,
                PackageManager.PackageInfoFlags.of(flags.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun versionCode(pi: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pi.longVersionCode
        } else {
            pi.versionCode.toLong()
        }
}

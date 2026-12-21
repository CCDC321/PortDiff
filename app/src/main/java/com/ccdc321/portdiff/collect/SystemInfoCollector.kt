package com.ccdc321.portdiff.collect

import android.os.Build
import com.ccdc321.portdiff.model.BuildPartitionInfo
import com.ccdc321.portdiff.model.DeviceInfo
import java.io.File

object SystemInfoCollector {

    fun collect(now: Long = System.currentTimeMillis()): DeviceInfo {
        val kernel = runCatching {
            File("/proc/version").bufferedReader().use { it.readLine() }
        }.getOrNull()?.let { line ->
            // 形如：Linux version 5.15.78-android13-... (builder@host) ...
            Regex("Linux version\\s+([^\\s(]+)").find(line)?.groupValues?.get(1)
                ?: line.take(200)
        }

        // API 29+ 公开的分区指纹：system/vendor/product 等分区各自的 fingerprint 与构建时间。
        val parts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                Build.getFingerprintedPartitions().map { p ->
                    BuildPartitionInfo(
                        name = p.name ?: "unknown",
                        fingerprint = p.fingerprint,
                        timeMs = p.buildTimeMillis
                    )
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        return DeviceInfo(
            brand = Build.BRAND.orEmpty(),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = runCatching { Build.VERSION.SECURITY_PATCH }.getOrNull(),
            fingerprint = Build.FINGERPRINT,
            buildId = Build.ID,
            incremental = Build.VERSION.INCREMENTAL,
            kernelVersion = kernel,
            // 文档：无线电未开启时可能返回 null；不需要任何权限。
            radioVersion = runCatching { Build.getRadioVersion() }.getOrNull(),
            bootloader = Build.BOOTLOADER,
            hardware = Build.HARDWARE,
            buildType = Build.TYPE,
            tags = Build.TAGS,
            buildTimeMs = Build.TIME,
            socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Build.SOC_MODEL
            } else null,
            supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
            buildPartitions = parts,
            collectedAt = now
        )
    }
}

package com.ccdc321.jianwei.collect

import android.os.Build
import com.ccdc321.jianwei.model.BuildPartitionInfo
import com.ccdc321.jianwei.model.DeviceInfo
import java.io.File
import java.util.concurrent.TimeUnit

object SystemInfoCollector {

    fun collect(now: Long = System.currentTimeMillis()): DeviceInfo {
        // 在新系统（实测 Android 16/17、HyperOS）上，普通应用域直接读
        // /proc/version 会被 SELinux 拒绝（Permission denied）；但 uname()
        // 系统调用不受此限制，可拿到内核 release（含 -CoCo- 版本后缀）。
        val procVersion = runCatching {
            File("/proc/version").bufferedReader().use { it.readLine() }
        }.getOrNull()

        val unameRelease = runCatching {
            @Suppress("DEPRECATION")
            android.system.Os.uname().release
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val kernel = unameRelease
            ?: procVersion?.let { line ->
                // 形如：Linux version 5.15.78-android13-... (builder@host) ...
                Regex("Linux version\\s+([^\\s(]+)").find(line)?.groupValues?.get(1)
                    ?: line.take(200)
            }

        val runtimeProps = runCatching { readRuntimeProps() }.getOrDefault(emptyMap())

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
            marketName = runtimeProps["ro.product.marketname"],
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = runCatching { Build.VERSION.SECURITY_PATCH }.getOrNull(),
            fingerprint = Build.FINGERPRINT,
            buildId = Build.ID,
            displayId = Build.DISPLAY?.takeIf { it.isNotBlank() }
                ?: runtimeProps["ro.build.display.id"],
            incremental = Build.VERSION.INCREMENTAL,
            custIncremental = runtimeProps["ro.miui.cust_incremental"]
                ?: runtimeProps["ro.cust.incremental"],
            hyperOsVersion = runtimeProps["ro.mi.os.version.name"],
            miuiVersionName = runtimeProps["ro.miui.ui.version.name"],
            modVersion = runtimeProps["ro.modversion"],
            kernelVersion = kernel,
            kernelFull = procVersion,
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

    /**
     * 以应用自身权限执行 `getprop`。ro.* 属性对普通应用可读；
     * 实测 HyperOS 上可拿到 3000+ 条，包含 ro.miui.cust_incremental 等定制号。
     */
    private fun readRuntimeProps(): Map<String, String> {
        val process = ProcessBuilder("getprop").redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText()
        process.waitFor(10, TimeUnit.SECONDS)
        process.destroy()
        val map = LinkedHashMap<String, String>()
        text.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            if (!line.startsWith("[")) return@forEach
            val keyEnd = line.indexOf("]:")
            if (keyEnd <= 1) return@forEach
            val key = line.substring(1, keyEnd)
            val rest = line.substring(keyEnd + 2).trim()
            val value = if (rest.startsWith("[") && rest.endsWith("]")) {
                rest.substring(1, rest.length - 1)
            } else rest
            map[key] = value
        }
        return map
    }

    /** 用 root shell 读到的完整 /proc/version 回填（应用域被 SELinux 拒绝时）。 */
    fun withKernelFull(device: DeviceInfo, fullLine: String?): DeviceInfo {
        val line = fullLine?.takeIf { it.contains("Linux version") } ?: return device
        if (!device.kernelFull.isNullOrBlank()) return device
        val release = Regex("Linux version\\s+([^\\s(]+)").find(line)?.groupValues?.get(1)
        return device.copy(
            kernelFull = line,
            kernelVersion = device.kernelVersion ?: release
        )
    }
}

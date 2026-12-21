package com.ccdc321.jianwei.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false
) {
    val isSuccess: Boolean get() = exitCode == 0 && !timedOut
}

data class RootStatus(
    val granted: Boolean,
    val suPath: String? = null,
    /** granted=false 时的机器可读原因：no-su / denied / timeout / error。 */
    val reason: String? = null,
    val message: String? = null
)

/**
 * 极简命令执行层：root 时走 `<su> -c`，否则走 `sh -c`。
 * 不引入第三方 root 框架；KernelSU / Magisk / APatch 的 su 落点不同，
 * 尤其 Magisk 常只暴露在 /debug_ramdisk/su 而不在 App 的 PATH 中，必须逐个探测。
 */
object Shell {

    private val SU_CANDIDATES = listOf(
        "su",
        "/debug_ramdisk/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/data/adb/magisk/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/data/adb/su/bin/su"
    )

    @Volatile
    private var resolvedSu: String? = null

    fun cachedSuPath(): String? = resolvedSu

    suspend fun hasRoot(): Boolean = probe(force = false).granted

    /**
     * 真实执行 `id` 验证 uid=0。[force]=true 时忽略上次失败结果重新探测，
     * 用于用户在 Root 管理器授权后点“重新检测”。
     */
    suspend fun probe(force: Boolean = true): RootStatus = withContext(Dispatchers.IO) {
        if (!force) {
            resolvedSu?.let { return@withContext RootStatus(true, it) }
        }

        var lastStderr = ""
        var sawSuBinary = false

        for (candidate in SU_CANDIDATES) {
            if (candidate != "su") {
                // 即使 exists() 因目录权限误报 false，也允许实际 exec 试一次。
                val f = File(candidate)
                if (f.exists()) sawSuBinary = true
            } else {
                sawSuBinary = true
            }

            val result = runCatching { runId(candidate) }
            val r = result.getOrNull()
            if (r != null) {
                if (r.stdout.contains("uid=0")) {
                    resolvedSu = candidate
                    return@withContext RootStatus(true, candidate)
                }
                if (r.timedOut) {
                    lastStderr = "授权请求超时（${candidate}）"
                    continue
                }
                if (r.stderr.isNotBlank()) lastStderr = r.stderr.take(300)
                // 退出码非 0 通常是用户在 Magisk/KSU 弹窗里拒绝，或该路径不是 su。
                continue
            } else {
                val msg = result.exceptionOrNull()?.message.orEmpty()
                if (!msg.contains("No such file", ignoreCase = true) &&
                    !msg.contains("Permission denied", ignoreCase = true)
                ) {
                    lastStderr = msg.take(300)
                }
            }
        }

        resolvedSu = null
        when {
            lastStderr.contains("denied", ignoreCase = true) ||
                lastStderr.contains("Permission", ignoreCase = true) ->
                RootStatus(false, reason = "denied", message = "su 存在但授权被拒绝：请在 KernelSU/Magisk/APatch 中允许本应用。$lastStderr")
            sawSuBinary ->
                RootStatus(false, reason = "denied", message = "未能取得 uid=0，请确认 Root 管理器中已授权本应用。$lastStderr")
            else ->
                RootStatus(false, reason = "no-su", message = "未找到 su（KernelSU/Magisk/APatch）。")
        }
    }

    private fun runId(su: String): ShellResult = exec(listOf(su, "-c", "id"), timeoutSec = 20L)

    /** 执行一段 shell 脚本。[asRoot]=true 时通过已解析的 su 提权。 */
    fun exec(script: String, asRoot: Boolean, timeoutSec: Long = 600L): ShellResult {
        val su = if (asRoot) {
            resolvedSu ?: runCatching {
                // 非协程环境兜底：同步探测一次。
                SU_CANDIDATES.firstOrNull { c ->
                    runCatching { runId(c).stdout.contains("uid=0") }.getOrDefault(false)
                }?.also { resolvedSu = it }
            }.getOrNull()
        } else null

        val argv = if (asRoot) {
            listOf(su ?: "su", "-c", script)
        } else {
            listOf("sh", "-c", script)
        }
        return exec(argv, timeoutSec)
    }

    private fun exec(argv: List<String>, timeoutSec: Long): ShellResult {
        val process = try {
            ProcessBuilder(argv).redirectErrorStream(false).start()
        } catch (e: Exception) {
            return ShellResult(-1, "", "无法启动 ${argv.firstOrNull()}: ${e.message}")
        }

        val outBuilder = StringBuilder()
        val errBuilder = StringBuilder()
        val outThread = Thread {
            runCatching {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { synchronized(outBuilder) { outBuilder.append(it).append('\n') } }
                }
            }
        }
        val errThread = Thread {
            runCatching {
                process.errorStream.bufferedReader().useLines { lines ->
                    lines.forEach { synchronized(errBuilder) { errBuilder.append(it).append('\n') } }
                }
            }
        }
        outThread.isDaemon = true
        errThread.isDaemon = true
        outThread.start()
        errThread.start()

        val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            outThread.join(2000)
            errThread.join(2000)
            return ShellResult(
                -1,
                outBuilder.toString(),
                errBuilder.toString() + "\n[超时 ${timeoutSec}s，已强制结束]",
                timedOut = true
            )
        }
        outThread.join(5000)
        errThread.join(5000)
        return ShellResult(process.exitValue(), outBuilder.toString(), errBuilder.toString())
    }
}

package com.ccdc321.portdiff.root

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

/**
 * 极简命令执行层：root 时走 `su -c`，否则走 `sh -c`。
 * 刻意不引入第三方 root 框架，保证采集脚本在 KernelSU / Magisk 下行为一致、可审计。
 * 一次快照的所有 root 操作合并为单个脚本，尽量只触发一次授权。
 */
object Shell {

    private val SU_CANDIDATES = listOf(
        "su",
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/debug_ramdisk/su"
    )

    suspend fun hasRoot(): Boolean = withContext(Dispatchers.IO) {
        val su = SU_CANDIDATES.firstOrNull { it == "su" || File(it).exists() }
            ?: return@withContext false
        try {
            // 直接用候选路径执行 id，避免依赖 PATH。
            val argv = if (su == "su") listOf("su", "-c", "id") else listOf(su, "-c", "id")
            val p = ProcessBuilder(argv).redirectErrorStream(false).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor(15, TimeUnit.SECONDS)
            p.destroy()
            out.contains("uid=0")
        } catch (_: Exception) {
            false
        }
    }

    /** 执行一段 shell 脚本。[asRoot]=true 时通过 su 提权。 */
    fun exec(script: String, asRoot: Boolean, timeoutSec: Long = 600L): ShellResult {
        val argv = if (asRoot) {
            listOf("su", "-c", script)
        } else {
            listOf("sh", "-c", script)
        }
        val process = try {
            ProcessBuilder(argv).redirectErrorStream(false).start()
        } catch (e: Exception) {
            return ShellResult(-1, "", "无法启动 shell: ${e.message}")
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

package com.ccdc321.jianwei.data

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * 快照二维码分片协议。
 *
 * 单张二维码容量有限，而完整快照可能上百 KB，因此先 Deflate 压缩 + URLSafe Base64，
 * 再切成多个分片。每帧文本：
 *   JWD2|<index>|<total>|<payload>
 * 扫描端按 index 收集，收齐后解压反序列化。小快照通常只有 1 帧。
 */
object QrCodec {

    private const val MAGIC = "JWD2"
    private const val CHUNK_CHARS = 700

    fun encodeChunks(json: String): List<String> {
        val compressed = deflate(json.toByteArray(Charsets.UTF_8))
        val b64 = Base64.encodeToString(compressed, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val total = (b64.length + CHUNK_CHARS - 1) / CHUNK_CHARS
        return (0 until total).map { i ->
            val start = i * CHUNK_CHARS
            val end = minOf(start + CHUNK_CHARS, b64.length)
            "$MAGIC|$i|$total|${b64.substring(start, end)}"
        }
    }

    private fun deflate(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream(input.size / 2)
        val buf = ByteArray(8 * 1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun inflate(input: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(input)
        val out = ByteArrayOutputStream(input.size * 3)
        val buf = ByteArray(8 * 1024)
        while (!inflater.finished()) {
            val n = inflater.inflate(buf)
            if (n == 0 && inflater.needsInput()) break
            out.write(buf, 0, n)
        }
        inflater.end()
        return out.toByteArray()
    }

    sealed class FeedResult {
        data class Progress(val received: Int, val total: Int, val duplicate: Boolean = false) : FeedResult()
        data class Complete(val json: String) : FeedResult()
        data class Error(val message: String) : FeedResult()
    }

    class Assembler {
        private var total = -1
        private val chunks = sortedMapOf<Int, String>()

        fun reset() {
            total = -1
            chunks.clear()
        }

        fun feed(raw: String): FeedResult {
            val text = raw.trim()
            val parts = text.split("|", limit = 4)
            if (parts.size != 4 || parts[0] != MAGIC) {
                return FeedResult.Error("不是鉴微快照二维码")
            }
            val index = parts[1].toIntOrNull()
            val count = parts[2].toIntOrNull()
            if (index == null || count == null || count <= 0 || index !in 0 until count) {
                return FeedResult.Error("二维码分片序号无效")
            }
            if (total == -1) total = count
            if (total != count) return FeedResult.Error("分片总数不一致，请重新开始扫码")

            val duplicate = chunks.containsKey(index)
            chunks[index] = parts[3]
            if (chunks.size == total) {
                return runCatching {
                    val joined = (0 until total).joinToString("") { chunks[it].orEmpty() }
                    val compressed = Base64.decode(joined, Base64.URL_SAFE or Base64.NO_PADDING)
                    String(inflate(compressed), Charsets.UTF_8)
                }.fold(
                    onSuccess = { FeedResult.Complete(it) },
                    onFailure = { FeedResult.Error("快照解压失败：${it.message}") }
                )
            }
            return FeedResult.Progress(chunks.size, total, duplicate)
        }
    }
}

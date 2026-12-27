package com.doubao.imagesplitter

import android.content.Context
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * 把 assets 里的 onnx 先落到私有目录，再由文件路径创建会话。
 *
 * 为什么必须这么做：以前是 `assets.open(...).readBytes()` 把整份模型读成 ByteArray，
 * 170MB 的 isnet 一读就是一次 ~170MB 的 Java 堆分配，ART 直接报
 * "Failed to allocate a 178648024 byte allocation"。改成文件路径后，模型由 ORT 在 native 侧读取，
 * 同一个模型只创建一次会话并复用，不再反复吃 Java 堆。
 */
object OrtModelLoader {

    private const val CACHE_DIR = "onnx"
    private const val MAX_CACHED_SESSIONS = 2

    private val sessions = LinkedHashMap<String, OrtSession>()

    /** 模型在私有目录中的落地文件；APK 里首次解压一次，之后就一直在。 */
    @Synchronized
    fun modelFile(context: Context, assetPath: String): File {
        val dir = File(context.filesDir, CACHE_DIR)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建模型缓存目录")
        val target = File(dir, assetPath.replace('/', '_').replace(':', '_'))
        // APK 里的 assets 一般是压缩存储，openFd 拿不到长度，所以另存一份 .len 记录真实字节数：
        // 缺了它就无法判断上次是否拷完整（截断的模型会一直复用，直到加载失败）。
        val stamp = File(dir, target.name + ".len")
        val expected = assetSize(context, assetPath)
        val recorded = runCatching { stamp.readText().trim().toLong() }.getOrNull()
        val looksComplete = target.exists() &&
            target.length() > 0L &&
            recorded != null &&
            recorded == target.length() &&
            (expected <= 0L || target.length() == expected)
        if (looksComplete) return target

        val part = File(dir, target.name + ".part")
        context.assets.open(assetPath).use { input ->
            FileOutputStream(part).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
        if (expected > 0L && part.length() != expected) {
            val actual = part.length()
            part.deleteQuietly()
            throw IOException("模型解压不完整（$actual / $expected 字节），可能是存储空间不足")
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.deleteQuietly()
        }
        runCatching { stamp.writeText(target.length().toString()) }
        return target
    }

    /**
     * 取一个可复用的会话。同一个 [tag]（默认按资产路径）命中缓存直接返回，
     * 调用方**不要** close，缓存由 [release] 统一释放；[configure] 只在新建时生效。
     */
    @Synchronized
    fun session(
        context: Context,
        assetPath: String,
        tag: String = assetPath,
        configure: OrtSession.SessionOptions.() -> Unit = {},
    ): OrtSession {
        sessions[tag]?.let { existing ->
            // 命中后移到队尾，保留最近使用的两个
            sessions.remove(tag)
            sessions[tag] = existing
            return existing
        }

        val env = OrtEnvironment.getEnvironment()
        runCatching { env.setTelemetry(false) }
        val file = modelFile(context, assetPath)

        while (sessions.size >= MAX_CACHED_SESSIONS) {
            val oldest = sessions.keys.firstOrNull() ?: break
            sessions.remove(oldest)?.let { runCatching { it.close() } }
        }

        val session = OrtSession.SessionOptions().use { options ->
            options.apply(configure)
            env.createSession(file.absolutePath, options)
        }
        sessions[tag] = session
        return session
    }

    /** 换模型或需要腾内存时清空。 */
    @Synchronized
    fun release() {
        sessions.values.forEach { runCatching { it.close() } }
        sessions.clear()
    }

    private fun assetSize(context: Context, assetPath: String): Long = runCatching {
        context.assets.openFd(assetPath).use { it.length }
    }.getOrDefault(-1L)

    private fun File.deleteQuietly() {
        runCatching { if (exists()) delete() }
    }
}

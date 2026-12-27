package com.doubao.imagesplitter.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.doubao.imagesplitter.SavedImagePart
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 顺序命名：`前缀_01.png`、`前缀_02.png`…
 * 相册保存和打包 ZIP 共用这一套规则，界面上预览的就是最终落盘的名字。
 */
fun partFileName(
    base: String,
    index: Int,
    start: Int,
    digits: Int,
    total: Int = 0,
    reverse: Boolean = false,
): String {
    // 倒序编号：最后一块拿启始号，第一块拿最大号（有些发布流程必须倒着发）
    val slot = if (reverse && total > 0) total - 1 - index else index
    val number = (start + slot).toString().padStart(digits.coerceIn(1, 4), '0')
    val cleanBase = sanitizeBase(base)
    return cleanBase + "_" + number + ".png"
}

/** 源图文件名去掉扩展名，作为默认前缀。 */
fun defaultExportBase(sourceName: String): String {
    val name = sourceName.substringAfterLast('/').substringAfterLast(':')
    val stem = name.substringBeforeLast('.', name).trim()
    return if (stem.isEmpty()) "未命名" else stem
}

private fun sanitizeBase(base: String): String {
    val trimmed = base.trim()
    val stem = if (trimmed.isEmpty()) "未命名" else trimmed
    // 文件名里不允许的字符统一换成下划线
    return stem.replace(Regex("[\\\\/:*?\"<>|]"), "_")
}

/**
 * 把这一批切图打成一个 ZIP 放到 cache/exports，返回文件。
 * 图是直接拷字节，不重新编码——切图那份「原像素无损」不会被这一步破坏。
 */
suspend fun buildPartsZip(
    context: Context,
    parts: List<SavedImagePart>,
    base: String,
    start: Int,
    digits: Int,
    reverse: Boolean = false,
): File = withContext(Dispatchers.IO) {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val count = parts.size
    val name = sanitizeBase(base) + "_" + count + "张.zip"
    val target = File(dir, name)
    if (target.exists()) target.delete()
    ZipOutputStream(target.outputStream().buffered()).use { zip ->
        parts.forEachIndexed { index, part ->
            val entryName = partFileName(base, index, start, digits, count, reverse)
            zip.putNextEntry(ZipEntry(entryName))
            readPartBytes(context, part)?.let { bytes -> zip.write(bytes) }
            zip.closeEntry()
        }
    }
    target
}

private fun readPartBytes(context: Context, part: SavedImagePart): ByteArray? = runCatching {
    val path = part.uri.path
    if (part.uri.scheme == "file" && path != null) {
        File(path).readBytes()
    } else {
        context.contentResolver.openInputStream(part.uri)?.use { it.readBytes() }
    }
}.getOrNull()

/** 分享打好的 ZIP：走 FileProvider 出 content://，别的 App 才读得到。 */
fun shareArchive(context: Context, file: File) {
    val authority = context.packageName + ".fileprovider"
    val uri: Uri = FileProvider.getUriForFile(context, authority, file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "分享 " + file.name))
    }.onFailure {
        Toast.makeText(context, "分享失败：" + (it.message ?: "无法打开分享面板"), Toast.LENGTH_SHORT).show()
    }
}

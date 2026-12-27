package com.doubao.imagesplitter

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.sqrt

enum class ExportFormat(
    val label: String,
    val ext: String,
    val mime: String,
    val lossless: Boolean,
) {
    PNG("PNG 无损", "png", "image/png", true),
    JPG("JPG 通用", "jpg", "image/jpeg", false),
    WEBP_LOSSLESS("WebP 无损", "webp", "image/webp", true),
    WEBP_LOSSY("WebP 有损", "webp", "image/webp", false),
}

data class ConvertResult(
    val part: SavedImagePart,
    val bytes: Long,
    val qualityUsed: Int,
    val reachedTarget: Boolean,
)

internal object CompressionPlanner {
    /**
     * 在 [minQuality, maxQuality] 内二分找到“编码后不超过 targetBytes 的最高质量”。
     * 返回 Pair(选用的质量, 对应字节数组, 是否满足目标体积)。
     */
    fun findBestQuality(
        targetBytes: Long,
        minQuality: Int = 15,
        maxQuality: Int = 95,
        encode: (Int) -> ByteArray,
    ): Triple<Int, ByteArray, Boolean> {
        require(minQuality <= maxQuality)
        val lowest = encode(minQuality)
        if (lowest.size > targetBytes) return Triple(minQuality, lowest, false)

        var lo = minQuality
        var hi = maxQuality
        var bestQ = minQuality
        var bestBytes = lowest
        var steps = 0
        while (lo <= hi && steps < 9) {
            steps++
            val mid = (lo + hi) / 2
            val encoded = encode(mid)
            if (encoded.size.toLong() <= targetBytes) {
                bestQ = mid
                bestBytes = encoded
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return Triple(bestQ, bestBytes, true)
    }
}

internal object ImageIo {
    fun cleanBaseName(original: String): String {
        return original
            .substringBeforeLast('.', missingDelimiterValue = original)
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .take(50)
            .ifBlank { "image" }
    }

    /** 按 EXIF 摆正后的原像素解码；超过 maxPixels 时才按采样率等比缩小，绝不静默改尺寸。 */
    fun decodeOriented(context: Context, uri: Uri, maxPixels: Long = 48_000_000L): Bitmap {
        val dims = ImageSplitter.readDimensions(context, uri)
            ?: throw IOException("无法读取图片尺寸")
        val pixels = dims.width.toLong() * dims.height.toLong()
        var sample = 1
        if (pixels > maxPixels) {
            val ratio = sqrt(pixels.toDouble() / maxPixels.toDouble())
            sample = 1
            while (sample < 64 && (sample.toDouble() < ratio || (dims.width / sample).toLong() * (dims.height / sample) > maxPixels)) {
                sample *= 2
            }
        }
        val raw = ImageSplitter.decodeWithBitmapFactory(context, uri, sample)
            ?: throw IOException("系统无法按原像素解码这张图片")
        return ImageSplitter.applyOrientation(raw, dims.orientation)
    }

    fun beginPending(context: Context, fileName: String, mime: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/图片分割")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        return context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法创建相册保存文件")
    }

    fun finishPending(context: Context, uri: Uri) {
        val values = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        context.contentResolver.update(uri, values, null, null)
    }

    fun deleteQuietly(context: Context, uri: Uri) {
        runCatching { context.contentResolver.delete(uri, null, null) }
    }

    fun sizeOf(context: Context, uri: Uri): Long {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            val size = pfd.statSize
            if (size >= 0) return size
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media.SIZE),
                null,
                null,
                null,
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L } ?: -1L
        }.getOrDefault(-1L)
    }

    fun compressToBytes(bitmap: Bitmap, format: ExportFormat, quality: Int): ByteArray {
        val target = if (format == ExportFormat.JPG && bitmap.hasAlpha()) flattenOnWhite(bitmap) else bitmap
        return try {
            java.io.ByteArrayOutputStream().use { out ->
                val ok = target.compress(compressFormatOf(format), quality.coerceIn(0, 100), out)
                if (!ok) throw IOException("图片编码失败")
                out.toByteArray()
            }
        } finally {
            if (target !== bitmap && !target.isRecycled) target.recycle()
        }
    }

    private fun flattenOnWhite(bitmap: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, 0f, 0f, null)
        }
        return out
    }

    fun compressFormatOf(format: ExportFormat): Bitmap.CompressFormat {
        return when (format) {
            ExportFormat.PNG -> Bitmap.CompressFormat.PNG
            ExportFormat.JPG -> Bitmap.CompressFormat.JPEG
            ExportFormat.WEBP_LOSSLESS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSLESS
                else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            }
            ExportFormat.WEBP_LOSSY -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY
                else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            }
        }
    }

    fun saveBitmap(
        context: Context,
        bitmap: Bitmap,
        baseName: String,
        format: ExportFormat,
        quality: Int = 100,
    ): SavedImagePart {
        val bytes = compressToBytes(bitmap, format, quality)
        return saveBytes(context, bytes, "${cleanBaseName(baseName)}_${System.currentTimeMillis() % 100000}.${format.ext}", format.mime, bitmap.width, bitmap.height, baseName)
    }

    fun saveEncoded(
        context: Context,
        bytes: ByteArray,
        baseFileName: String,
        format: ExportFormat,
        width: Int,
        height: Int,
        label: String,
    ): SavedImagePart {
        val clean = cleanBaseName(baseFileName)
        val fileName = "${clean}_转换_${System.currentTimeMillis() % 100000}.${format.ext}"
        return saveBytes(context, bytes, fileName, format.mime, width, height, label)
    }

    /**
     * 用「完全指定」的文件名保存位图（多刀切 / 宫格切 / 定高切都用它，保证文件名可预测、不覆盖）。
     * v1.2.0 草稿里调用过但没实现，这里按 mime 选择编码格式补齐。
     */
    fun saveBitmapWithExactName(
        context: Context,
        bitmap: Bitmap,
        fileName: String,
        mime: String,
        label: String,
        quality: Int = 100,
    ): SavedImagePart {
        val format = when (mime.lowercase()) {
            "image/jpeg" -> ExportFormat.JPG
            "image/webp" -> ExportFormat.WEBP_LOSSLESS
            else -> ExportFormat.PNG
        }
        val bytes = compressToBytes(bitmap, format, quality)
        return saveBytes(context, bytes, fileName, format.mime, bitmap.width, bitmap.height, label)
    }


    // ---------------------------------------------------------------- 待保存（两段式）
    // 成果先写进应用私有目录，相册/文件管理完全看不到；用户点「保存到相册」才复制进 MediaStore。
    // 这样不管 ROM 相册扫不扫 IS_PENDING，都不会出现"没点保存就跑到相册"。

    private fun pendingDir(context: Context): java.io.File {
        val dir = java.io.File(context.cacheDir, "待保存")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun pngWriter(file: java.io.File, width: Int, height: Int): PngStreamWriter =
        PngStreamWriter(java.io.FileOutputStream(file), width, height)

    fun newPendingFile(context: Context, fileName: String): java.io.File {
        val dir = pendingDir(context)
        // 同名文件可能还在上一轮待保存里，加时间戳避免覆盖
        val stamp = System.currentTimeMillis() % 1_000_000L
        val ext = fileName.substringAfterLast('.', "png")
        val base = fileName.substringBeforeLast('.', fileName)
        return java.io.File(dir, "${base}_${stamp}.${ext}")
    }

    /** 位图直接写进待保存目录（不进相册），返回的 part.uri 是 file:// 。 */
    fun writePendingBitmap(
        context: Context,
        bitmap: Bitmap,
        fileName: String,
        label: String,
        suffix: String,
        mime: String = "image/png",
        quality: Int = 100,
    ): SavedImagePart {
        val format = when (mime.lowercase()) {
            "image/jpeg" -> ExportFormat.JPG
            "image/webp" -> ExportFormat.WEBP_LOSSLESS
            else -> ExportFormat.PNG
        }
        val bytes = compressToBytes(bitmap, format, quality)
        val file = newPendingFile(context, fileName)
        java.io.FileOutputStream(file).use { out ->
            out.write(bytes)
            out.flush()
        }
        return SavedImagePart(
            label = label,
            suffix = suffix,
            uri = Uri.fromFile(file),
            width = bitmap.width,
            height = bitmap.height,
            fileName = fileName,
        )
    }

    /** 待保存文件 → 相册：复制进 MediaStore 并发布，返回指向相册的新 part（旧临时文件删掉）。 */
    fun publishPendingPart(context: Context, part: SavedImagePart, mime: String = "image/png"): SavedImagePart {
        val file = part.uri.path?.let { java.io.File(it) } ?: throw IOException("待保存文件路径无效")
        if (!file.exists()) throw IOException("待保存文件已不存在")
        val dest = beginPending(context, part.fileName, mime)
        try {
            context.contentResolver.openOutputStream(dest, "w")?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
                out.flush()
            } ?: throw IOException("无法写入相册文件")
            finishPending(context, dest)
        } catch (error: Throwable) {
            deleteQuietly(context, dest)
            throw error
        }
        runCatching { file.delete() }
        return part.copy(uri = dest)
    }

    /** 丢掉一份待保存成果：file:// 删临时文件，content:// 删相册行。 */
    fun discardPendingPart(context: Context, part: SavedImagePart) {
        val path = part.uri.path
        if (part.uri.scheme == "file" && path != null) {
            runCatching { java.io.File(path).delete() }
        } else {
            deleteQuietly(context, part.uri)
        }
    }

    /** 按扩展名生成不重复的文件名；同批导出靠序号区分，避免同一毫秒覆盖。 */
    fun uniqueFileName(cleanBase: String, tag: String, ext: String, index: Int? = null): String {
        val stamp = System.currentTimeMillis() % 1_000_000L
        val seq = index?.let { "_$it" }.orEmpty()
        return "${cleanBase}_${tag}${seq}_${stamp}.${ext.trimStart('.')}"
    }

    private fun saveBytes(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        mime: String,
        width: Int,
        height: Int,
        label: String,
    ): SavedImagePart {
        val uri = beginPending(context, fileName, mime)
        try {
            context.contentResolver.openOutputStream(uri, "w")?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: throw IOException("无法写入保存文件")
            finishPending(context, uri)
            return SavedImagePart(
                label = label,
                suffix = label,
                uri = uri,
                width = width,
                height = height,
                fileName = fileName,
            )
        } catch (error: Throwable) {
            deleteQuietly(context, uri)
            throw error
        }
    }

    fun mimeTypeFor(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> "image/png"
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "大小未知"
        return when {
            bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.2f MB", bytes / 1048576.0)
            bytes >= 1024L -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}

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

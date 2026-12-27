package com.doubao.imagesplitter

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.floor

data class ImageDimensions(
    val width: Int,
    val height: Int,
    val orientation: Int,
)

data class SavedImagePart(
    val label: String,
    val suffix: String,
    val uri: Uri,
    val width: Int,
    val height: Int,
    val fileName: String,
)

enum class SplitDirection {
    VERTICAL,
    HORIZONTAL,
}

object ImageSplitter {

    private const val MAX_COMPRESSED_BYTES = 128 * 1024 * 1024

    private val SWAP_AXIS_ORIENTATIONS = setOf(
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE,
    )

    fun readDimensions(context: Context, uri: Uri): ImageDimensions? {
        var rawWidth = 0
        var rawHeight = 0

        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, options)
                rawWidth = options.outWidth
                rawHeight = options.outHeight
            }
        }

        if (rawWidth <= 0 || rawHeight <= 0) {
            runCatching {
                val bytes = readCompressedBytes(context, uri)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                rawWidth = options.outWidth
                rawHeight = options.outHeight
            }
        }

        // BitmapFactory 不识别的格式交给系统 ImageDecoder 兜底，例如部分 HEIF/AVIF 编码。
        // ImageDecoder 输出的宽高已经包含 EXIF 旋转，不能再次交换宽高。
        if (rawWidth <= 0 || rawHeight <= 0) {
            runCatching {
                val decoded = decodeWithImageDecoder(context, uri, sampleSize = 8)
                val orientedWidth = decoded.width
                val orientedHeight = decoded.height
                decoded.recycle()
                Triple(orientedWidth, orientedHeight, readOrientation(context, uri))
            }.onSuccess { (w, h, orientation) ->
                return ImageDimensions(w, h, orientation)
            }
        }

        if (rawWidth <= 0 || rawHeight <= 0) return null

        val orientation = readOrientation(context, uri)
        return if (orientation in SWAP_AXIS_ORIENTATIONS) {
            ImageDimensions(rawHeight, rawWidth, orientation)
        } else {
            ImageDimensions(rawWidth, rawHeight, orientation)
        }
    }

    /**
     * 预览仅用于屏幕显示，避免超大像素占满内存；导出绝不使用此缩略图。
     * 优先使用 BitmapFactory 并关闭 DPI 缩放，避免系统解码器按图片元数据改变像素尺寸。
     */
    fun decodePreview(context: Context, uri: Uri, maxEdge: Int = 2560): Bitmap {
        val dimensions = readDimensions(context, uri)
            ?: throw IOException("系统无法识别图片尺寸或图片流不可读")
        val sample = previewSampleSize(dimensions.width, dimensions.height, maxEdge)
        val expectedW = ceil(dimensions.width.toDouble() / sample).toInt()
        val expectedH = ceil(dimensions.height.toDouble() / sample).toInt()

        var lastError: Throwable? = null

        runCatching {
            val decoded = decodeWithBitmapFactory(context, uri, sample)
                ?: throw IOException("BitmapFactory 预览解码返回空")
            applyOrientation(decoded, dimensions.orientation)
        }.onSuccess { return it }
            .onFailure { lastError = it }

        runCatching {
            val decoded = decodeWithImageDecoder(context, uri, sample)
            // ImageDecoder 可能按源图 DPI 自动缩放；尺寸明显不符就拒绝，避免拿低分辨率冒充预览。
            if (kotlin.math.abs(decoded.width - expectedW) > maxOf(4, expectedW / 20) ||
                kotlin.math.abs(decoded.height - expectedH) > maxOf(4, expectedH / 20)
            ) {
                decoded.recycle()
                throw IOException("解码器按 DPI 改写了图片像素尺寸")
            }
            decoded
        }.onSuccess { return it }
            .onFailure { lastError = it }

        throw IOException("预览解码失败：${lastError?.javaClass?.simpleName ?: "未知格式"}")
    }

    internal fun previewSampleSize(
        width: Int,
        height: Int,
        maxEdge: Int = 2560,
        maxPixels: Long = 10_000_000L,
    ): Int {
        var sample = 1
        while (sample < 32768) {
            val w = ceil(width.toDouble() / sample).toLong()
            val h = ceil(height.toDouble() / sample).toLong()
            if (maxOf(w, h) <= maxEdge && w * h <= maxPixels) break
            sample *= 2
        }
        return sample
    }

    fun splitAndSave(
        context: Context,
        uri: Uri,
        direction: SplitDirection,
        position: Int,
        baseFileName: String,
    ): List<SavedImagePart> {
        val dimensions = readDimensions(context, uri)
            ?: throw IOException("无法读取图片尺寸")

        val total = if (direction == SplitDirection.VERTICAL) {
            dimensions.width
        } else {
            dimensions.height
        }
        val splitAt = position.coerceIn(1, (total - 1).coerceAtLeast(1))

        val orientedRects = when (direction) {
            SplitDirection.VERTICAL -> listOf(
                Rect(0, 0, splitAt, dimensions.height) to ("左半" to "左"),
                // Rect 的第 3 个参数是右边缘坐标，不是宽度。
                Rect(splitAt, 0, dimensions.width, dimensions.height) to ("右半" to "右"),
            )

            SplitDirection.HORIZONTAL -> listOf(
                Rect(0, 0, dimensions.width, splitAt) to ("上半" to "上"),
                // Rect 的第 4 个参数是下边缘坐标，不是高度。
                Rect(0, splitAt, dimensions.width, dimensions.height) to ("下半" to "下"),
            )
        }

        val cropped = try {
            cropWithRegionDecoder(context, uri, dimensions, orientedRects.map { it.first })
        } catch (regionError: Exception) {
            // HEIF/AVIF 等格式在部分机型上不支持区域解码，回退到整图解码后按显示方向裁剪。
            cropWithFullDecode(context, uri, orientedRects.map { it.first })
        }

        return try {
            cropped.mapIndexed { index, bitmap ->
                val names = orientedRects[index].second
                val fileName = outputFileName(baseFileName, names.second)
                val savedUri = savePng(context, bitmap, fileName)

                SavedImagePart(
                    label = names.first,
                    suffix = names.second,
                    uri = savedUri,
                    width = bitmap.width,
                    height = bitmap.height,
                    fileName = fileName,
                )
            }
        } finally {
            cropped.forEach { bitmap ->
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    private fun cropWithRegionDecoder(
        context: Context,
        uri: Uri,
        dimensions: ImageDimensions,
        rects: List<Rect>,
    ): List<Bitmap> {
        val rawWidth = if (dimensions.orientation in SWAP_AXIS_ORIENTATIONS) {
            dimensions.height
        } else {
            dimensions.width
        }
        val rawHeight = if (dimensions.orientation in SWAP_AXIS_ORIENTATIONS) {
            dimensions.width
        } else {
            dimensions.height
        }
        val rawToOriented = orientationMatrix(rawWidth, rawHeight, dimensions.orientation)
        val orientedToRaw = Matrix()
        if (!rawToOriented.invert(orientedToRaw)) {
            throw IOException("无法转换图片方向")
        }

        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("无法打开原图")
        val decoder = try {
            BitmapRegionDecoder.newInstance(pfd)
        } catch (error: Exception) {
            runCatching { pfd.close() }
            throw error
        }

        val result = mutableListOf<Bitmap>()
        try {
            rects.forEach { orientedRect ->
                val rawRectF = RectF()
                orientedToRaw.mapRect(rawRectF, RectF(orientedRect))

                val rawRect = Rect(
                    floor(rawRectF.left.toDouble()).toInt(),
                    floor(rawRectF.top.toDouble()).toInt(),
                    ceil(rawRectF.right.toDouble()).toInt(),
                    ceil(rawRectF.bottom.toDouble()).toInt(),
                ).apply {
                    intersect(0, 0, rawWidth, rawHeight)
                }

                if (rawRect.width() <= 0 || rawRect.height() <= 0) {
                    throw IOException("分割区域为空")
                }

                val regionOptions = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                    inDensity = Bitmap.DENSITY_NONE
                    inTargetDensity = Bitmap.DENSITY_NONE
                }
                val rawCrop = decoder.decodeRegion(rawRect, regionOptions)
                    ?: throw IOException("无法解码分割区域")
                val orientedCrop = applyOrientation(rawCrop, dimensions.orientation)
                result.add(orientedCrop)
            }
            return result
        } catch (error: Throwable) {
            result.forEach { if (!it.isRecycled) it.recycle() }
            throw error
        } finally {
            decoder.recycle()
            pfd.close()
        }
    }

    private fun cropWithFullDecode(
        context: Context,
        uri: Uri,
        rects: List<Rect>,
    ): List<Bitmap> {
        val dimensions = readDimensions(context, uri)
            ?: throw IOException("无法读取原图尺寸")

        // 导出兜底必须保持原像素：BitmapFactory + inScaled=false 忽略 DPI 缩放。
        val factoryBitmap = runCatching {
            val raw = decodeWithBitmapFactory(context, uri, sampleSize = 1)
                ?: throw IOException("BitmapFactory 整图解码返回空")
            applyOrientation(raw, dimensions.orientation)
        }.getOrNull()

        val full = factoryBitmap ?: run {
            val imageDecoderBitmap = runCatching {
                decodeWithImageDecoder(context, uri, sampleSize = 1)
            }.getOrNull()

            if (imageDecoderBitmap != null &&
                (imageDecoderBitmap.width != dimensions.width ||
                    imageDecoderBitmap.height != dimensions.height)
            ) {
                imageDecoderBitmap.recycle()
            }

            if (imageDecoderBitmap != null &&
                imageDecoderBitmap.width == dimensions.width &&
                imageDecoderBitmap.height == dimensions.height
            ) {
                imageDecoderBitmap
            } else {
                throw IOException("无法在保持原分辨率的前提下解码这张图片")
            }
        }

        if (full.width != dimensions.width || full.height != dimensions.height) {
            full.recycle()
            throw IOException("解码后像素尺寸与原图不一致，已停止导出以避免画质损失")
        }

        val result = mutableListOf<Bitmap>()
        try {
            rects.forEach { rect ->
                val safeRect = Rect(rect).apply {
                    intersect(0, 0, full.width, full.height)
                }
                if (safeRect.width() <= 0 || safeRect.height() <= 0) {
                    throw IOException("分割区域超出图片范围")
                }
                val crop = Bitmap.createBitmap(
                    full,
                    safeRect.left,
                    safeRect.top,
                    safeRect.width(),
                    safeRect.height(),
                )
                // 若某一块恰好等于整图，先复制一份，避免回收时互相影响。
                result.add(if (crop === full) crop.copy(Bitmap.Config.ARGB_8888, false) else crop)
            }
            return result
        } catch (error: Throwable) {
            result.forEach { if (!it.isRecycled) it.recycle() }
            throw error
        } finally {
            if (!full.isRecycled) full.recycle()
        }
    }

    internal fun decodeWithBitmapFactory(
        context: Context,
        uri: Uri,
        sampleSize: Int,
    ): Bitmap? {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize.coerceAtLeast(1)
                inScaled = false
                inDensity = Bitmap.DENSITY_NONE
                inTargetDensity = Bitmap.DENSITY_NONE
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            return BitmapFactory.decodeStream(input, null, options)
        }
        return null
    }

    private fun decodeWithImageDecoder(
        context: Context,
        uri: Uri,
        sampleSize: Int,
    ): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize(sampleSize.coerceAtLeast(1))
        }
    }

    private fun readCompressedBytes(context: Context, uri: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法打开图片输入流")
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                total += count
                if (total > MAX_COMPRESSED_BYTES) {
                    throw IOException("图片原文件超过 128 MB，预览改用流式读取")
                }
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        }
    }

    private fun readOrientation(context: Context, uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
    }

    internal fun orientationMatrix(width: Int, height: Int, orientation: Int): Matrix {
        val matrix = Matrix()

        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> matrix.reset()
        }

        val bounds = RectF(0f, 0f, width.toFloat(), height.toFloat())
        matrix.mapRect(bounds)
        matrix.postTranslate(-bounds.left, -bounds.top)
        return matrix
    }

    internal fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = orientationMatrix(bitmap.width, bitmap.height, orientation)
        if (matrix.isIdentity) return bitmap

        val transformed = Bitmap.createBitmap(
            bitmap,
            0,
            0,
            bitmap.width,
            bitmap.height,
            matrix,
            true,
        )
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }

    private fun outputFileName(originalName: String, suffix: String): String {
        val cleanBase = originalName
            .substringBeforeLast('.', missingDelimiterValue = originalName)
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .take(60)
            .ifBlank { "image" }
        return "${cleanBase}_${suffix}.png"
    }

    private fun savePng(context: Context, bitmap: Bitmap, fileName: String): Uri {
        val resolver = context.contentResolver
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/图片分割",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val uri = resolver.insert(collection, values)
            ?: throw IOException("无法创建保存文件")

        try {
            resolver.openOutputStream(uri, "w")?.use { output ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                if (!ok) throw IOException("PNG 编码失败")
                output.flush()
            } ?: throw IOException("无法写入保存文件")

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (error: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw error
        }
    }
}

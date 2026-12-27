package com.doubao.imagesplitter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

data class ImageInfoDetails(
    val width: Int,
    val height: Int,
    val megapixels: String,
    val ratio: String,
    val mimeType: String,
    val fileSizeText: String,
    val dpiText: String,
    val cameraText: String,
    val shotTime: String,
    val exposureText: String,
    val orientationText: String,
    val hasGps: Boolean,
)

object ColorMath {
    fun hex(color: Int): String = String.format(Locale.US, "#%06X", color and 0xFFFFFF)

    /** 确定性最远点初始化 + k-means 聚类提取主色，按像素占比从高到低排序。 */
    fun dominantColors(pixels: IntArray, count: Int = 5, maxSamples: Int = 15000): List<Int> {
        if (pixels.isEmpty() || count <= 0) return emptyList()
        val opaque = ArrayList<Int>(minOf(pixels.size, maxSamples))
        val stride = maxOf(1, pixels.size / maxSamples)
        var i = 0
        while (i < pixels.size && opaque.size < maxSamples) {
            val p = pixels[i]
            if ((p ushr 24) >= 32) opaque.add(p)
            i += stride
        }
        if (opaque.isEmpty()) return emptyList()

        val k = minOf(count, opaque.size)
        val centers = ArrayList<FloatArray>(k)
        centers.add(floatArrayOf(((opaque[0] shr 16) and 255).toFloat(), ((opaque[0] shr 8) and 255).toFloat(), (opaque[0] and 255).toFloat()))
        while (centers.size < k) {
            var bestPixel = opaque[0]
            var bestDist = -1.0
            val step = maxOf(1, opaque.size / 4000)
            var idx = 0
            while (idx < opaque.size) {
                val p = opaque[idx]
                val r = ((p shr 16) and 255).toDouble()
                val g = ((p shr 8) and 255).toDouble()
                val b = (p and 255).toDouble()
                var minDist = Double.MAX_VALUE
                for (c in centers) {
                    val dr = r - c[0]; val dg = g - c[1]; val db = b - c[2]
                    val d = dr * dr + dg * dg + db * db
                    if (d < minDist) minDist = d
                }
                if (minDist > bestDist) {
                    bestDist = minDist
                    bestPixel = p
                }
                idx += step
            }
            centers.add(floatArrayOf(((bestPixel shr 16) and 255).toFloat(), ((bestPixel shr 8) and 255).toFloat(), (bestPixel and 255).toFloat()))
        }

        val assignments = IntArray(opaque.size)
        val counts = IntArray(k)
        repeat(10) {
            java.util.Arrays.fill(counts, 0)
            for (idx in opaque.indices) {
                val p = opaque[idx]
                val r = ((p shr 16) and 255).toFloat()
                val g = ((p shr 8) and 255).toFloat()
                val b = (p and 255).toFloat()
                var bestC = 0
                var bestD = Float.MAX_VALUE
                for (c in centers.indices) {
                    val center = centers[c]
                    val dr = r - center[0]; val dg = g - center[1]; val db = b - center[2]
                    val d = dr * dr + dg * dg + db * db
                    if (d < bestD) { bestD = d; bestC = c }
                }
                assignments[idx] = bestC
                counts[bestC]++
            }
            val sums = Array(k) { FloatArray(3) }
            for (idx in opaque.indices) {
                val c = assignments[idx]
                val p = opaque[idx]
                sums[c][0] += ((p shr 16) and 255).toFloat()
                sums[c][1] += ((p shr 8) and 255).toFloat()
                sums[c][2] += (p and 255).toFloat()
            }
            for (c in 0 until k) {
                if (counts[c] > 0) {
                    centers[c][0] = sums[c][0] / counts[c]
                    centers[c][1] = sums[c][1] / counts[c]
                    centers[c][2] = sums[c][2] / counts[c]
                }
            }
        }

        val order = (0 until k).sortedByDescending { counts[it] }
        val result = ArrayList<Int>(k)
        for (c in order) {
            if (counts[c] > 0) {
                val center = centers[c]
                val r = center[0].toInt().coerceIn(0, 255)
                val g = center[1].toInt().coerceIn(0, 255)
                val b = center[2].toInt().coerceIn(0, 255)
                result.add((255 shl 24) or (r shl 16) or (g shl 8) or b)
            }
        }
        return result
    }

    /** 解析 PNG pHYs 块中的真实像素密度（像素/米 -> DPI）。 */
    fun parsePngDpi(header: ByteArray): Pair<Float, Float>? {
        if (header.size < 33) return null
        val signature = byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10)
        for (i in 0 until 8) if (header[i] != signature[i]) return null
        var pos = 8
        while (pos + 12 <= header.size) {
            val length = ((header[pos].toInt() and 0xFF) shl 24) or
                ((header[pos + 1].toInt() and 0xFF) shl 16) or
                ((header[pos + 2].toInt() and 0xFF) shl 8) or
                (header[pos + 3].toInt() and 0xFF)
            if (length < 0 || pos + 12 + length > header.size) return null
            val type = String(header, pos + 4, 4, Charsets.US_ASCII)
            if (type == "pHYs" && length >= 9) {
                val base = pos + 8
                val ppmX = ((header[base].toInt() and 0xFF) shl 24) or ((header[base + 1].toInt() and 0xFF) shl 16) or
                    ((header[base + 2].toInt() and 0xFF) shl 8) or (header[base + 3].toInt() and 0xFF)
                val ppmY = ((header[base + 4].toInt() and 0xFF) shl 24) or ((header[base + 5].toInt() and 0xFF) shl 16) or
                    ((header[base + 6].toInt() and 0xFF) shl 8) or (header[base + 7].toInt() and 0xFF)
                val unit = header[base + 8].toInt() and 0xFF
                if (unit == 1 && ppmX > 0 && ppmY > 0) {
                    return Pair(ppmX * 0.0254f, ppmY * 0.0254f)
                }
                return null
            }
            if (type == "IDAT") return null
            pos += 12 + length
        }
        return null
    }
}

object ImageInspector {

    fun inspect(context: Context, uri: Uri): ImageInfoDetails {
        val dims = ImageSplitter.readDimensions(context, uri)
            ?: throw IOException("无法读取图片信息")
        val w = dims.width
        val h = dims.height
        val mp = String.format(Locale.US, "%.2f", w.toLong() * h.toLong() / 1_000_000.0) + " MP"
        val g = gcdOf(w, h)
        val rw = w / g
        val rh = h / g
        val ratio = if (rw <= 32 && rh <= 32) "$rw:$rh" else String.format(Locale.US, "%.2f:1", w.toFloat() / h)

        val sizeBytes = runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.Images.Media.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) it.getLong(0) else -1L
            }
        }.getOrNull() ?: -1L

        val mime = context.contentResolver.getType(uri) ?: "image/*"

        var dpiText = "未写入 DPI 信息"
        var camera = ""
        var shotTime = "未记录"
        var exposure = ""
        var orientationText = "正常"
        var hasGps = false

        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val headerBytes = readHeaderBytes(stream, 256 * 1024)
                if (headerBytes != null) {
                    ColorMath.parsePngDpi(headerBytes)?.let { (dx, dy) ->
                        dpiText = if (kotlin.math.abs(dx - dy) < 0.5f) {
                            String.format(Locale.US, "%.0f DPI", dx)
                        } else {
                            String.format(Locale.US, "%.0f × %.0f DPI", dx, dy)
                        }
                    }
                }
                context.contentResolver.openInputStream(uri)?.use { exifStream ->
                    val exif = ExifInterface(exifStream)
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE).orEmpty().trim()
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty().trim()
                    camera = listOf(make, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "未记录设备信息" }
                    shotTime = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                        ?: "未记录"
                    val exp = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()
                    val iso = exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
                        ?: exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0).takeIf { it > 0 }?.toString()
                    val parts = mutableListOf<String>()
                    if (exp != null && exp > 0) {
                        parts.add(if (exp >= 1) "${exp}s" else "1/${kotlin.math.round(1.0 / exp).toInt()}s")
                    }
                    if (iso != null) parts.add("ISO $iso")
                    exposure = parts.joinToString(" · ").ifBlank { "未记录曝光参数" }
                    if (dpiText.startsWith("未写入")) {
                        val xRes = exif.getAttribute(ExifInterface.TAG_X_RESOLUTION)?.toFloatOrNull()
                        val yRes = exif.getAttribute(ExifInterface.TAG_Y_RESOLUTION)?.toFloatOrNull()
                        if (xRes != null && xRes > 0) {
                            dpiText = String.format(Locale.US, "%.0f DPI", xRes)
                        } else if (yRes != null && yRes > 0) {
                            dpiText = String.format(Locale.US, "%.0f DPI", yRes)
                        }
                    }
                    orientationText = when (dims.orientation) {
                        ExifInterface.ORIENTATION_NORMAL -> "正常 (0°)"
                        ExifInterface.ORIENTATION_ROTATE_90 -> "旋转 90°"
                        ExifInterface.ORIENTATION_ROTATE_180 -> "旋转 180°"
                        ExifInterface.ORIENTATION_ROTATE_270 -> "旋转 270°"
                        else -> "带镜像/翻转方向 (tag ${dims.orientation})"
                    }
                    hasGps = exif.hasAttribute(ExifInterface.TAG_GPS_LATITUDE)
                }
            }
        }

        return ImageInfoDetails(
            width = w,
            height = h,
            megapixels = mp,
            ratio = ratio,
            mimeType = mime,
            fileSizeText = ImageIo.formatBytes(sizeBytes),
            dpiText = dpiText,
            cameraText = camera.ifBlank { "未记录设备信息" },
            shotTime = shotTime,
            exposureText = exposure.ifBlank { "未记录曝光参数" },
            orientationText = orientationText,
            hasGps = hasGps,
        )
    }

    /** 精确读取显示方向下 (x,y) 处的原图像素颜色（优先区域解码 1×1 像素，不经过预览缩略图）。 */
    fun pixelColorAt(context: Context, uri: Uri, x: Int, y: Int): Int {
        val dims = ImageSplitter.readDimensions(context, uri) ?: throw IOException("无法读取图片")
        val px = x.coerceIn(0, dims.width - 1)
        val py = y.coerceIn(0, dims.height - 1)
        runCatching {
            openRegionDecoder(context, uri)?.let { (decoder, pfd) ->
                try {
                    val rawSizeW = if (dims.orientation in SWAP_AXIS) dims.height else dims.width
                    val rawSizeH = if (dims.orientation in SWAP_AXIS) dims.width else dims.height
                    val rawToOriented = ImageSplitter.orientationMatrix(rawSizeW, rawSizeH, dims.orientation)
                    val inverse = Matrix().apply { rawToOriented.invert(this) }
                    val rectF = RectF()
                    inverse.mapRect(rectF, RectF(px.toFloat(), py.toFloat(), (px + 1).toFloat(), (py + 1).toFloat()))
                    val rawRect = Rect(
                        floor(rectF.left.toDouble()).toInt(),
                        floor(rectF.top.toDouble()).toInt(),
                        ceil(rectF.right.toDouble()).toInt(),
                        ceil(rectF.bottom.toDouble()).toInt(),
                    ).apply { intersect(0, 0, rawSizeW, rawSizeH) }
                    val opts = BitmapFactory.Options().apply {
                        inScaled = false
                        inDensity = Bitmap.DENSITY_NONE
                        inTargetDensity = Bitmap.DENSITY_NONE
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val crop = decoder.decodeRegion(rawRect, opts)
                    if (crop != null) {
                        val oriented = ImageSplitter.applyOrientation(crop, dims.orientation)
                        val color = oriented.getPixel(oriented.width / 2, oriented.height / 2)
                        if (!oriented.isRecycled) oriented.recycle()
                        return (255 shl 24) or (color and 0x00FFFFFF)
                    }
                } finally {
                    runCatching { decoder.recycle() }
                    runCatching { pfd.close() }
                }
            }
        }

        val full = ImageIo.decodeOriented(context, uri, maxPixels = 48_000_000L)
        return try {
            val fx = (px.toLong() * full.width / dims.width).toInt().coerceIn(0, full.width - 1)
            val fy = (py.toLong() * full.height / dims.height).toInt().coerceIn(0, full.height - 1)
            (255 shl 24) or (full.getPixel(fx, fy) and 0x00FFFFFF)
        } finally {
            if (!full.isRecycled) full.recycle()
        }
    }

    /** 精确裁出显示方向上的原像素区域（用于超分前后 1:1 像素细节对比）。 */
    fun cropExactRegion(context: Context, uri: Uri, orientedRect: Rect): Bitmap {
        val dims = ImageSplitter.readDimensions(context, uri) ?: throw IOException("无法读取图片尺寸")
        val safe = Rect(orientedRect).apply { intersect(0, 0, dims.width, dims.height) }
        require(safe.width() > 0 && safe.height() > 0) { "细节区域为空" }

        runCatching {
            openRegionDecoder(context, uri)?.let { (decoder, pfd) ->
                try {
                    val rawSizeW = if (dims.orientation in SWAP_AXIS) dims.height else dims.width
                    val rawSizeH = if (dims.orientation in SWAP_AXIS) dims.width else dims.height
                    val rawToOriented = ImageSplitter.orientationMatrix(rawSizeW, rawSizeH, dims.orientation)
                    val inverse = Matrix().apply { rawToOriented.invert(this) }
                    val rectF = RectF()
                    inverse.mapRect(rectF, RectF(safe))
                    val rawRect = Rect(
                        floor(rectF.left.toDouble()).toInt(),
                        floor(rectF.top.toDouble()).toInt(),
                        ceil(rectF.right.toDouble()).toInt(),
                        ceil(rectF.bottom.toDouble()).toInt(),
                    ).apply { intersect(0, 0, rawSizeW, rawSizeH) }
                    val opts = BitmapFactory.Options().apply {
                        inScaled = false
                        inDensity = Bitmap.DENSITY_NONE
                        inTargetDensity = Bitmap.DENSITY_NONE
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    val crop = decoder.decodeRegion(rawRect, opts)
                    if (crop != null) {
                        val oriented = ImageSplitter.applyOrientation(crop, dims.orientation)
                        if (oriented.width == safe.width() && oriented.height == safe.height()) {
                            return oriented
                        }
                        if (!oriented.isRecycled) oriented.recycle()
                    }
                } finally {
                    runCatching { decoder.recycle() }
                    runCatching { pfd.close() }
                }
            }
        }

        // 回退：一次性解码全图后裁切，并严格保持原图尺寸。
        val full = ImageIo.decodeOriented(context, uri, maxPixels = 100_000_000L)
        return try {
            if (full.width != dims.width || full.height != dims.height) {
                throw IOException("细节区域回退解码尺寸不一致")
            }
            Bitmap.createBitmap(full, safe.left, safe.top, safe.width(), safe.height()).let { crop ->
                if (crop === full) crop.copy(Bitmap.Config.ARGB_8888, false) else crop
            }
        } finally {
            if (!full.isRecycled) full.recycle()
        }
    }

    /** 只读文件头，用于解析 PNG pHYs 等块；不依赖 Java 9 的 readNBytes（Android 低版本没有）。 */
    private fun readHeaderBytes(stream: java.io.InputStream, limit: Int): ByteArray? {
        val buffer = ByteArray(limit)
        var total = 0
        while (total < limit) {
            val read = stream.read(buffer, total, limit - total)
            if (read <= 0) break
            total += read
        }
        if (total <= 0) return null
        return buffer.copyOf(total)
    }

    private fun openRegionDecoder(context: Context, uri: Uri): Pair<BitmapRegionDecoder, android.os.ParcelFileDescriptor>? {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        return try {
            val decoder = BitmapRegionDecoder.newInstance(pfd)
            Pair(decoder, pfd)
        } catch (t: Throwable) {
            runCatching { pfd.close() }
            null
        }
    }

    private val SWAP_AXIS = setOf(
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE,
    )

    private fun gcdOf(a: Int, b: Int): Int = if (b == 0) a.coerceAtLeast(1) else gcdOf(b, a % b)
}

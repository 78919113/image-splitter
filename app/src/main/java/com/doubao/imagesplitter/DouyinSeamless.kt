package com.doubao.imagesplitter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 抖音图文「两半拼起来看不到黑边」预设。
 *
 * 抖音图文没有拼接概念：两张图各自等比缩放进固定展示框，框比图宽的地方补黑底。
 * 所以只要两张半图的宽高比不完全等于展示框，滑到接缝就会露出两条黑边叠成的黑带。
 *
 * 做法：整图先居中裁成「两倍目标比例」的画布（每半正好等于目标比例），
 * 再缩放到固定的画布尺寸、一切两半，两张尺寸严格一致，平台就无处补黑。
 */
enum class DouyinTarget(
    val label: String,
    /** 每半的宽 */
    val halfWidth: Int,
    /** 每半的高 */
    val halfHeight: Int,
) {
    RATIO_3_4("3:4", 1080, 1440),
    RATIO_9_16("9:16", 1080, 1920);

    /** 整图画布：宽 = 两半并排，高 = 每半高 */
    val canvasWidth: Int get() = halfWidth * 2
    val canvasHeight: Int get() = halfHeight
    /** 整图必须先满足的宽高比（3:4 半图 → 3:2；9:16 半图 → 9:8） */
    fun canvasAspect(): Float = canvasWidth.toFloat() / canvasHeight.toFloat()

    val summary: String get() = "抖音图文 $label，每半 $halfWidth×$halfHeight"
}

object DouyinSeamless {

    /** 居中裁出画布比例的那块区域（放不进就只裁不补，尽量不动画面）。 */
    fun cropRect(width: Int, height: Int, target: DouyinTarget): Rect {
        val aspect = target.canvasAspect()
        val current = width.toFloat() / height.toFloat().coerceAtLeast(1f)
        val cropW: Int
        val cropH: Int
        if (current > aspect) {
            cropH = height
            cropW = (height * aspect).roundToInt().coerceIn(1, width)
        } else {
            cropW = width
            cropH = (width / aspect).roundToInt().coerceIn(1, height)
        }
        val left = ((width - cropW) / 2).coerceAtLeast(0)
        val top = ((height - cropH) / 2).coerceAtLeast(0)
        return Rect(left, top, left + cropW, top + cropH)
    }

    /** 预览用：裁掉多少，人话说明。 */
    fun cropSummary(width: Int, height: Int, target: DouyinTarget): String {
        val rect = cropRect(width, height, target)
        val cutW = width - rect.width()
        val cutH = height - rect.height()
        val full = String.format(
            Locale.US,
            "整图居中裁成 %s（%d×%d 比例）后缩放到 %d×%d，再一切两半 → 每半 %d×%d",
            if (target == DouyinTarget.RATIO_3_4) "3:2" else "9:8",
            if (target == DouyinTarget.RATIO_3_4) 3 else 9,
            if (target == DouyinTarget.RATIO_3_4) 2 else 8,
            target.canvasWidth,
            target.canvasHeight,
            target.halfWidth,
            target.halfHeight,
        )
        return when {
            cutW > 0 && cutH > 0 -> "$full；会裁掉左右共 $cutW px、上下共 $cutH px"
            cutW > 0 -> "$full；会裁掉左右各 ${cutW / 2} px"
            cutH > 0 -> "$full；会裁掉上下各 ${cutH / 2} px"
            else -> "$full；原图比例刚好，不用裁"
        }
    }

    suspend fun build(
        context: Context,
        image: LoadedImage,
        target: DouyinTarget,
        baseFileName: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<SavedImagePart> = withContext(Dispatchers.IO) {
        val rect = cropRect(image.width, image.height, target)
        onProgress(0, 2)
        val cropped = decodeRegion(context, image.uri, rect, image.width, image.height)
        val scaled = try {
            if (cropped.width == target.canvasWidth && cropped.height == target.canvasHeight) {
                cropped
            } else {
                Bitmap.createScaledBitmap(cropped, target.canvasWidth, target.canvasHeight, true).also {
                    if (it !== cropped) cropped.recycle()
                }
            }
        } catch (error: Throwable) {
            if (!cropped.isRecycled) cropped.recycle()
            throw error
        }

        val cleanBase = ImageIo.cleanBaseName(baseFileName)
        val parts = mutableListOf<SavedImagePart>()
        try {
            coroutineContext.ensureActive()
            val labels = listOf("第1张 · 左半", "第2张 · 右半")
            for (index in 0 until 2) {
                coroutineContext.ensureActive()
                val half = Bitmap.createBitmap(
                    scaled,
                    index * target.halfWidth,
                    0,
                    target.halfWidth,
                    target.halfHeight,
                )
                val part = ImageIo.writePendingBitmap(
                    context = context,
                    bitmap = half,
                    fileName = "${cleanBase}_part${index + 1}of2.png",
                    label = labels[index],
                    suffix = "切图",
                    mime = "image/png",
                )
                half.recycle()
                parts.add(part)
                onProgress(index + 1, 2)
            }
        } catch (error: Throwable) {
            parts.forEach { ImageIo.deleteQuietly(context, it.uri) }
            throw error
        } finally {
            if (!scaled.isRecycled) scaled.recycle()
        }
        parts.toList()
    }

    private fun decodeRegion(
        context: Context,
        uri: Uri,
        rect: Rect,
        orientedWidth: Int,
        orientedHeight: Int,
    ): Bitmap {
        val dimensions = ImageSplitter.readDimensions(context, uri)
            ?: throw IOException("无法读取图片尺寸")
        val rawWidth = if (dimensions.orientation in SWAP_AXIS) dimensions.height else dimensions.width
        val rawHeight = if (dimensions.orientation in SWAP_AXIS) dimensions.width else dimensions.height
        val rawToOriented = ImageSplitter.orientationMatrix(rawWidth, rawHeight, dimensions.orientation)
        val orientedToRaw = Matrix().apply { rawToOriented.invert(this) }
        val rawRectF = RectF()
        orientedToRaw.mapRect(rawRectF, RectF(rect))
        val rawRect = Rect(
            floor(rawRectF.left.toDouble()).toInt(),
            floor(rawRectF.top.toDouble()).toInt(),
            ceil(rawRectF.right.toDouble()).toInt(),
            ceil(rawRectF.bottom.toDouble()).toInt(),
        )
        rawRect.intersect(0, 0, rawWidth, rawHeight)

        var pfd: ParcelFileDescriptor? = null
        var decoder: BitmapRegionDecoder? = null
        try {
            pfd = context.contentResolver.openFileDescriptor(uri, "r")
            decoder = pfd?.let { BitmapRegionDecoder.newInstance(it) }
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
                inDensity = Bitmap.DENSITY_NONE
                inTargetDensity = Bitmap.DENSITY_NONE
            }
            val raw = decoder?.decodeRegion(rawRect, options)
            if (raw != null) {
                return ImageSplitter.applyOrientation(raw, dimensions.orientation)
            }
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
        } finally {
            runCatching { decoder?.recycle() }
            runCatching { pfd?.close() }
        }
        // 回退：整图解码后居中裁（部分格式 / 模拟器不支持区域解码）
        val full = ImageIo.decodeOriented(context, uri, maxPixels = 100_000_000L)
        try {
            if (full.width != orientedWidth || full.height != orientedHeight) {
                throw IOException("整图解码尺寸与原图不一致")
            }
            return Bitmap.createBitmap(full, rect.left, rect.top, rect.width(), rect.height())
        } finally {
            if (!full.isRecycled) full.recycle()
        }
    }

    private val SWAP_AXIS = setOf(
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE,
    )
}

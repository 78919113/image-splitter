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
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

enum class CutMode(val label: String) {
    HALF("对半切"),
    MULTI("多刀切"),
    GRID("宫格切"),
    FIXED("长图定高切"),
}

data class CutSpec(
    val mode: CutMode = CutMode.HALF,
    val direction: SplitDirection = SplitDirection.VERTICAL,
    val halfPosition: Int = 0,
    val cutLines: List<Int> = emptyList(),
    val gridRows: Int = 3,
    val gridCols: Int = 3,
    val sliceSize: Int = 1000,
    val overlap: Int = 0,
)

object CutPlanner {

    /** 根据显示方向（EXIF 摆正后）计算每块精确像素矩形，保证全覆盖、不重叠、不丢边。 */
    fun planRects(width: Int, height: Int, spec: CutSpec): List<Pair<Rect, String>> {
        require(width > 0 && height > 0) { "图片尺寸无效" }
        return when (spec.mode) {
            CutMode.HALF -> {
                val total = if (spec.direction == SplitDirection.VERTICAL) width else height
                val cut = if (spec.halfPosition in 1 until total) spec.halfPosition else total / 2
                if (spec.direction == SplitDirection.VERTICAL) {
                    listOf(
                        Rect(0, 0, cut, height) to "左半",
                        Rect(cut, 0, width, height) to "右半",
                    )
                } else {
                    listOf(
                        Rect(0, 0, width, cut) to "上半",
                        Rect(0, cut, width, height) to "下半",
                    )
                }
            }

            CutMode.MULTI -> {
                val total = if (spec.direction == SplitDirection.VERTICAL) width else height
                val bounds = mutableListOf(0)
                bounds.addAll(spec.cutLines.filter { it in 1 until total }.distinct().sorted())
                bounds.add(total)
                bounds.zipWithNext().mapIndexed { index, (a, b) ->
                    val rect = if (spec.direction == SplitDirection.VERTICAL) {
                        Rect(a, 0, b, height)
                    } else {
                        Rect(0, a, width, b)
                    }
                    rect to "第${index + 1}块"
                }
            }

            CutMode.GRID -> {
                val rows = spec.gridRows.coerceIn(1, 9)
                val cols = spec.gridCols.coerceIn(1, 9)
                val result = ArrayList<Pair<Rect, String>>(rows * cols)
                for (r in 0 until rows) {
                    val top = ((r.toLong() * height) / rows).toInt()
                    val bottom = (((r + 1).toLong() * height) / rows).toInt()
                    for (c in 0 until cols) {
                        val left = ((c.toLong() * width) / cols).toInt()
                        val right = (((c + 1).toLong() * width) / cols).toInt()
                        val label = if (rows == 1) "第${c + 1}块" else "第${r + 1}行第${c + 1}列"
                        result.add(Rect(left, top, right, bottom) to label)
                    }
                }
                result
            }

            CutMode.FIXED -> {
                val total = if (spec.direction == SplitDirection.VERTICAL) width else height
                val size = spec.sliceSize.coerceIn(16, total.coerceAtLeast(16))
                val ov = spec.overlap.coerceIn(0, (size - 16).coerceAtLeast(0))
                val step = (size - ov).coerceAtLeast(1)
                val result = ArrayList<Pair<Rect, String>>()
                var start = 0
                var guard = 0
                while (start < total && guard < 2000) {
                    guard++
                    val end = minOf(total, start + size)
                    val rect = if (spec.direction == SplitDirection.VERTICAL) {
                        Rect(start, 0, end, height)
                    } else {
                        Rect(0, start, width, end)
                    }
                    result.add(rect to "第${result.size + 1}段")
                    if (end >= total) break
                    start += step
                }
                result
            }
        }
    }

    fun summaryOf(rects: List<Pair<Rect, String>>, verticalAxis: Boolean): String {
        if (rects.isEmpty()) return "0 块"
        val sizes = rects.map { if (verticalAxis) it.first.width() else it.first.height() }
        return if (sizes.distinct().size == 1) {
            "共 ${rects.size} 块，每块 ${sizes.first()} px"
        } else {
            "共 ${rects.size} 块（${sizes.joinToString(" / ")} px）"
        }
    }
}

object MultiSplitEngine {
    suspend fun splitAndSave(
        context: Context,
        uri: Uri,
        rects: List<Rect>,
        labels: List<String>,
        baseFileName: String,
        publish: Boolean = true,
        /** null = 保持原像素无损 PNG；非 null = 按输出规格（长边 / 体积 / 格式 / 留白）落地 */
        spec: OutputSpec? = null,
        /** 每块切完自动裁掉四周纯色边（黑边 / 白边），只裁像素不重采样 */
        trimEdges: Boolean = false,
        onProgress: (done: Int, total: Int) -> Unit,
    ): List<SavedImagePart> = withContext(Dispatchers.IO) {
        require(rects.isNotEmpty()) { "没有可切分的区域" }
        val dimensions = ImageSplitter.readDimensions(context, uri)
            ?: throw IOException("无法读取图片尺寸")
        val rawWidth = if (dimensions.orientation in SWAP_AXIS) dimensions.height else dimensions.width
        val rawHeight = if (dimensions.orientation in SWAP_AXIS) dimensions.width else dimensions.height
        val rawToOriented = ImageSplitter.orientationMatrix(rawWidth, rawHeight, dimensions.orientation)
        val orientedToRaw = Matrix().apply { rawToOriented.invert(this) }

        val cleanBase = ImageIo.cleanBaseName(baseFileName)
        val total = rects.size
        val saved = mutableListOf<SavedImagePart>()
        var completedIndex = 0

        fun saveOne(src: Bitmap, index: Int): SavedImagePart {
            val expected = rects[index]
            // 先按块裁掉纯色边，再核对尺寸：裁过的那块尺寸本来就会变小，不再强校验
            var bitmap = src
            var trimmed = false
            if (trimEdges) {
                val result = runCatching { EdgeTrim.trim(src) }.getOrNull()
                if (result != null && result.trimmed) {
                    bitmap = result.bitmap
                    trimmed = true
                    if (bitmap !== src) src.recycle()
                }
            }
            if (!trimmed && (bitmap.width != expected.width() || bitmap.height != expected.height())) {
                val bw = bitmap.width
                val bh = bitmap.height
                bitmap.recycle()
                throw IOException("切分块像素尺寸异常：${bw}×${bh}，期望 ${expected.width()}×${expected.height()}")
            }
            val label = labels.getOrElse(index) { "第${index + 1}块" }
            val part = when {
                publish -> ImageIo.saveBitmapWithExactName(
                    context,
                    bitmap,
                    "${cleanBase}_part${index + 1}of${total}.png",
                    "image/png",
                    label,
                )
                spec != null -> OutputComposer.writePending(
                    context = context,
                    bitmap = bitmap,
                    baseFileName = baseFileName,
                    label = label,
                    suffix = "切图",
                    index = index,
                    spec = spec,
                )
                else -> {
                    // 只写应用私有目录：用户点「保存全部」才进相册
                    val fileName = "${cleanBase}_part${index + 1}of${total}.png"
                    ImageIo.writePendingBitmap(context, bitmap, fileName, label, "切图", "image/png")
                }
            }
            bitmap.recycle()
            return part
        }

        try {
            onProgress(0, total)
            // 第一优先级：BitmapRegionDecoder 只解码每块需要的像素区域。
            try {
                var pfd: ParcelFileDescriptor? = context.contentResolver.openFileDescriptor(uri, "r")
                var decoder: BitmapRegionDecoder? = pfd?.let { BitmapRegionDecoder.newInstance(it) }
                try {
                    while (completedIndex < total) {
                        coroutineContext.ensureActive()
                        val rect = rects[completedIndex]
                        val rawRectF = RectF()
                        orientedToRaw.mapRect(rawRectF, RectF(rect))
                        val rawRect = Rect(
                            floor(rawRectF.left.toDouble()).toInt(),
                            floor(rawRectF.top.toDouble()).toInt(),
                            ceil(rawRectF.right.toDouble()).toInt(),
                            ceil(rawRectF.bottom.toDouble()).toInt(),
                        )
                        rawRect.intersect(0, 0, rawWidth, rawHeight)
                        val options = BitmapFactory.Options().apply {
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                            inScaled = false
                            inDensity = Bitmap.DENSITY_NONE
                            inTargetDensity = Bitmap.DENSITY_NONE
                        }
                        val rawCrop = decoder?.decodeRegion(rawRect, options)
                            ?: throw IOException("区域解码失败")
                        val oriented = ImageSplitter.applyOrientation(rawCrop, dimensions.orientation)
                        val part = saveOne(oriented, completedIndex)
                        saved.add(part)
                        completedIndex++
                        onProgress(completedIndex, total)
                    }
                } finally {
                    runCatching { decoder?.recycle() }
                    runCatching { pfd?.close() }
                    decoder = null
                    pfd = null
                }
            } catch (regionFailure: Throwable) {
                if (regionFailure is kotlinx.coroutines.CancellationException) throw regionFailure
                // 回退整图解码（部分格式/模拟器不支持 BitmapRegionDecoder），从上次成功的下一块继续。
                if (completedIndex < total) {
                    val full = ImageIo.decodeOriented(context, uri, maxPixels = 100_000_000L)
                    try {
                        if (full.width != dimensions.width || full.height != dimensions.height) {
                            throw IOException("整图解码尺寸与原图不一致，已停止导出")
                        }
                        while (completedIndex < total) {
                            coroutineContext.ensureActive()
                            val rect = rects[completedIndex]
                            val crop = Bitmap.createBitmap(full, rect.left, rect.top, rect.width(), rect.height())
                            val part = saveOne(crop, completedIndex)
                            saved.add(part)
                            completedIndex++
                            onProgress(completedIndex, total)
                        }
                    } finally {
                        if (!full.isRecycled) full.recycle()
                    }
                }
            }
            saved.toList()
        } catch (error: Throwable) {
            // 中途失败或取消时清理本次已写了一半的块，避免相册里留下残缺的宫格。
            saved.forEach { ImageIo.deleteQuietly(context, it.uri) }
            throw error
        }
    }

    private val SWAP_AXIS = setOf(
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE,
    )
}

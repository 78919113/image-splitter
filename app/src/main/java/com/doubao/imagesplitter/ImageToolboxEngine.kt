package com.doubao.imagesplitter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

enum class StitchDirection(val label: String) {
    VERTICAL("上下竖拼"),
    HORIZONTAL("左右横拼"),
}

object ImageToolboxEngine {

    /** 无损拼接：每张图都按自己的原始像素绘制，不做缩放；画布不够时居中补齐背景色和间距。 */
    suspend fun stitch(
        context: Context,
        uris: List<Uri>,
        direction: StitchDirection,
        gapPx: Int,
        backgroundColor: Int,
        onProgress: (progress: Float, text: String) -> Unit,
    ): SavedImagePart = withContext(Dispatchers.IO) {
        if (uris.size < 2) throw IllegalArgumentException("请至少选择 2 张图片再拼接")
        if (uris.size > 20) throw IllegalArgumentException("单次最多拼接 20 张图片")
        val bitmaps = mutableListOf<Bitmap>()
        try {
            uris.forEachIndexed { index, uri ->
                coroutineContext.ensureActive()
                onProgress(0.05f + 0.45f * (index.toFloat() / uris.size), "正在读取第 ${index + 1} / ${uris.size} 张原图…")
                bitmaps.add(ImageIo.decodeOriented(context, uri, maxPixels = 32_000_000L))
            }

            val gap = gapPx.coerceIn(0, 200)
            val maxDim = if (direction == StitchDirection.VERTICAL) {
                bitmaps.maxOf { it.width }
            } else {
                bitmaps.maxOf { it.height }
            }
            val crossSum = bitmaps.sumOf {
                if (direction == StitchDirection.VERTICAL) it.height.toLong() else it.width.toLong()
            }
            val canvasW: Int
            val canvasH: Int
            if (direction == StitchDirection.VERTICAL) {
                canvasW = maxDim
                canvasH = (crossSum + gap.toLong() * (bitmaps.size - 1)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            } else {
                canvasW = (crossSum + gap.toLong() * (bitmaps.size - 1)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                canvasH = maxDim
            }
            val totalPixels = canvasW.toLong() * canvasH.toLong()
            if (canvasW > 24000 || canvasH > 24000 || totalPixels > 48_000_000L) {
                throw IllegalArgumentException(
                    "拼接后尺寸为 ${canvasW}×${canvasH}（超过单张 4800 万像素或 24000 边长上限）。请减少拼接张数或先切分图片。",
                )
            }

            onProgress(0.6f, "正在按原像素合成画布…")
            val canvasBitmap = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(canvasBitmap)
                canvas.drawColor(backgroundColor)
                var cursor = 0
                bitmaps.forEach { bmp ->
                    if (direction == StitchDirection.VERTICAL) {
                        val left = (canvasW - bmp.width) / 2
                        canvas.drawBitmap(bmp, left.toFloat(), cursor.toFloat(), null)
                        cursor += bmp.height + gap
                    } else {
                        val top = (canvasH - bmp.height) / 2
                        canvas.drawBitmap(bmp, cursor.toFloat(), top.toFloat(), null)
                        cursor += bmp.width + gap
                    }
                }

                onProgress(0.85f, "正在编码无损 PNG…")
                ImageIo.saveBitmap(
                    context = context,
                    bitmap = canvasBitmap,
                    baseName = "拼接_${bitmaps.size}张",
                    format = ExportFormat.PNG,
                    quality = 100,
                ).copy(label = "无损拼接结果（${bitmaps.size} 张）")
            } finally {
                if (!canvasBitmap.isRecycled) canvasBitmap.recycle()
            }
        } finally {
            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }
    }


    /**
     * 网格模板拼图：cols 统一列数，行数按张数自动算；每格统一尺寸（取全体最大宽高），
     * 图按比例缩放居中填进格子，不裁掉任何一边。适合长图分栏、两图对比、九宫格封面。
     */
    suspend fun gridStitch(
        context: Context,
        uris: List<Uri>,
        cols: Int,
        gapPx: Int,
        backgroundColor: Int,
        onProgress: (progress: Float, text: String) -> Unit,
    ): SavedImagePart = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) throw IllegalArgumentException("请至少选择 1 张图片")
        if (uris.size > 20) throw IllegalArgumentException("单次最多 20 张图片")
        val columns = cols.coerceIn(1, 6)
        val bitmaps = mutableListOf<Bitmap>()
        try {
            uris.forEachIndexed { index, uri ->
                coroutineContext.ensureActive()
                onProgress(0.05f + 0.45f * (index.toFloat() / uris.size), "正在读取第 ${index + 1} / ${uris.size} 张原图…")
                bitmaps.add(ImageIo.decodeOriented(context, uri, maxPixels = 24_000_000L))
            }

            val rows = (bitmaps.size + columns - 1) / columns
            val cellW = bitmaps.maxOf { it.width }
            val cellH = bitmaps.maxOf { it.height }
            val gap = gapPx.coerceIn(0, 200)
            val canvasW = (columns * cellW.toLong() + gap.toLong() * (columns - 1)).coerceAtMost(20000L).toInt()
            val canvasH = (rows * cellH.toLong() + gap.toLong() * (rows - 1)).coerceAtMost(20000L).toInt()
            if (canvasW.toLong() * canvasH.toLong() > 48_000_000L) {
                throw IllegalArgumentException(
                    "网格拼图为 ${canvasW}×${canvasH}，超过 4800 万像素上限；请减少张数或先压缩原图。",
                )
            }

            onProgress(0.6f, "正在按网格合成画布…")
            val canvasBitmap = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(canvasBitmap)
                canvas.drawColor(backgroundColor)
                bitmaps.forEachIndexed { index, bmp ->
                    val r = index / columns
                    val c = index % columns
                    val cellLeft = c * (cellW + gap)
                    val cellTop = r * (cellH + gap)
                    val scale = minOf(cellW.toFloat() / bmp.width, cellH.toFloat() / bmp.height)
                    val w = (bmp.width * scale).toInt().coerceAtLeast(1)
                    val h = (bmp.height * scale).toInt().coerceAtLeast(1)
                    val left = cellLeft + (cellW - w) / 2
                    val top = cellTop + (cellH - h) / 2
                    val dst = android.graphics.Rect(left, top, left + w, top + h)
                    canvas.drawBitmap(bmp, null, dst, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                }

                onProgress(0.85f, "正在编码无损 PNG…")
                ImageIo.saveBitmap(
                    context = context,
                    bitmap = canvasBitmap,
                    baseName = "网格_${columns}列${bitmaps.size}张",
                    format = ExportFormat.PNG,
                    quality = 100,
                ).copy(label = "网格拼图结果（${bitmaps.size} 张 · ${columns} 列）")
            } finally {
                if (!canvasBitmap.isRecycled) canvasBitmap.recycle()
            }
        } finally {
            bitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    suspend fun convert(
        context: Context,
        uri: Uri,
        baseFileName: String,
        format: ExportFormat,
        quality: Int,
        targetMaxBytes: Long?,
        onProgress: (progress: Float, text: String) -> Unit,
    ): ConvertResult = withContext(Dispatchers.IO) {
        onProgress(0.1f, "正在解码原图…")
        val bitmap = ImageIo.decodeOriented(context, uri, maxPixels = 48_000_000L)
        try {
            onProgress(0.45f, "正在按 ${format.label} 编码…")
            if (format.lossless && targetMaxBytes != null) {
                throw IllegalArgumentException("无损格式不能靠调质量压进指定体积，请改用 JPG 或 WebP 有损格式，或关闭体积限制。")
            }

            val encoded: Triple<Int, ByteArray, Boolean> = if (targetMaxBytes != null && !format.lossless) {
                CompressionPlanner.findBestQuality(targetMaxBytes) { q ->
                    ImageIo.compressToBytes(bitmap, format, q)
                }
            } else {
                val bytes = ImageIo.compressToBytes(bitmap, format, quality)
                Triple(quality, bytes, true)
            }

            onProgress(0.85f, "正在保存到相册…")
            val part = ImageIo.saveEncoded(
                context = context,
                bytes = encoded.second,
                baseFileName = baseFileName,
                format = format,
                width = bitmap.width,
                height = bitmap.height,
                label = "${format.label}转换",
            )
            ConvertResult(
                part = part,
                bytes = encoded.second.size.toLong(),
                qualityUsed = encoded.first,
                reachedTarget = encoded.third,
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }
}

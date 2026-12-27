package com.doubao.imagesplitter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 输出规格：切图 / 批量切图共用的一套「落地约束」。
 * - maxEdge：长边像素上限（null = 不限制，保持原像素）
 * - maxBytes：文件体积上限（null = 不限制；仅对无损格式之外的体积压缩有效）
 * - format：输出编码格式
 * - padFraction：给每块四周补白边的比例（0..0.12，0 = 不留白），宫格发布时统一间距用
 */
data class OutputSpec(
    val maxEdge: Int? = null,
    val maxBytes: Long? = null,
    val format: ExportFormat = ExportFormat.PNG,
    val padFraction: Float = 0f,
) {
    val hasSizeLimit: Boolean get() = maxEdge != null || maxBytes != null
    val hasPadding: Boolean get() = padFraction > 0f

    val summary: String
        get() {
            val parts = buildList {
                add(format.label)
                maxEdge?.let { add("长边 ≤ ${it}px") }
                maxBytes?.let { add("≤ ${ImageIo.formatBytes(it)}") }
                if (hasPadding) add("留白 ${(padFraction * 100).roundToInt()}%")
            }
            return parts.joinToString(" · ")
        }
}

val LOSSLESS_SPEC = OutputSpec()

object OutputComposer {

    /** 先补白边，再按 maxEdge 等比缩小；返回的位图可能是新对象，调用方负责回收。 */
    fun stage(bitmap: Bitmap, spec: OutputSpec): Bitmap {
        var current = bitmap
        if (spec.hasPadding) {
            val padX = max(1, (current.width * spec.padFraction).roundToInt())
            val padY = max(1, (current.height * spec.padFraction).roundToInt())
            val padded = Bitmap.createBitmap(
                current.width + padX * 2,
                current.height + padY * 2,
                Bitmap.Config.ARGB_8888,
            )
            Canvas(padded).apply {
                drawColor(Color.WHITE)
                drawBitmap(current, padX.toFloat(), padY.toFloat(), null)
            }
            if (current !== bitmap && !current.isRecycled) current.recycle()
            current = padded
        }

        val edgeCap = spec.maxEdge
        if (edgeCap != null) {
            val longest = max(current.width, current.height)
            if (longest > edgeCap) {
                val scale = edgeCap.toFloat() / longest
                val w = max(1, (current.width * scale).roundToInt())
                val h = max(1, (current.height * scale).roundToInt())
                val scaled = Bitmap.createScaledBitmap(current, w, h, true)
                if (current !== bitmap && !current.isRecycled) current.recycle()
                current = scaled
            }
        }
        return current
    }

    /** 编码成字节；有体积上限且格式有损时二分找最高质量。返回 (bytes, quality, reached)。 */
    fun encode(bitmap: Bitmap, spec: OutputSpec): Triple<ByteArray, Int, Boolean> {
        val target = spec.maxBytes
        return if (target != null && !spec.format.lossless) {
            val result = CompressionPlanner.findBestQuality(target) { q ->
                ImageIo.compressToBytes(bitmap, spec.format, q)
            }
            Triple(result.second, result.first, result.third)
        } else {
            val bytes = ImageIo.compressToBytes(bitmap, spec.format, 100)
            val reached = target == null || bytes.size.toLong() <= target
            Triple(bytes, 100, reached)
        }
    }

    /**
     * 按规格把一块写进待保存目录（不进相册）。返回的 part 已是目标尺寸 / 目标格式。
     * 体积上限在无损格式下无法满足时会抛出 IOException，避免静默输出超限文件。
     */
    fun writePending(
        context: Context,
        bitmap: Bitmap,
        baseFileName: String,
        label: String,
        suffix: String,
        index: Int,
        spec: OutputSpec,
    ): SavedImagePart {
        val staged = stage(bitmap, spec)
        try {
            val (bytes, _, reached) = encode(staged, spec)
            if (!reached) {
                throw IOException(
                    "「$label」在最低质量下仍有 ${ImageIo.formatBytes(bytes.size.toLong())}，" +
                        "超过 ${ImageIo.formatBytes(spec.maxBytes ?: 0)}；请改小长边或改用有损格式。",
                )
            }
            val fileName = "${ImageIo.cleanBaseName(baseFileName)}_part${index + 1}.${spec.format.ext}"
            val file = ImageIo.newPendingFile(context, fileName)
            java.io.FileOutputStream(file).use { out ->
                out.write(bytes)
                out.flush()
            }
            return SavedImagePart(
                label = label,
                suffix = suffix,
                uri = android.net.Uri.fromFile(file),
                width = staged.width,
                height = staged.height,
                fileName = fileName,
            )
        } finally {
            if (staged !== bitmap && !staged.isRecycled) staged.recycle()
        }
    }
}

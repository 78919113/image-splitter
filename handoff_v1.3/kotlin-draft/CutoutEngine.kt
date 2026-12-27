package com.doubao.imagesplitter

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.IOException
import java.nio.FloatBuffer
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class CutoutResult(
    val part: SavedImagePart,
    val preview: ImageBitmap,
    val sizeNote: String?,
)

object CutoutMath {
    const val INPUT_SIZE = 320

    /** 与 rembg U2netpSession 一致：先除以本图最大像素亮度，再做 mean/std 标准化。 */
    fun toNormalizedTensor(pixels: IntArray, out: FloatArray) {
        require(pixels.size == INPUT_SIZE * INPUT_SIZE)
        require(out.size >= 3 * INPUT_SIZE * INPUT_SIZE)
        val plane = INPUT_SIZE * INPUT_SIZE
        var maxVal = 1
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            if (r > maxVal) maxVal = r
            if (g > maxVal) maxVal = g
            if (b > maxVal) maxVal = b
        }
        val denom = maxVal.toFloat()
        val meanR = 0.485f; val meanG = 0.456f; val meanB = 0.406f
        val stdR = 0.229f; val stdG = 0.224f; val stdB = 0.225f
        for (i in 0 until plane) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF) / denom
            val g = ((p shr 8) and 0xFF) / denom
            val b = (p and 0xFF) / denom
            out[i] = (r - meanR) / stdR
            out[plane + i] = (g - meanG) / stdG
            out[plane * 2 + i] = (b - meanB) / stdB
        }
    }

    fun minMaxNormalize(raw: FloatArray): FloatArray {
        if (raw.isEmpty()) return FloatArray(0)
        var min = raw[0]
        var max = raw[0]
        for (v in raw) {
            if (v < min) min = v
            if (v > max) max = v
        }
        val span = max - min
        val out = FloatArray(raw.size)
        if (span < 1e-6f) return out
        for (i in raw.indices) out[i] = ((raw[i] - min) / span).coerceIn(0f, 1f)
        return out
    }

    /** edgeStrength=0 保留原始软蒙版；越大边缘越利落。 */
    fun applyEdgeContrast(rawAlpha: Float, edgeStrength: Float): Float {
        val s = edgeStrength.coerceIn(0f, 1f)
        val lo = 0.44f * s
        val hi = 1f - lo
        return ((rawAlpha - lo) / (hi - lo)).coerceIn(0f, 1f)
    }

    fun bilinearSample(mask: FloatArray, width: Int, height: Int, x: Float, y: Float): Float {
        val fx = x.coerceIn(0f, (width - 1).toFloat())
        val fy = y.coerceIn(0f, (height - 1).toFloat())
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = minOf(width - 1, x0 + 1)
        val y1 = minOf(height - 1, y0 + 1)
        val dx = fx - x0
        val dy = fy - y0
        val top = mask[y0 * width + x0] * (1f - dx) + mask[y0 * width + x1] * dx
        val bottom = mask[y1 * width + x0] * (1f - dx) + mask[y1 * width + x1] * dx
        return top * (1f - dy) + bottom * dy
    }

    fun withAlpha(rgbPixel: Int, alpha01: Float): Int {
        val a = (alpha01.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        return (a shl 24) or (rgbPixel and 0x00FFFFFF)
    }
}

object CutoutEngine {
    private const val MODEL_ASSET = "models/u2netp.onnx"

    suspend fun cutout(
        context: Context,
        uri: Uri,
        baseFileName: String,
        edgeStrength: Float,
        onProgress: (progress: Float, text: String) -> Unit,
    ): CutoutResult = withContext(Dispatchers.IO) {
        val originalDims = ImageSplitter.readDimensions(context, uri)
            ?: throw IOException("无法读取原图尺寸")
        onProgress(0.05f, "正在读取原图像素…")

        val source = ImageIo.decodeOriented(context, uri, maxPixels = 32_000_000L)
        try {
            val width = source.width
            val height = source.height
            val sizeNote = if (width != originalDims.width || height != originalDims.height) {
                "原图过大，抠图输出尺寸为 ${width}×${height} px"
            } else null

            onProgress(0.18f, "正在缩放输入给抠图模型…")
            val scaled = Bitmap.createScaledBitmap(source, CutoutMath.INPUT_SIZE, CutoutMath.INPUT_SIZE, true)
            val pixels = IntArray(CutoutMath.INPUT_SIZE * CutoutMath.INPUT_SIZE)
            scaled.getPixels(pixels, 0, CutoutMath.INPUT_SIZE, 0, 0, CutoutMath.INPUT_SIZE, CutoutMath.INPUT_SIZE)
            if (!scaled.isRecycled) scaled.recycle()

            val input = FloatArray(3 * CutoutMath.INPUT_SIZE * CutoutMath.INPUT_SIZE)
            CutoutMath.toNormalizedTensor(pixels, input)

            val env = OrtEnvironment.getEnvironment()
            runCatching { env.setTelemetry(false) }
            val modelBytes = context.assets.open(MODEL_ASSET).use { it.readBytes() }

            onProgress(0.3f, "本地 AI 正在识别主体轮廓…")
            val maskRaw = run {
                val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
                options.use {
                    env.createSession(modelBytes, it).use { session ->
                        coroutineContext.ensureActive()
                        val name = session.inputNames.first()
                        val shape = longArrayOf(1, 3, CutoutMath.INPUT_SIZE.toLong(), CutoutMath.INPUT_SIZE.toLong())
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { tensor ->
                            session.run(mapOf(name to tensor)).use { output ->
                                val outTensor = output[0] as OnnxTensor
                                val fb = outTensor.floatBuffer
                                val count = minOf(fb.remaining(), CutoutMath.INPUT_SIZE * CutoutMath.INPUT_SIZE)
                                val raw = FloatArray(CutoutMath.INPUT_SIZE * CutoutMath.INPUT_SIZE)
                                fb.get(raw, 0, count)
                                CutoutMath.minMaxNormalize(raw)
                            }
                        }
                    }
                }
            }

            onProgress(0.62f, "正在生成无损透明 PNG…")
            val clean = ImageIo.cleanBaseName(baseFileName)
            val fileName = "${clean}_抠图_${System.currentTimeMillis() % 100000}.png"
            val pendingUri = ImageIo.beginPending(context, fileName, "image/png")
            try {
                context.contentResolver.openOutputStream(pendingUri, "w")?.use { stream ->
                    PngStreamWriter(stream, width, height).use { writer ->
                        val srcRow = IntArray(width)
                        val outRow = IntArray(width)
                        for (y in 0 until height) {
                            if (y and 15 == 0) {
                                coroutineContext.ensureActive()
                                onProgress(0.62f + 0.35f * (y.toFloat() / height), "正在逐行写入透明像素 $y / $height")
                            }
                            source.getPixels(srcRow, 0, width, 0, y, width, 1)
                            val fy = (y + 0.5f) * CutoutMath.INPUT_SIZE.toFloat() / height - 0.5f
                            for (x in 0 until width) {
                                val fx = (x + 0.5f) * CutoutMath.INPUT_SIZE.toFloat() / width - 0.5f
                                val rawAlpha = CutoutMath.bilinearSample(
                                    maskRaw, CutoutMath.INPUT_SIZE, CutoutMath.INPUT_SIZE, fx, fy,
                                )
                                val alpha = CutoutMath.applyEdgeContrast(rawAlpha, edgeStrength)
                                outRow[x] = CutoutMath.withAlpha(srcRow[x], alpha)
                            }
                            writer.writeRowArgb(outRow, 0)
                        }
                        writer.finish()
                    }
                } ?: throw IOException("无法写入抠图文件")
                ImageIo.finishPending(context, pendingUri)
            } catch (error: Throwable) {
                ImageIo.deleteQuietly(context, pendingUri)
                throw error
            }

            onProgress(1f, "完成")
            val part = SavedImagePart(
                label = "透明底抠图",
                suffix = "抠图",
                uri = pendingUri,
                width = width,
                height = height,
                fileName = fileName,
            )
            val previewBitmap = ImageSplitter.decodePreview(context, pendingUri, maxEdge = 1400)
            CutoutResult(part = part, preview = previewBitmap.asImageBitmap(), sizeNote = sizeNote)
        } finally {
            if (!source.isRecycled) source.recycle()
        }
    }
}

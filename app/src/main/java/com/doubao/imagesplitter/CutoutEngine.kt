package com.doubao.imagesplitter

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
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

/**
 * 抠图模型：轻量 u2netp（4.7MB，320 输入）与 isnet-general-use（170MB，1024 输入）。
 *
 * 预处理口径（rembg 的 session 定义，搞错一步蒙版就废）：
 * - u2netp：x/255 → 减 ImageNet 均值 → 除 ImageNet 标准差；
 * - isnet-general-use：x/255 → 减 0.5 → 除以 1.0（**不是** ImageNet 均值）。
 * 之前 isnet 错用了 ImageNet 均值/标准差，输入被压到 -2.1~1.3（模型只见过 -0.5~0.5），
 * 输出就退化成一片边缘噪声——也就是用户看到的"高清扣的全是边边、还不如轻量"。
 */
private val U2NETP_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
private val U2NETP_STD = floatArrayOf(0.229f, 0.224f, 0.225f)
private val ISNET_MEAN = floatArrayOf(0.5f, 0.5f, 0.5f)
private val ISNET_STD = floatArrayOf(1.0f, 1.0f, 1.0f)

enum class MattingModel(
    val assetName: String,
    val inputSize: Int,
    val mean: FloatArray,
    val std: FloatArray,
    val title: String,
    val description: String,
) {
    LIGHT(
        assetName = "models/u2netp.onnx",
        inputSize = 320,
        mean = U2NETP_MEAN,
        std = U2NETP_STD,
        title = "轻量 320",
        description = "u2netp 4.7MB，320×320 输入，速度最快，细节与边缘较弱。",
    ),
    HIGH(
        assetName = "models/isnet-general-use.onnx",
        inputSize = 1024,
        mean = ISNET_MEAN,
        std = ISNET_STD,
        title = "高清 1024",
        description = "isnet-general-use 170MB，1024×1024 输入，发丝与半透明边缘完整得多，速度约为轻量版的三分之一。",
    ),
}

object CutoutMath {
    const val INPUT_SIZE = 320

    val IMAGENET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    val IMAGENET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    /**
     * 预处理：RGB、NCHW、float32。像素先除以 255，再按 [mean]/[std] 逐通道标准化。
     * 每个模型必须用自己训练时的 mean/std（见 [MattingModel]），一律糊 ImageNet 均值会把 isnet 直接喂坏。
     */
    fun toNormalizedTensor(
        pixels: IntArray,
        out: FloatArray,
        size: Int = INPUT_SIZE,
        mean: FloatArray = IMAGENET_MEAN,
        std: FloatArray = IMAGENET_STD,
    ) {
        require(pixels.size == size * size)
        require(out.size >= 3 * size * size)
        require(mean.size >= 3 && std.size >= 3)
        val plane = size * size
        for (i in 0 until plane) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            out[i] = (r - mean[0]) / std[0]
            out[plane + i] = (g - mean[1]) / std[1]
            out[plane * 2 + i] = (b - mean[2]) / std[2]
        }
    }

    /** 主体被抠成了背景（黑底白主体）时用：alpha 取反，原地改，避免再多占 4MB。 */
    fun invertMaskInPlace(mask: FloatArray) {
        for (i in mask.indices) mask[i] = 1f - mask[i]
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

    suspend fun cutout(
        context: Context,
        uri: Uri,
        baseFileName: String,
        edgeStrength: Float,
        model: MattingModel = MattingModel.HIGH,
        invertMask: Boolean = false,
        publish: Boolean = true,
        onProgress: (progress: Float, text: String) -> Unit,
    ): CutoutResult = withContext(Dispatchers.IO) {
        val inputSize = model.inputSize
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

            onProgress(0.18f, "正在缩放输入给抠图模型（${model.title}）…")
            val scaled = Bitmap.createScaledBitmap(source, inputSize, inputSize, true)
            val pixels = IntArray(inputSize * inputSize)
            scaled.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
            if (!scaled.isRecycled) scaled.recycle()

            val input = FloatArray(3 * inputSize * inputSize)
            CutoutMath.toNormalizedTensor(pixels, input, inputSize, model.mean, model.std)

            onProgress(0.3f, "正在加载本地模型（${model.title}）…")
            val env = OrtEnvironment.getEnvironment()
            // 走文件路径 + 会话复用：绝不再把 170MB 模型读成 ByteArray，否则 ART 堆直接 OOM
            val session = OrtModelLoader.session(context, model.assetName) {
                setIntraOpNumThreads(4)
                setMemoryPatternOptimization(false)
            }

            onProgress(0.38f, "本地 AI 正在识别主体轮廓（${model.title}）…")
            val maskRaw = run {
                coroutineContext.ensureActive()
                val name = session.inputNames.first()
                val shape = longArrayOf(1, 3, inputSize.toLong(), inputSize.toLong())
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape).use { tensor ->
                    session.run(mapOf(name to tensor)).use { output ->
                        val outTensor = output[0] as OnnxTensor
                        val fb = outTensor.floatBuffer
                        val plane = inputSize * inputSize
                        val count = minOf(fb.remaining(), plane)
                        val raw = FloatArray(plane)
                        fb.get(raw, 0, count)
                        CutoutMath.minMaxNormalize(raw)
                    }
                }
            }

            onProgress(0.62f, "正在生成无损透明 PNG…")
            val clean = ImageIo.cleanBaseName(baseFileName)
            val fileName = "${clean}_抠图_${System.currentTimeMillis() % 100000}.png"
            val pendingFile = ImageIo.newPendingFile(context, fileName)
            try {
                java.io.FileOutputStream(pendingFile).use { stream ->
                    PngStreamWriter(stream, width, height).use { writer ->
                        val srcRow = IntArray(width)
                        val outRow = IntArray(width)
                        for (y in 0 until height) {
                            if (y and 15 == 0) {
                                coroutineContext.ensureActive()
                                onProgress(0.62f + 0.35f * (y.toFloat() / height), "正在逐行写入透明像素 $y / $height")
                            }
                            source.getPixels(srcRow, 0, width, 0, y, width, 1)
                            val fy = (y + 0.5f) * inputSize.toFloat() / height - 0.5f
                            for (x in 0 until width) {
                                val fx = (x + 0.5f) * inputSize.toFloat() / width - 0.5f
                                val rawAlpha = CutoutMath.bilinearSample(maskRaw, inputSize, inputSize, fx, fy)
                                val alpha = CutoutMath.applyEdgeContrast(rawAlpha, edgeStrength)
                                outRow[x] = CutoutMath.withAlpha(srcRow[x], alpha)
                            }
                            writer.writeRowArgb(outRow, 0)
                        }
                        writer.finish()
                    }
                }
            } catch (error: Throwable) {
                runCatching { pendingFile.delete() }
                throw error
            }

            onProgress(1f, "完成")
            val rawPart = SavedImagePart(
                label = "透明底抠图",
                suffix = "抠图",
                uri = Uri.fromFile(pendingFile),
                width = width,
                height = height,
                fileName = fileName,
            )
            val part = if (publish) ImageIo.publishPendingPart(context, rawPart, "image/png") else rawPart
            val previewBitmap = ImageSplitter.decodePreview(context, part.uri, maxEdge = 1400)
            CutoutResult(part = part, preview = previewBitmap.asImageBitmap(), sizeNote = sizeNote)
        } finally {
            if (!source.isRecycled) source.recycle()
        }
    }
}

package com.doubao.imagesplitter

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object SuperResolutionMath {
    const val TILE_INPUT = 256
    const val PAD_INPUT = 32
    const val CORE_INPUT = TILE_INPUT - PAD_INPUT * 2
    const val MODEL_SCALE = 4
    const val MAX_OUTPUT_EDGE = 12000
    const val MAX_OUTPUT_PIXELS = 64_000_000L

    fun outputSize(width: Int, height: Int, scale: Int): Pair<Int, Int> {
        return (width.toLong() * scale).toInt() to (height.toLong() * scale).toInt()
    }

    fun validatePlan(width: Int, height: Int, scale: Int): String? {
        if (scale != 2 && scale != 4) return "仅支持 2× 或 4× 超分"
        if (width <= 0 || height <= 0) return "原图尺寸无效"
        val (outW, outH) = outputSize(width, height, scale)
        if (outW > MAX_OUTPUT_EDGE || outH > MAX_OUTPUT_EDGE || outW.toLong() * outH > MAX_OUTPUT_PIXELS) {
            return "输出 ${outW}×${outH} 超过单次上限（最长边 $MAX_OUTPUT_EDGE、总量约 6400 万像素）。建议先用上方分割工具把图切开，再分别超分。"
        }
        return null
    }

    fun totalBlocks(width: Int, height: Int): Int {
        val cols = ceil(width.toDouble() / CORE_INPUT).toInt()
        val rows = ceil(height.toDouble() / CORE_INPUT).toInt()
        return (cols.toLong() * rows.toLong()).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    /**
     * 把 NCHW 浮点输出中的核心区域打包成 ARGB 像素。
     * 2× 时对模型原生 4× 结果做 2×2 区域平均，既保留重建细节又抗锯齿；4× 直接取原模型像素。
     */
    fun writeCorePixels(
        outputFloat: FloatArray,
        modelTileW: Int,
        modelTileH: Int,
        coreModelX: Int,
        coreModelY: Int,
        coreW: Int,
        coreH: Int,
        targetScale: Int,
        dest: IntArray,
        destOffset: Int,
        destStride: Int,
    ) {
        require(targetScale == 2 || targetScale == 4)
        val factor = MODEL_SCALE / targetScale
        val plane = modelTileW * modelTileH
        require(outputFloat.size >= plane * 3)
        val targetW = coreW * targetScale
        val targetH = coreH * targetScale
        require(destOffset + (targetH - 1) * destStride + targetW <= dest.size) {
            "目标像素缓冲不足"
        }

        for (dy in 0 until targetH) {
            val modelY = coreModelY + dy * factor
            require(modelY + factor <= modelTileH) { "核心区域超出模型输出高度" }
            var outIndex = destOffset + dy * destStride
            for (dx in 0 until targetW) {
                val modelX = coreModelX + dx * factor
                require(modelX + factor <= modelTileW) { "核心区域超出模型输出宽度" }

                val r: Int
                val g: Int
                val b: Int
                if (factor == 1) {
                    val p = modelY * modelTileW + modelX
                    r = toByte(outputFloat[p])
                    g = toByte(outputFloat[plane + p])
                    b = toByte(outputFloat[2 * plane + p])
                } else {
                    val p0 = modelY * modelTileW + modelX
                    val p1 = p0 + 1
                    val p2 = p0 + modelTileW
                    val p3 = p2 + 1
                    r = toByte((outputFloat[p0] + outputFloat[p1] + outputFloat[p2] + outputFloat[p3]) * 0.25f)
                    g = toByte((outputFloat[plane + p0] + outputFloat[plane + p1] + outputFloat[plane + p2] + outputFloat[plane + p3]) * 0.25f)
                    b = toByte((outputFloat[2 * plane + p0] + outputFloat[2 * plane + p1] + outputFloat[2 * plane + p2] + outputFloat[2 * plane + p3]) * 0.25f)
                }
                dest[outIndex++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun toByte(value: Float): Int {
        return (value.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    }
}

/**
 * 流式 PNG（8-bit RGBA，逐行 filter=0 + Deflate 分块 IDAT）。
 * 不需要在内存里保留完整超大输出位图，编码完全无损。
 */
internal class PngStreamWriter(
    output: OutputStream,
    private val width: Int,
    private val height: Int,
) : AutoCloseable {
    private val dataOutput = DataOutputStream(BufferedOutputStream(output))
    private val deflater = Deflater(6, false)
    private val pending = ByteArrayOutputStream(128 * 1024)
    private val scratch = ByteArray(64 * 1024)
    private val rowBytes = ByteArray(1 + width * 4)
    private val crc = CRC32()
    private var rowsWritten = 0
    private var finished = false
    private var closed = false

    init {
        require(width > 0 && height > 0)
        dataOutput.write(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))

        val ihdr = ByteArray(13)
        val headerInts = java.nio.ByteBuffer.allocate(8)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(width)
            .putInt(height)
            .array()
        System.arraycopy(headerInts, 0, ihdr, 0, 8)
        ihdr[8] = 8 // bit depth
        ihdr[9] = 6 // RGBA
        ihdr[10] = 0
        ihdr[11] = 0
        ihdr[12] = 0
        writeChunk("IHDR", ihdr)
    }

    fun writeRowArgb(pixels: IntArray, offset: Int = 0) {
        check(!finished && !closed)
        require(rowsWritten < height)
        require(offset >= 0 && offset + width <= pixels.size)
        var p = 1
        for (x in 0 until width) {
            val color = pixels[offset + x]
            rowBytes[p++] = ((color shr 16) and 0xFF).toByte()
            rowBytes[p++] = ((color shr 8) and 0xFF).toByte()
            rowBytes[p++] = (color and 0xFF).toByte()
            rowBytes[p++] = ((color ushr 24) and 0xFF).toByte()
        }
        rowBytes[0] = 0
        rowsWritten++
        deflater.setInput(rowBytes)
        while (!deflater.needsInput()) drain(false)
    }

    fun finish() {
        check(!closed)
        if (finished) return
        check(rowsWritten == height) { "PNG 行数不完整：$rowsWritten/$height" }
        deflater.finish()
        while (!deflater.finished()) drain(true)
        flushPending()
        writeChunk("IEND", ByteArray(0))
        dataOutput.flush()
        finished = true
    }

    override fun close() {
        if (!closed) {
            closed = true
            deflater.end()
            runCatching { dataOutput.close() }
        }
    }

    private fun drain(finishing: Boolean) {
        while (true) {
            // 已调用 finish() 后即使传 NO_FLUSH，Deflater 也会把剩余压缩流完整输出。
            val count = deflater.deflate(scratch, 0, scratch.size, Deflater.NO_FLUSH)
            if (count > 0) {
                pending.write(scratch, 0, count)
                if (pending.size() >= 64 * 1024) flushPending()
            }
            if (finishing) {
                if (count == 0 || deflater.finished()) break
            } else if (count == 0 || deflater.needsInput()) {
                break
            }
        }
    }

    private fun flushPending() {
        if (pending.size() > 0) {
            writeChunk("IDAT", pending.toByteArray())
            pending.reset()
        }
    }

    private fun writeChunk(type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(StandardCharsets.US_ASCII)
        dataOutput.writeInt(data.size)
        dataOutput.write(typeBytes)
        dataOutput.write(data)
        crc.reset()
        crc.update(typeBytes)
        crc.update(data)
        dataOutput.writeInt(crc.value.toInt())
    }
}

object SuperResolutionEngine {

    private val SWAP_AXIS = setOf(
        ExifInterface.ORIENTATION_ROTATE_90,
        ExifInterface.ORIENTATION_ROTATE_270,
        ExifInterface.ORIENTATION_TRANSPOSE,
        ExifInterface.ORIENTATION_TRANSVERSE,
    )

    suspend fun upscale(
        context: Context,
        uri: Uri,
        baseFileName: String,
        model: SrModel = SrModel.GENERAL_LIGHT,
        scale: Int,
        publish: Boolean = true,
        onProgress: (done: Int, total: Int) -> Unit,
    ): SavedImagePart = withContext(Dispatchers.IO) {
        val dimensions = ImageSplitter.readDimensions(context, uri)
            ?: throw IOException("无法读取图片尺寸")

        SuperResolutionMath.validatePlan(dimensions.width, dimensions.height, scale)?.let {
            throw IllegalArgumentException(it)
        }

        val srcW = dimensions.width
        val srcH = dimensions.height
        val (outW, outH) = SuperResolutionMath.outputSize(srcW, srcH, scale)
        val totalBlocks = SuperResolutionMath.totalBlocks(srcW, srcH)

        val env = OrtEnvironment.getEnvironment()
        runCatching { env.setTelemetry(false) }
        // 三个模型都是原生 4×、RGB float32 0..1、NCHW 动态输入，推理流程完全一致，只是权重不同。
        // 会话从私有目录的文件路径创建并复用，避免把整份权重读成 ByteArray 撑爆 Java 堆。
        val session = createSession(context, model)

        run {
            val inputName = session.inputNames.first()
            SourcePixelReader(context, uri, dimensions).use { reader ->
                val fileName = outputFileName(baseFileName, model, scale)
                // 先写应用私有目录：相册里看不到，用户点保存才复制进 MediaStore
                val pendingFile = ImageIo.newPendingFile(context, fileName)
                try {
                    ImageIo.pngWriter(pendingFile, outW, outH).use { writer ->
                        val tileInput = SuperResolutionMath.TILE_INPUT
                        val inputFloat = FloatArray(3 * tileInput * tileInput)
                        val planeSize = tileInput * tileInput
                        var outputFloat = FloatArray(0)
                        var doneBlocks = 0
                        val cols = ceil(srcW.toDouble() / SuperResolutionMath.CORE_INPUT).toInt()
                        val rows = ceil(srcH.toDouble() / SuperResolutionMath.CORE_INPUT).toInt()

                        for (row in 0 until rows) {
                            coroutineContext.ensureActive()
                            val coreY = row * SuperResolutionMath.CORE_INPUT
                            val coreH = minOf(SuperResolutionMath.CORE_INPUT, srcH - coreY)
                            val bandHeight = coreH * scale
                            val bandPixels = IntArray(outW * bandHeight)

                            for (col in 0 until cols) {
                                coroutineContext.ensureActive()
                                val coreX = col * SuperResolutionMath.CORE_INPUT
                                val coreW = minOf(SuperResolutionMath.CORE_INPUT, srcW - coreX)
                                val tileLeft = coreX - SuperResolutionMath.PAD_INPUT
                                val tileTop = coreY - SuperResolutionMath.PAD_INPUT

                                val readLeft = maxOf(0, tileLeft)
                                val readTop = maxOf(0, tileTop)
                                val readRight = minOf(srcW, tileLeft + tileInput)
                                val readBottom = minOf(srcH, tileTop + tileInput)
                                val window = reader.readPixels(Rect(readLeft, readTop, readRight, readBottom))

                                for (ty in 0 until tileInput) {
                                    val sampleY = (tileTop + ty).coerceIn(readTop, readBottom - 1) - readTop
                                    val rowBase = sampleY * window.width
                                    val tRow = ty * tileInput
                                    for (tx in 0 until tileInput) {
                                        val sampleX = (tileLeft + tx).coerceIn(readLeft, readRight - 1) - readLeft
                                        val color = window.pixels[rowBase + sampleX]
                                        val idx = tRow + tx
                                        inputFloat[idx] = Color.red(color) / 255f
                                        inputFloat[planeSize + idx] = Color.green(color) / 255f
                                        inputFloat[planeSize * 2 + idx] = Color.blue(color) / 255f
                                    }
                                }

                                val shape = longArrayOf(1, 3, tileInput.toLong(), tileInput.toLong())
                                OnnxTensor.createTensor(env, FloatBuffer.wrap(inputFloat), shape).use { tensor ->
                                    session.run(mapOf(inputName to tensor)).use { result ->
                                        val outTensor = result[0] as OnnxTensor
                                        val outShape = (outTensor.info as TensorInfo).shape
                                        val modelTileH = outShape[2].toInt()
                                        val modelTileW = outShape[3].toInt()
                                        val totalFloats = modelTileW * modelTileH * 3
                                        if (outputFloat.size != totalFloats) {
                                            outputFloat = FloatArray(totalFloats)
                                        }
                                        val floatBuffer = outTensor.floatBuffer
                                        floatBuffer.rewind()
                                        floatBuffer.get(outputFloat, 0, totalFloats)

                                        SuperResolutionMath.writeCorePixels(
                                            outputFloat = outputFloat,
                                            modelTileW = modelTileW,
                                            modelTileH = modelTileH,
                                            coreModelX = (coreX - tileLeft) * SuperResolutionMath.MODEL_SCALE,
                                            coreModelY = (coreY - tileTop) * SuperResolutionMath.MODEL_SCALE,
                                            coreW = coreW,
                                            coreH = coreH,
                                            targetScale = scale,
                                            dest = bandPixels,
                                            destOffset = coreX * scale,
                                            destStride = outW,
                                        )
                                    }
                                }

                                doneBlocks++
                                onProgress(doneBlocks, totalBlocks)
                            }

                            for (y in 0 until bandHeight) {
                                writer.writeRowArgb(bandPixels, y * outW)
                            }
                        }
                        writer.finish()
                    }

                    val raw = SavedImagePart(
                        label = "${model.title} ${scale}× 超分结果",
                        suffix = "${model.outputTag}${scale}x",
                        uri = Uri.fromFile(pendingFile),
                        width = outW,
                        height = outH,
                        fileName = fileName,
                    )
                    if (publish) ImageIo.publishPendingPart(context, raw, "image/png") else raw
                } catch (error: Throwable) {
                    runCatching { pendingFile.delete() }
                    throw error
                }
            }
        }
    }

    private fun createSession(context: Context, model: SrModel): OrtSession {
        val env = OrtEnvironment.getEnvironment()
        // 优先尝试 XNNPACK 加速，首次预热失败时丢掉会话再退回纯 CPU，确保不同芯片都能跑。
        runCatching {
            val session = OrtModelLoader.session(context, model.assetPath, tag = "${model.assetPath}#xnnpack") {
                setIntraOpNumThreads(4)
                addXnnpack(emptyMap())
            }
            try {
                warmUp(env, session)
                return session
            } catch (error: Throwable) {
                OrtModelLoader.release()
                throw error
            }
        }

        return OrtModelLoader.session(context, model.assetPath, tag = "${model.assetPath}#cpu") {
            setIntraOpNumThreads(4)
        }
    }

    private fun warmUp(env: OrtEnvironment, session: OrtSession) {
        val n = 32
        val input = FloatArray(3 * n * n) { 0.5f }
        val inputName = session.inputNames.first()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, n.toLong(), n.toLong())).use { tensor ->
            session.run(mapOf(inputName to tensor)).close()
        }
    }

    private class PixelWindow(val pixels: IntArray, val width: Int)

    private class SourcePixelReader(
        private val context: Context,
        private val uri: Uri,
        private val dimensions: ImageDimensions,
    ) : AutoCloseable {
        private var pfd: ParcelFileDescriptor? = null
        private var regionDecoder: BitmapRegionDecoder? = null
        private var fullBitmap: Bitmap? = null

        private val rawWidth: Int
        private val rawHeight: Int
        private val orientedToRaw: Matrix

        init {
            if (dimensions.orientation in SWAP_AXIS) {
                rawWidth = dimensions.height
                rawHeight = dimensions.width
            } else {
                rawWidth = dimensions.width
                rawHeight = dimensions.height
            }

            val rawToOriented = ImageSplitter.orientationMatrix(rawWidth, rawHeight, dimensions.orientation)
            val inverse = Matrix()
            rawToOriented.invert(inverse)
            orientedToRaw = inverse

            try {
                val opened = context.contentResolver.openFileDescriptor(uri, "r")
                if (opened != null) {
                    try {
                        regionDecoder = BitmapRegionDecoder.newInstance(opened)
                        pfd = opened
                    } catch (error: Throwable) {
                        opened.close()
                    }
                }
            } catch (ignored: Throwable) {
            }
        }

        fun readPixels(rect: Rect): PixelWindow {
            val safeRect = Rect(rect)
            safeRect.intersect(0, 0, dimensions.width, dimensions.height)
            require(safeRect.width() > 0 && safeRect.height() > 0) { "超分采样区域为空" }

            regionDecoder?.let { decoder ->
                try {
                    val rawRectF = RectF()
                    orientedToRaw.mapRect(rawRectF, RectF(safeRect))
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
                    val rawCrop = decoder.decodeRegion(rawRect, options)
                    if (rawCrop != null) {
                        val oriented = ImageSplitter.applyOrientation(rawCrop, dimensions.orientation)
                        if (oriented.width == safeRect.width() && oriented.height == safeRect.height()) {
                            val pixels = IntArray(safeRect.width() * safeRect.height())
                            oriented.getPixels(pixels, 0, safeRect.width(), 0, 0, safeRect.width(), safeRect.height())
                            if (!oriented.isRecycled) oriented.recycle()
                            return PixelWindow(pixels, safeRect.width())
                        }
                        if (!oriented.isRecycled) oriented.recycle()
                    }
                } catch (ignored: Throwable) {
                }
            }

            // 区域解码不可用后关闭它，后续分块直接走全图缓存读取，避免反复失败。
            runCatching { regionDecoder?.recycle() }
            regionDecoder = null
            runCatching { pfd?.close() }
            pfd = null
            return readFromFullBitmap(safeRect)
        }

        private fun readFromFullBitmap(rect: Rect): PixelWindow {
            var full = fullBitmap
            if (full == null || full.isRecycled) {
                val raw = ImageSplitter.decodeWithBitmapFactory(context, uri, 1)
                    ?: throw IOException("超分无法解码图片区域")
                val oriented = ImageSplitter.applyOrientation(raw, dimensions.orientation)
                if (oriented.width != dimensions.width || oriented.height != dimensions.height) {
                    if (!oriented.isRecycled) oriented.recycle()
                    throw IOException("解码像素尺寸与原图不符")
                }
                fullBitmap = oriented
                full = oriented
            }

            val w = rect.width()
            val h = rect.height()
            val crop = Bitmap.createBitmap(full, rect.left, rect.top, w, h)
            val pixels = IntArray(w * h)
            crop.getPixels(pixels, 0, w, 0, 0, w, h)
            if (crop !== full && !crop.isRecycled) crop.recycle()
            return PixelWindow(pixels, w)
        }

        override fun close() {
            runCatching { regionDecoder?.recycle() }
            regionDecoder = null
            runCatching { pfd?.close() }
            pfd = null
            fullBitmap?.let { if (!it.isRecycled) it.recycle() }
            fullBitmap = null
        }
    }


    private fun outputFileName(originalName: String, model: SrModel, scale: Int): String {
        val cleanBase = originalName
            .substringBeforeLast('.', missingDelimiterValue = originalName)
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .take(60)
            .ifBlank { "image" }
        return "${cleanBase}_${model.outputTag}${scale}x.png"
    }
}

package com.doubao.imagesplitter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 两个抠图模型的预处理口径（rembg 的 session 定义）：
 * u2netp 走 ImageNet 均值/标准差；isnet-general-use 是减去 0.5、标准差 1。
 * 这俩搞反就会像用户反馈的「高清扣的全是边边」，所以用已知像素把数值锁死。
 */
class MattingMathTest {

    @Test
    fun lightModelMatchesRembgU2netpSettings() {
        assertEquals(320, MattingModel.LIGHT.inputSize)
        assertEquals("models/u2netp.onnx", MattingModel.LIGHT.assetName)
        assertEquals(0.485f, MattingModel.LIGHT.mean[0], 1e-6f)
        assertEquals(0.229f, MattingModel.LIGHT.std[0], 1e-6f)
    }

    @Test
    fun highModelUsesIsnetHalfShiftInsteadOfImageNet() {
        assertEquals(1024, MattingModel.HIGH.inputSize)
        assertEquals("models/isnet-general-use.onnx", MattingModel.HIGH.assetName)
        // isnet 的关键：mean 0.5、std 1.0 —— 一旦换成 ImageNet 均值，输入范围翻倍，蒙版就废
        assertEquals(0.5f, MattingModel.HIGH.mean[0], 1e-6f)
        assertEquals(0.5f, MattingModel.HIGH.mean[1], 1e-6f)
        assertEquals(0.5f, MattingModel.HIGH.mean[2], 1e-6f)
        assertEquals(1.0f, MattingModel.HIGH.std[0], 1e-6f)
    }

    @Test
    fun isnetKeepsInputNearZeroForMidGray() {
        // 半灰像素在 isnet 口径下几乎是 0；用 ImageNet 口径会变成 +1.2，模型没见过这种分布
        val pixels = IntArray(4) { 0xFF808080.toInt() }
        val out = FloatArray(12)
        CutoutMath.toNormalizedTensor(pixels, out, size = 2, mean = MattingModel.HIGH.mean, std = MattingModel.HIGH.std)

        val expected = 128f / 255f - 0.5f
        for (i in out.indices) assertEquals(expected, out[i], 1e-4f)
        assertTrue("isnet 输入必须落在 ±0.5 内", out.all { it in -0.5001f..0.5001f })

        // 同一张图换成 ImageNet 口径：白像素会被推到 2.25，远超模型见过的 ±0.5
        val white = IntArray(4) { 0xFFFFFFFF.toInt() }
        val badWhite = FloatArray(12)
        CutoutMath.toNormalizedTensor(white, badWhite, size = 2, mean = CutoutMath.IMAGENET_MEAN, std = CutoutMath.IMAGENET_STD)
        assertTrue("换成 ImageNet 口径就会超出训练范围", badWhite[0] > 2f)

        val goodWhite = FloatArray(12)
        CutoutMath.toNormalizedTensor(white, goodWhite, size = 2, mean = MattingModel.HIGH.mean, std = MattingModel.HIGH.std)
        assertEquals(0.5f, goodWhite[0], 1e-4f)
    }

    @Test
    fun u2netpUsesImageNetNormalisation() {
        val pixels = IntArray(4) { 0xFFFFFFFF.toInt() }
        val out = FloatArray(12)
        CutoutMath.toNormalizedTensor(pixels, out, size = 2, mean = MattingModel.LIGHT.mean, std = MattingModel.LIGHT.std)
        assertEquals((1f - 0.485f) / 0.229f, out[0], 1e-4f)
        assertEquals((1f - 0.406f) / 0.225f, out[8], 1e-4f)
    }

    @Test
    fun tensorIsNchwRgb() {
        // 一个红、一个绿、一个蓝、一个白，检查通道平面顺序与下标
        val pixels = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt())
        val out = FloatArray(12)
        CutoutMath.toNormalizedTensor(pixels, out, size = 2)

        val plane = 4
        fun norm(v: Float, mean: Float, std: Float) = (v - mean) / std
        // 下标 0 是红像素：R 平面亮、G/B 平面暗
        assertEquals(norm(1f, 0.485f, 0.229f), out[0], 1e-4f)
        assertEquals(norm(0f, 0.456f, 0.224f), out[plane + 0], 1e-4f)
        assertEquals(norm(0f, 0.406f, 0.225f), out[plane * 2 + 0], 1e-4f)
        assertEquals(norm(0f, 0.485f, 0.229f), out[2], 1e-4f)
        assertEquals(norm(1f, 0.406f, 0.225f), out[plane * 2 + 2], 1e-4f)
    }

    @Test
    fun invertMaskFlipsAlphaInPlace() {
        val mask = floatArrayOf(0f, 0.25f, 0.5f, 0.9f, 1f)
        val original = mask.copyOf()
        CutoutMath.invertMaskInPlace(mask)
        for (i in mask.indices) assertEquals(1f - original[i], mask[i], 1e-6f)
        // 再取反一次应该回到原值，保证开关来回拨不会累积误差
        CutoutMath.invertMaskInPlace(mask)
        for (i in mask.indices) assertEquals(original[i], mask[i], 1e-6f)
    }
}

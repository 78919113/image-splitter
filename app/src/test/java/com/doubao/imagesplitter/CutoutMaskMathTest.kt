package com.doubao.imagesplitter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CutoutMaskMathTest {

    @Test
    fun minMaxNormalizeMapsToZeroOne() {
        val normalized = CutoutMath.minMaxNormalize(floatArrayOf(0.2f, 0.5f, 0.8f))
        assertEquals(0f, normalized[0], 1e-6f)
        assertEquals(0.5f, normalized[1], 1e-6f)
        assertEquals(1f, normalized[2], 1e-6f)
    }

    @Test
    fun minMaxNormalizeClampsNegativeAndOverflow() {
        val normalized = CutoutMath.minMaxNormalize(floatArrayOf(-3f, 0f, 9f))
        assertEquals(0f, normalized[0], 1e-6f)
        assertEquals(1f, normalized[2], 1e-6f)
        assertTrue(normalized.all { it in 0f..1f })
    }

    @Test
    fun minMaxNormalizeReturnsZeroForFlatMask() {
        val flat = CutoutMath.minMaxNormalize(floatArrayOf(0.3f, 0.3f, 0.3f))
        assertTrue(flat.all { it == 0f })
        assertTrue(CutoutMath.minMaxNormalize(FloatArray(0)).isEmpty())
    }

    @Test
    fun bilinearInterpolatesInsideCells() {
        val mask = floatArrayOf(
            1f, 0f,
            0f, 1f,
        )
        assertEquals(1f, CutoutMath.bilinearSample(mask, 2, 2, 0f, 0f), 1e-5f)
        assertEquals(1f, CutoutMath.bilinearSample(mask, 2, 2, 1f, 1f), 1e-5f)
        assertEquals(0.5f, CutoutMath.bilinearSample(mask, 2, 2, 0.5f, 0.5f), 1e-5f)
        assertEquals(0f, CutoutMath.bilinearSample(mask, 2, 2, 0f, 1f), 1e-5f)
    }

    @Test
    fun bilinearClampsOutsideTheMask() {
        val mask = floatArrayOf(0.25f, 0.75f, 0.5f, 0.5f)
        assertEquals(0.25f, CutoutMath.bilinearSample(mask, 2, 2, -3f, -3f), 1e-5f)
        assertEquals(0.75f, CutoutMath.bilinearSample(mask, 2, 2, 99f, -99f), 1e-5f)
    }

    @Test
    fun edgeContrastZeroKeepsSoftMask() {
        for (alpha in listOf(0f, 0.3f, 0.5f, 0.7f, 1f)) {
            assertEquals(alpha, CutoutMath.applyEdgeContrast(alpha, 0f), 1e-4f)
        }
    }

    @Test
    fun edgeContrastSharpensButKeepsMidpoint() {
        val soft = 0.45f
        val sharp = CutoutMath.applyEdgeContrast(soft, 1f)
        assertTrue("硬度拉满后 0.45 应被压到接近 0", sharp < 0.1f)
        assertEquals(0.5f, CutoutMath.applyEdgeContrast(0.5f, 1f), 1e-4f)
        assertEquals(1f, CutoutMath.applyEdgeContrast(1f, 0.6f), 1e-4f)
        assertEquals(0f, CutoutMath.applyEdgeContrast(0f, 0.6f), 1e-4f)
    }

    @Test
    fun edgeContrastRespectsStrengthClamp() {
        val negative = CutoutMath.applyEdgeContrast(0.42f, -1f)
        assertEquals(0.42f, negative, 1e-4f)
        val overOne = CutoutMath.applyEdgeContrast(0.42f, 3f)
        assertEquals(CutoutMath.applyEdgeContrast(0.42f, 1f), overOne, 1e-4f)
    }

    @Test
    fun normalizedTensorUsesChannelMajorLayout() {
        val size = CutoutMath.INPUT_SIZE
        val pixels = IntArray(size * size)
        // 只让第 0 个像素带颜色，其余纯黑；最亮通道是红色 255
        pixels[0] = android.graphics.Color.rgb(255, 0, 0)
        val plane = size * size
        val tensor = FloatArray(3 * plane)

        CutoutMath.toNormalizedTensor(pixels, tensor)

        assertEquals((1f - 0.485f) / 0.229f, tensor[0], 1e-4f)
        assertEquals((0f - 0.456f) / 0.224f, tensor[plane], 1e-4f)
        assertEquals((0f - 0.406f) / 0.225f, tensor[2 * plane], 1e-4f)
    }

    @Test
    fun withAlphaKeepsRgbAndSetsAlphaByte() {
        val rgb = android.graphics.Color.rgb(12, 34, 56)
        assertEquals(0xFF0C2238.toInt(), CutoutMath.withAlpha(rgb, 1f))
        val half = CutoutMath.withAlpha(rgb, 0.5f)
        assertEquals(128, (half ushr 24) and 0xFF)
        assertEquals(rgb and 0x00FFFFFF, half and 0x00FFFFFF)
        assertEquals(0, (CutoutMath.withAlpha(rgb, 0f) ushr 24) and 0xFF)
        assertEquals(255, (CutoutMath.withAlpha(rgb, 5f) ushr 24) and 0xFF)
    }
}

package com.doubao.imagesplitter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DouyinSeamlessTest {

    @Test
    fun wideImageCropsSidesForThreeFour() {
        // 7728×4880（宽高比 1.58）比 3:2 宽 → 只裁左右
        val target = DouyinTarget.RATIO_3_4
        val rect = DouyinSeamless.cropRect(7728, 4880, target)
        assertEquals(4880, rect.height())
        assertEquals((4880 * 1.5f).toInt(), rect.width())
        assertTrue(rect.left > 0 || rect.right < 7728)
        // 裁出来的比例确实等于画布比例
        val ratio = rect.width().toFloat() / rect.height()
        assertEquals(1.5f, ratio, 0.002f)
    }

    @Test
    fun portraitImageCropsTopBottom() {
        // 1446×1087 仅略窄于 3:2？1.33 < 1.5 → 裁上下
        val target = DouyinTarget.RATIO_3_4
        val rect = DouyinSeamless.cropRect(1446, 1087, target)
        assertEquals(1446, rect.width())
        assertEquals((1446 / 1.5f).toInt(), rect.height())
        assertTrue(rect.top > 0)
    }

    @Test
    fun nineSixteenCanvasAspect() {
        val target = DouyinTarget.RATIO_9_16
        assertEquals(2160, target.canvasWidth)
        assertEquals(1920, target.canvasHeight)
        assertEquals(1.125f, target.canvasAspect(), 0.001f)
        // 每半正好 9:16
        assertEquals(0.5625f, target.halfWidth.toFloat() / target.halfHeight, 0.001f)
    }

    @Test
    fun threeFourHalfIsExactlyThreeFour() {
        val target = DouyinTarget.RATIO_3_4
        assertEquals(0.75f, target.halfWidth.toFloat() / target.halfHeight, 0.001f)
    }

    @Test
    fun matchingRatioNeedsNoCrop() {
        val target = DouyinTarget.RATIO_3_4
        val rect = DouyinSeamless.cropRect(3000, 2000, target) // 正好 3:2
        assertEquals(3000, rect.width())
        assertEquals(2000, rect.height())
        assertEquals(0, rect.left)
        assertEquals(0, rect.top)
    }

    @Test
    fun cropSummaryReportsCuts() {
        val text = DouyinSeamless.cropSummary(7728, 4880, DouyinTarget.RATIO_3_4)
        assertTrue(text.contains("1080×1440"))
        assertTrue(text.contains("裁掉"))
    }
}

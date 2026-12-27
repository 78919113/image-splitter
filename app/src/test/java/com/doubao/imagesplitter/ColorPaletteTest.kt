package com.doubao.imagesplitter

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ColorPaletteTest {

    @Test
    fun hexIgnoresAlphaAndKeepsSixDigits() {
        assertEquals("#1A2B3C", ColorMath.hex(0xFF1A2B3C.toInt()))
        assertEquals("#1A2B3C", ColorMath.hex(0x001A2B3C))
        assertEquals("#000000", ColorMath.hex(Color.BLACK))
        assertEquals("#FFFFFF", ColorMath.hex(Color.WHITE))
    }

    @Test
    fun dominantColorsRanksByShare() {
        val red = Color.rgb(220, 20, 20)
        val green = Color.rgb(20, 200, 40)
        val blue = Color.rgb(30, 40, 210)
        val pixels = IntArray(1000)
        for (i in 0 until 600) pixels[i] = red
        for (i in 600 until 900) pixels[i] = green
        for (i in 900 until 1000) pixels[i] = blue

        val palette = ColorMath.dominantColors(pixels, count = 3)

        assertEquals(3, palette.size)
        assertNear(red, palette[0], tolerance = 12)
        assertNear(green, palette[1], tolerance = 40)
        assertNear(blue, palette[2], tolerance = 40)
    }

    @Test
    fun dominantColorsSkipsTransparentPixels() {
        val pixels = IntArray(64) { 0x00000000 }
        assertTrue(ColorMath.dominantColors(pixels, count = 5).isEmpty())
    }

    @Test
    fun dominantColorsHandlesFlatImage() {
        val flat = Color.rgb(120, 120, 120)
        val palette = ColorMath.dominantColors(IntArray(50) { flat }, count = 5)
        assertEquals(1, palette.size)
        assertNear(flat, palette[0], tolerance = 2)
    }

    @Test
    fun dominantColorsRespectsCountLimit() {
        val pixels = IntArray(200) { index -> Color.rgb(index % 200, 40, 200 - index % 200) }
        assertTrue(ColorMath.dominantColors(pixels, count = 5).size <= 5)
    }

    private fun assertNear(expected: Int, actual: Int, tolerance: Int) {
        fun channel(color: Int, shift: Int) = (color shr shift) and 0xFF
        listOf(16, 8, 0).forEach { shift ->
            val delta = kotlin.math.abs(channel(expected, shift) - channel(actual, shift))
            assertTrue("通道 $shift 偏差过大：$delta", delta <= tolerance)
        }
    }
}

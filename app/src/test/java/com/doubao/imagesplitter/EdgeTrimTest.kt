package com.doubao.imagesplitter

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeTrimTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val content = 0xFF3A7BD5.toInt()

    private fun posterWithBorder(border: Int, fill: Int): Bitmap {
        val b = Bitmap.createBitmap(120, 90, Bitmap.Config.ARGB_8888)
        b.eraseColor(fill)
        for (y in border until 90 - border) {
            for (x in border until 120 - border) {
                b.setPixel(x, y, content)
            }
        }
        return b
    }

    @Test
    fun trimsWhiteBorder() {
        val src = posterWithBorder(10, white)
        val r = EdgeTrim.trim(src)
        assertTrue(r.trimmed)
        assertEquals(100, r.bitmap.width)
        assertEquals(70, r.bitmap.height)
        assertEquals(40, r.cutPx)
        assertEquals(content, r.bitmap.getPixel(0, 0))
    }

    @Test
    fun trimsBlackBorder() {
        val src = posterWithBorder(8, black)
        val r = EdgeTrim.trim(src)
        assertTrue(r.trimmed)
        assertEquals(104, r.bitmap.width)
        assertEquals(74, r.bitmap.height)
    }

    @Test
    fun keepsFullBleedImage() {
        // 满出血：画面一直铺到边，边上就有明暗变化 → 一行都不裁
        val b = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888)
        for (y in 0 until 60) for (x in 0 until 60) {
            b.setPixel(x, y, if ((x + y) % 2 == 0) 0xFF8A6B3F.toInt() else 0xFF102030.toInt())
        }
        val r = EdgeTrim.trim(b)
        assertFalse(r.trimmed)
        assertEquals(60, r.bitmap.width)
    }

    @Test
    fun flatColorBlockIsLeftAlone() {
        // 整块一片纯色（长图切出的空白末块）：不能裁成一个小角
        val b = Bitmap.createBitmap(50, 80, Bitmap.Config.ARGB_8888)
        b.eraseColor(white)
        val r = EdgeTrim.trim(b)
        assertFalse(r.trimmed)
        assertEquals(50, r.bitmap.width)
        assertEquals(80, r.bitmap.height)
    }

    @Test
    fun hugeBorderTrimStillKeepsContent() {
        // 边很宽（留白 > 25% 面积）但仍真有画面：照裁，且不裁空
        val b = posterWithBorder(14, white)
        val r = EdgeTrim.trim(b)
        assertTrue(r.trimmed)
        assertTrue(r.bitmap.width >= 16 && r.bitmap.height >= 16)
    }
}

package com.doubao.imagesplitter

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 输出规格（功能 4）的核心数学：长边约束必须等比、留白必须四周等宽、未设置时一动不动。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OutputSpecTest {

    private fun bitmap(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLUE)
        return bmp
    }

    @Test
    fun `默认规格保持原像素`() {
        val src = bitmap(1200, 800)
        val staged = OutputComposer.stage(src, LOSSLESS_SPEC)
        assertEquals(1200, staged.width)
        assertEquals(800, staged.height)
        staged.recycle()
        src.recycle()
    }

    @Test
    fun `限制长边时等比缩小且长边等于上限`() {
        val src = bitmap(3000, 1500)
        val spec = OutputSpec(maxEdge = 1000)
        val staged = OutputComposer.stage(src, spec)
        assertEquals(1000, staged.width)
        assertEquals(500, staged.height)
        staged.recycle()
        src.recycle()
    }

    @Test
    fun `留白按比例四周等宽`() {
        val src = bitmap(200, 100)
        val spec = OutputSpec(padFraction = 0.1f)
        val staged = OutputComposer.stage(src, spec)
        // 200*10% = 20 两侧，100*10% = 10 两侧
        assertEquals(240, staged.width)
        assertEquals(120, staged.height)
        staged.recycle()
        src.recycle()
    }

    @Test
    fun `留白加长边约束同时生效`() {
        val src = bitmap(2000, 1000)
        val spec = OutputSpec(maxEdge = 1200, padFraction = 0.05f)
        val staged = OutputComposer.stage(src, spec)
        assertEquals(1200, staged.width)
        assertEquals(600, staged.height)
        staged.recycle()
        src.recycle()
    }

    @Test
    fun `未设置任何约束时不报体积超限`() {
        val src = bitmap(64, 64)
        val (bytes, _, reached) = OutputComposer.encode(src, LOSSLESS_SPEC)
        assertEquals(true, reached)
        assertEquals(true, bytes.isNotEmpty())
        src.recycle()
    }

    @Test
    fun `规格摘要包含每一项约束`() {
        val spec = OutputSpec(
            maxEdge = 1080,
            maxBytes = 3L * 1024 * 1024,
            format = ExportFormat.JPG,
            padFraction = 0.04f,
        )
        val summary = spec.summary
        assertEquals(true, summary.contains("JPG"))
        assertEquals(true, summary.contains("1080"))
        assertEquals(true, summary.contains("MB"))
        assertEquals(true, summary.contains("4%"))
    }
}

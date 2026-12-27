package com.doubao.imagesplitter

import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SuperResolutionTest {

    @Test
    fun corePackingUsesNchwChannelsAndExactOffsets() {
        val tileW = 8
        val tileH = 8
        val plane = tileW * tileH
        val tensor = FloatArray(plane * 3)
        // 位置 (3,4) 放唯一已知颜色，其余像素放不可混淆的颜色
        val p = 4 * tileW + 3
        tensor[p] = 0.2f
        tensor[plane + p] = 0.4f
        tensor[2 * plane + p] = 0.8f

        val out = IntArray(16)
        SuperResolutionMath.writeCorePixels(
            outputFloat = tensor,
            modelTileW = tileW,
            modelTileH = tileH,
            coreModelX = 3,
            coreModelY = 4,
            coreW = 1,
            coreH = 1,
            targetScale = 4,
            dest = out,
            destOffset = 0,
            destStride = 4,
        )
        assertEquals(Color.rgb(51, 102, 204), out[0])
    }

    @Test
    fun scale2AveragesTwoByTwoModelOutputForAntialiasing() {
        val tileW = 8
        val tileH = 8
        val plane = tileW * tileH
        val tensor = FloatArray(plane * 3)
        // out(0,0) 读模型 x=2..3,y=0..1；out(0,1) 读 x=2..3,y=2..3
        val indices = listOf(2, 3, 2 + tileW, 3 + tileW, 2 + 2 * tileW, 3 + 2 * tileW, 2 + 3 * tileW, 3 + 3 * tileW)
        indices.forEach { i ->
            tensor[i] = 0f
            tensor[plane + i] = 0.5f
            tensor[2 * plane + i] = 1f
        }
        tensor[2] = 1f
        tensor[2 + 2 * tileW] = 1f
        for (yy in 0 until 4) {
            for (xx in 4 until 6) {
                val i = yy * tileW + xx
                tensor[i] = 1f
                tensor[plane + i] = 0.5f
                tensor[2 * plane + i] = 1f
            }
        }
        val out = IntArray(4)
        SuperResolutionMath.writeCorePixels(
            outputFloat = tensor,
            modelTileW = tileW,
            modelTileH = tileH,
            coreModelX = 2,
            coreModelY = 0,
            coreW = 1,
            coreH = 1,
            targetScale = 2,
            dest = out,
            destOffset = 0,
            destStride = 2,
        )
        assertEquals(Color.rgb(64, 128, 255), out[0])
        assertEquals(Color.rgb(255, 128, 255), out[1])
        assertEquals(Color.rgb(64, 128, 255), out[2])
    }

    @Test
    fun streamingPngDecodesBackWithExactPixels() {
        val width = 37
        val height = 19
        val source = IntArray(width * height) { index ->
            val x = index % width
            val y = index / width
            Color.rgb((x * 7) % 256, (y * 13) % 256, (x * y) % 256)
        }
        val bytes = ByteArrayOutputStream()
        PngStreamWriter(bytes, width, height).use { writer ->
            for (y in 0 until height) writer.writeRowArgb(source, y * width)
            writer.finish()
        }

        val decoded = BitmapFactory.decodeByteArray(bytes.toByteArray(), 0, bytes.size())
        assertNotNull(decoded)
        assertEquals(width, decoded.width)
        assertEquals(height, decoded.height)
        val decodedPixels = IntArray(width * height)
        decoded.getPixels(decodedPixels, 0, width, 0, 0, width, height)
        assert(decodedPixels.contentEquals(source)) { "流式 PNG 解码后像素不一致" }
    }

    @Test
    fun planGuardProtectsHuge4xOutputsButAllowsTypical2x() {
        assertNull(SuperResolutionMath.validatePlan(4000, 3000, 2))
        assertEquals(null, SuperResolutionMath.validatePlan(400, 300, 4))
        assertEquals(6, SuperResolutionMath.totalBlocks(400, 300))
        val blocked = SuperResolutionMath.validatePlan(4000, 3000, 4)
        assert(blocked != null && blocked.contains("上限"))
    }
}

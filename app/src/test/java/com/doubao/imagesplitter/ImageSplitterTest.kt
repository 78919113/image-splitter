package com.doubao.imagesplitter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import org.junit.Assert.assertNotNull
import androidx.exifinterface.media.ExifInterface
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImageSplitterTest {

    @Test
    fun defaultCenterSplitsOddImageIntoAdjacentEqualHalves() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val file = File(context.cacheDir, "odd-normal.png")
        val source = Bitmap.createBitmap(101, 41, Bitmap.Config.ARGB_8888)
        for (y in 0 until 41) {
            for (x in 0 until 101) {
                source.setPixel(x, y, if (x < 50) Color.RED else Color.BLUE)
            }
        }
        file.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
        source.recycle()
        val uri = Uri.fromFile(file)

        val dims = ImageSplitter.readDimensions(context, uri)!!
        assertEquals(101, dims.width)
        assertEquals(41, dims.height)

        val preview = ImageSplitter.decodePreview(context, uri)
        assertEquals(101, preview.width)
        assertEquals(41, preview.height)
        preview.recycle()

        val parts = ImageSplitter.splitAndSave(
            context, uri, SplitDirection.VERTICAL, dims.width / 2, "odd.png",
        )
        assertEquals(2, parts.size)
        assertEquals(50, parts[0].width)
        assertEquals(51, parts[1].width)
        assertEquals(41, parts[0].height)
        assertEquals(41, parts[1].height)
        assertEquals(101, parts[0].width + parts[1].width)
        assertEquals(41, parts[0].height)
        assertEquals(41, parts[1].height)
        assertTrue(parts[0].uri != parts[1].uri)

        // 非中点位置也必须严格满足：位置 P 对应第一块宽 P，第二块宽 总宽-P。
        val offCenter = ImageSplitter.splitAndSave(
            context, uri, SplitDirection.VERTICAL, 20, "odd-offcenter.png",
        )
        assertEquals(20, offCenter[0].width)
        assertEquals(81, offCenter[1].width)

        val horizontal = ImageSplitter.splitAndSave(
            context, uri, SplitDirection.HORIZONTAL, 15, "odd-horizontal.png",
        )
        assertEquals(15, horizontal[0].height)
        assertEquals(26, horizontal[1].height)
        assertEquals(41, horizontal[0].height + horizontal[1].height)
    }

    @Test
    fun rotatedExifPreviewAndSplitUseSameOrientedDimensions() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val file = File(context.cacheDir, "rotated-90.jpg")
        val raw = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        for (y in 0 until 60) {
            for (x in 0 until 120) {
                raw.setPixel(x, y, if (x < 60) Color.RED else Color.BLUE)
            }
        }
        file.outputStream().use { raw.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        raw.recycle()

        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val uri = Uri.fromFile(file)
        val dims = ImageSplitter.readDimensions(context, uri)!!
        assertEquals(60, dims.width)
        assertEquals(120, dims.height)

        val preview = ImageSplitter.decodePreview(context, uri)
        assertEquals(dims.width, preview.width)
        assertEquals(dims.height, preview.height)
        preview.recycle()

        for (direction in listOf(SplitDirection.VERTICAL, SplitDirection.HORIZONTAL)) {
            val total = if (direction == SplitDirection.VERTICAL) dims.width else dims.height
            val position = total / 2
            val parts = ImageSplitter.splitAndSave(context, uri, direction, position, "rotated.jpg")
            assertEquals(2, parts.size)
            if (direction == SplitDirection.VERTICAL) {
                assertEquals(30, parts[0].width)
                assertEquals(30, parts[1].width)
                assertEquals(120, parts[0].height)
            } else {
                assertEquals(60, parts[0].width)
                assertEquals(60, parts[1].width)
                assertEquals(120, parts[0].height + parts[1].height)
            }
            parts.forEach { part ->
                assertTrue(part.width > 0 && part.height > 0)
            }
        }
    }

    @Test
    fun highDpiPngKeepsOriginalPixelDimensionsAndExactColors() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val width = 403
        val height = 205
        val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // 每个像素编码自己的坐标，输出后逐点比对可证明没有缩放或重采样。
        for (y in 0 until height) {
            for (x in 0 until width) {
                source.setPixel(
                    x, y,
                    Color.rgb(x % 256, y % 256, (x + y) % 256),
                )
            }
        }
        source.density = 1600
        val file = File(context.cacheDir, "high-dpi.png")
        file.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
        source.recycle()
        val uri = Uri.fromFile(file)

        val preview = ImageSplitter.decodePreview(context, uri)
        assertEquals(width, preview.width)
        assertEquals(height, preview.height)
        preview.recycle()

        val position = 201
        val parts = ImageSplitter.splitAndSave(context, uri, SplitDirection.VERTICAL, position, "dpi.png")
        assertEquals(201, parts[0].width)
        assertEquals(202, parts[1].width)

        parts.forEachIndexed { index, part ->
            val decoded = context.contentResolver.openInputStream(part.uri).use {
                assertNotNull(it)
                BitmapFactory.decodeStream(it)
            }
            assertNotNull(decoded)
            val leftOffset = if (index == 0) 0 else position
            for (px in listOf(0, part.width / 2, part.width - 1)) {
                for (py in listOf(0, part.height / 2, part.height - 1)) {
                    assertEquals(
                        "pixel mismatch at part=$index ($px,$py)",
                        Color.rgb((leftOffset + px) % 256, py % 256, (leftOffset + px + py) % 256),
                        decoded.getPixel(px, py),
                    )
                }
            }
            decoded.recycle()
        }
    }

    @Test
    fun previewSamplePolicyKeepsSharpNormalImagesAndBoundsLongImages() {
        assertEquals(2, ImageSplitter.previewSampleSize(4000, 3000))
        val normalSample = ImageSplitter.previewSampleSize(4000, 3000)
        assertTrue(4000 / normalSample >= 2000)

        val longSample = ImageSplitter.previewSampleSize(1080, 30000)
        val w = (1080 + longSample - 1) / longSample
        val h = (30000 + longSample - 1) / longSample
        assertTrue(maxOf(w, h) <= 2560)
        assertTrue(w.toLong() * h.toLong() <= 10_000_000L)
    }
}

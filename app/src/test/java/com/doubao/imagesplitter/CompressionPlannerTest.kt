package com.doubao.imagesplitter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CompressionPlannerTest {

    /** 体积随质量线性增长：q 质量 -> q*100 字节。 */
    private val linearEncoder: (Int) -> ByteArray = { quality -> ByteArray(quality * 100) }

    @Test
    fun binarySearchFindsHighestQualityUnderTarget() {
        val (quality, bytes, reached) = CompressionPlanner.findBestQuality(
            targetBytes = 5000,
            minQuality = 15,
            maxQuality = 95,
            encode = linearEncoder,
        )

        assertTrue(reached)
        assertEquals(50, quality)
        assertEquals(5000, bytes.size)
        assertTrue("选中的质量必须满足体积上限", bytes.size.toLong() <= 5000)
        assertTrue("再高一档就该超标", (quality + 1) * 100 > 5000)
    }

    @Test
    fun binarySearchReturnsLowestQualityWhenTargetImpossible() {
        val (quality, bytes, reached) = CompressionPlanner.findBestQuality(
            targetBytes = 1000,
            minQuality = 15,
            maxQuality = 95,
            encode = linearEncoder,
        )

        assertFalse(reached)
        assertEquals(15, quality)
        assertEquals(1500, bytes.size)
    }

    @Test
    fun binarySearchSucceedsWhenWholeRangeFits() {
        val (quality, bytes, reached) = CompressionPlanner.findBestQuality(
            targetBytes = 100_000,
            minQuality = 15,
            maxQuality = 95,
            encode = linearEncoder,
        )

        assertTrue(reached)
        assertEquals(95, quality)
        assertEquals(9500, bytes.size)
    }

    @Test
    fun binarySearchHandlesPlateauedEncoder() {
        // 质量超过 40 后体积不再变化：3000 字节以内最高可用的质量正好是 30
        val (quality, bytes, reached) = CompressionPlanner.findBestQuality(
            targetBytes = 3000,
            minQuality = 10,
            maxQuality = 90,
            encode = { q -> ByteArray(minOf(q, 40) * 100) },
        )

        assertTrue(reached)
        assertEquals(30, quality)
        assertEquals(3000, bytes.size)
    }

    @Test
    fun mimeTypeFollowsExtensionForSharing() {
        assertEquals("image/png", ImageIo.mimeTypeFor("a.PNG"))
        assertEquals("image/jpeg", ImageIo.mimeTypeFor("b.jpg"))
        assertEquals("image/jpeg", ImageIo.mimeTypeFor("c.JPEG"))
        assertEquals("image/webp", ImageIo.mimeTypeFor("d.webp"))
        assertEquals("image/png", ImageIo.mimeTypeFor("no-extension-png"))
    }

    @Test
    fun exportFormatsExposeLosslessFlagAndMime() {
        assertEquals("image/png", ExportFormat.PNG.mime)
        assertEquals("image/jpeg", ExportFormat.JPG.mime)
        assertEquals("image/webp", ExportFormat.WEBP_LOSSLESS.mime)
        assertEquals("image/webp", ExportFormat.WEBP_LOSSY.mime)
        assertTrue(ExportFormat.PNG.lossless)
        assertTrue(ExportFormat.WEBP_LOSSLESS.lossless)
        assertFalse(ExportFormat.JPG.lossless)
        assertFalse(ExportFormat.WEBP_LOSSY.lossless)
    }

    @Test
    fun formatBytesReadsAsHumanSizes() {
        assertEquals("512 B", ImageIo.formatBytes(512))
        assertEquals("1.0 KB", ImageIo.formatBytes(1024))
        assertEquals("1.00 MB", ImageIo.formatBytes(1024L * 1024L))
    }
}

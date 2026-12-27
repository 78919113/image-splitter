package com.doubao.imagesplitter

import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 功能 7 的落地依据：本 App 的所有导出都是「解码成 Bitmap → 重新编码写文件」，
 * 编码器不会搬运源文件里的 EXIF，所以导出结果天然不带 GPS / 拍摄设备等信息。
 * 这里用真实的 Bitmap.compress + ExifInterface 读回，验证这条事实而不是只写在文案里。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExifStripTest {

    private fun stripTo(dir: File, format: Bitmap.CompressFormat, name: String): File {
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        val out = File(dir, name)
        out.outputStream().use { bitmap.compress(format, 90, it) }
        bitmap.recycle()
        return out
    }

    @Test
    fun `导出 PNG 与 JPG 都不携带 GPS 元数据`() {
        val dir = File(System.getProperty("java.io.tmpdir"), "exif-strip-${System.nanoTime()}")
        dir.mkdirs()

        val cases = listOf(Bitmap.CompressFormat.PNG to "clean.png", Bitmap.CompressFormat.JPEG to "clean.jpg")
        cases.forEach { (format, name) ->
            val file = stripTo(dir, format, name)
            assertNotNull("导出文件应存在", file.takeIf { it.length() > 0 })

            val exif = ExifInterface(file.absolutePath)
            assertNull(
                "$name 不应带 GPS 纬度",
                exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE),
            )
            assertNull(
                "$name 不应带 GPS 经度",
                exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE),
            )
            assertNull(
                "$name 不应带拍摄机型",
                exif.getAttribute(ExifInterface.TAG_MODEL),
            )
        }
    }
}

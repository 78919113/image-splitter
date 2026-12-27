package com.doubao.imagesplitter

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * 模型落地逻辑：从 assets 拷到私有目录、只拷一次、残缺文件要重拷。
 * 这里只测文件流转（不碰 ORT 会话，native 库在 JVM 里加载不了）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrtModelLoaderTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun copiesAssetToPrivateDirWithSameLength() {
        val assetPath = "models/LICENSE_U2Net.txt"
        val assetBytes = context.assets.open(assetPath).use { it.readBytes().size.toLong() }
        val file = OrtModelLoader.modelFile(context, assetPath)

        assertTrue(file.exists())
        assertEquals(assetBytes, file.length())
        assertTrue("落盘文件不应留在 assets 路径里", !file.absolutePath.contains("assets/"))
    }

    @Test
    fun reusesExistingFileOnSecondCall() {
        val first = OrtModelLoader.modelFile(context, "models/LICENSE_U2Net.txt")
        val stamp = first.lastModified()
        Thread.sleep(60)
        val second = OrtModelLoader.modelFile(context, "models/LICENSE_U2Net.txt")

        assertEquals(first.absolutePath, second.absolutePath)
        assertEquals(stamp, second.lastModified())
    }

    @Test
    fun rewritesTruncatedFile() {
        val file = OrtModelLoader.modelFile(context, "models/LICENSE_RealESRGAN.txt")
        val full = file.length()
        val stamp = file.lastModified()
        file.writeText("broken")

        Thread.sleep(60)
        val repaired = OrtModelLoader.modelFile(context, "models/LICENSE_RealESRGAN.txt")

        assertEquals(file.absolutePath, repaired.absolutePath)
        assertEquals(full, repaired.length())
        assertTrue(repaired.lastModified() >= stamp)
        assertTrue("不应该残留 .part 临时文件", !File(repaired.parentFile, repaired.name + ".part").exists())
    }

    @Test
    fun differentAssetsDoNotCollide() {
        val a = OrtModelLoader.modelFile(context, "models/LICENSE_U2Net.txt")
        val b = OrtModelLoader.modelFile(context, "models/LICENSE_RealESRGAN.txt")
        assertEquals("models_LICENSE_U2Net.txt", a.name)
        assertEquals("models_LICENSE_RealESRGAN.txt", b.name)
    }
}

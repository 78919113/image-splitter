package com.doubao.imagesplitter.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportNamingTest {

    @Test
    fun forwardNumbering() {
        assertEquals("图_01.png", partFileName("图", 0, 1, 2, 4, false))
        assertEquals("图_04.png", partFileName("图", 3, 1, 2, 4, false))
    }

    @Test
    fun reversedNumberingStartsFromLastPart() {
        assertEquals("图_04.png", partFileName("图", 0, 1, 2, 4, true))
        assertEquals("图_01.png", partFileName("图", 3, 1, 2, 4, true))
    }

    @Test
    fun reversedRespectsCustomStart() {
        assertEquals("post_7.png", partFileName("post", 0, 5, 1, 3, true))
        assertEquals("post_5.png", partFileName("post", 2, 5, 1, 3, true))
    }

    @Test
    fun defaultExportBaseStripsExtension() {
        assertEquals("IMG_2026", defaultExportBase("IMG_2026.jpg"))
        assertEquals("无扩展名", defaultExportBase("无扩展名"))
    }
}

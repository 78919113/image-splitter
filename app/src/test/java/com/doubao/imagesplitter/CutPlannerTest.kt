package com.doubao.imagesplitter

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CutPlannerTest {

    private fun List<Pair<Rect, String>>.area(): Long =
        sumOf { it.first.width().toLong() * it.first.height().toLong() }

    private fun assertInsideBounds(rects: List<Pair<Rect, String>>, width: Int, height: Int) {
        rects.forEach { (rect, label) ->
            assertTrue("$label 越界：$rect", rect.left >= 0 && rect.top >= 0 && rect.right <= width && rect.bottom <= height)
            assertTrue("$label 空区域：$rect", rect.width() > 0 && rect.height() > 0)
        }
    }

    @Test
    fun halfVerticalOnOddWidthKeepsEveryPixel() {
        val width = 4001
        val height = 2999
        val spec = CutSpec(mode = CutMode.HALF, direction = SplitDirection.VERTICAL, halfPosition = 2001)
        val rects = CutPlanner.planRects(width, height, spec)

        assertEquals(2, rects.size)
        assertEquals(Rect(0, 0, 2001, height), rects[0].first)
        assertEquals(Rect(2001, 0, width, height), rects[1].first)
        assertEquals(width.toLong() * height, rects.area())
        // 相邻且不重叠：右半的 left 正好等于左半的 right
        assertEquals(rects[0].first.right, rects[1].first.left)
        assertInsideBounds(rects, width, height)
    }

    @Test
    fun halfHorizontalOnOddHeightKeepsEveryPixel() {
        val width = 151
        val height = 101
        val spec = CutSpec(mode = CutMode.HALF, direction = SplitDirection.HORIZONTAL, halfPosition = 51)
        val rects = CutPlanner.planRects(width, height, spec)

        assertEquals(Rect(0, 0, width, 51), rects[0].first)
        assertEquals(Rect(0, 51, width, height), rects[1].first)
        assertEquals(width.toLong() * height, rects.area())
    }

    @Test
    fun halfWithInvalidPositionFallsBackToCenter() {
        val spec = CutSpec(mode = CutMode.HALF, direction = SplitDirection.VERTICAL, halfPosition = 0)
        val rects = CutPlanner.planRects(1001, 701, spec)
        assertEquals(500, rects[0].first.right)
        assertEquals(1001.toLong() * 701, rects.area())
    }

    @Test
    fun multiCutKeepsCoverageContiguousAndComplete() {
        val width = 1001
        val height = 997
        val lines = listOf(900, 100, 500, 500, 0, 1001) // 含重复、越界与乱序
        val spec = CutSpec(mode = CutMode.MULTI, direction = SplitDirection.VERTICAL, cutLines = lines)
        val rects = CutPlanner.planRects(width, height, spec)

        assertEquals(4, rects.size)
        assertEquals(0, rects.first().first.left)
        assertEquals(width, rects.last().first.right)
        rects.zipWithNext().forEach { (a, b) ->
            assertEquals(a.first.right, b.first.left)
            assertEquals(a.first.top, b.first.top)
            assertEquals(a.first.bottom, b.first.bottom)
        }
        assertEquals(width.toLong() * height, rects.area())
        assertInsideBounds(rects, width, height)
    }

    @Test
    fun grid3x3OnOddSizeHasNoOverlapAndNoMissingPixels() {
        val width = 1003
        val height = 1002
        val spec = CutSpec(mode = CutMode.GRID, gridRows = 3, gridCols = 3)
        val rects = CutPlanner.planRects(width, height, spec)

        assertEquals(9, rects.size)
        assertEquals(width.toLong() * height, rects.area())
        assertInsideBounds(rects, width, height)

        // 第 0 列贴左边、最后一列贴右边；每行高度之和等于原图
        // 1002 / 3 正好整除，每行 334 高
        val rowHeights = rects.map { it.first.height() }.distinct().sorted()
        assertEquals(listOf(334), rowHeights)
        assertEquals(0, rects.first().first.left)
        assertEquals(width, rects[2].first.right)

        // 任意两块之间不能有重叠面积
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val overlap = Rect(rects[i].first)
                assertTrue("块 $i 与 $j 不应重叠", !overlap.intersect(rects[j].first))
            }
        }
    }

    @Test
    fun gridCustom7Columns5RowsCoversExactly() {
        val width = 1999
        val height = 1233
        val spec = CutSpec(mode = CutMode.GRID, gridRows = 5, gridCols = 7)
        val rects = CutPlanner.planRects(width, height, spec)

        assertEquals(35, rects.size)
        assertEquals(width.toLong() * height, rects.area())
        assertInsideBounds(rects, width, height)

        // 每行内部 7 列首尾相接，行首贴左边、行尾贴右边
        for (row in 0 until 5) {
            val rowRects = (0 until 7).map { col -> rects[row * 7 + col].first }
            rowRects.zipWithNext().forEach { (a, b) -> assertEquals(a.right, b.left) }
            assertEquals(0, rowRects.first().left)
            assertEquals(width, rowRects.last().right)
            rowRects.forEach { assertTrue("列宽只能是 floor 或 ceil", it.width() == 285 || it.width() == 286) }
        }
        // 行与行之间上下相接
        for (row in 0 until 4) {
            assertEquals(rects[row * 7].first.bottom, rects[(row + 1) * 7].first.top)
        }
    }

    @Test
    fun gridSingleCellReturnsWholeImage() {
        val spec = CutSpec(mode = CutMode.GRID, gridRows = 1, gridCols = 1)
        val rects = CutPlanner.planRects(801, 601, spec)
        assertEquals(1, rects.size)
        assertEquals(Rect(0, 0, 801, 601), rects[0].first)
    }

    @Test
    fun fixedHeightSlicesWithOverlapWalkToTheEnd() {
        val width = 1080
        val height = 1000
        val spec = CutSpec(
            mode = CutMode.FIXED,
            direction = SplitDirection.HORIZONTAL,
            sliceSize = 300,
            overlap = 50,
        )
        val rects = CutPlanner.planRects(width, height, spec)

        assertEquals(4, rects.size)
        assertEquals(0, rects.first().first.top)
        assertEquals(height, rects.last().first.bottom)
        rects.zipWithNext().forEach { (a, b) ->
            assertEquals("重叠高度应为 50", 50, a.first.bottom - b.first.top)
            assertEquals(250, b.first.top - a.first.top)
        }
        // 中间段等高，最后一段被裁短
        assertTrue(rects[0].first.height() == 300)
        assertTrue(rects.last().first.height() <= 300)
    }

    @Test
    fun fixedWidthSlicesStayInsideBounds() {
        val width = 777
        val height = 555
        val spec = CutSpec(
            mode = CutMode.FIXED,
            direction = SplitDirection.VERTICAL,
            sliceSize = 200,
            overlap = 0,
        )
        val rects = CutPlanner.planRects(width, height, spec)

        assertInsideBounds(rects, width, height)
        assertEquals(width, rects.last().first.right)
        rects.forEach { assertEquals(0, it.first.top) }
    }

    @Test
    fun summaryOfDescribesUniformAndMixedWidths() {
        val uniform = CutPlanner.planRects(
            1000,
            500,
            CutSpec(mode = CutMode.GRID, gridRows = 1, gridCols = 4),
        )
        assertEquals("共 4 块，每块 250 px", CutPlanner.summaryOf(uniform, true))

        val mixed = CutPlanner.planRects(
            1003,
            500,
            CutSpec(mode = CutMode.GRID, gridRows = 1, gridCols = 3),
        )
        val summary = CutPlanner.summaryOf(mixed, true)
        assertTrue(summary.startsWith("共 3 块（"))
    }
}

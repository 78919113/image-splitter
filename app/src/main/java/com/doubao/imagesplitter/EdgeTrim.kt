package com.doubao.imagesplitter

import android.graphics.Bitmap

/**
 * 切完自动裁掉纯色边（黑边 / 白边）。
 *
 * 场景：分镜稿、条漫、扫描件里，稿件本身四周带着黑边或白边；切出来的每一块如果各自带着这一圈，
 * 拼回去或者发到社媒都是一条条脏边。这里在"切块"之后按块各自判一次：
 * 取四角平均色当底色，从四条边往里扫"整行/整列是否都接近底色"，扫到不再是底色就停。
 *
 * 只裁掉确实一致的行列，底色不一致（渐变、照片）时一行都不动，所以不会有"误吃画面"的副作用。
 * 裁的是像素，不重采样，剩下的部分仍是原像素。
 */
object EdgeTrim {

    /** 底色容差：JPEG 噪点、抗锯齿边都在 26 以内，不会漏裁。 */
    private const val TOLERANCE = 26

    /** 至少留这么多像素，避免整块被裁空。 */
    private const val MIN_KEEP = 16

    data class Result(val bitmap: Bitmap, val trimmed: Boolean, val cutPx: Int)

    fun trim(bitmap: Bitmap): Result {
        val w = bitmap.width
        val h = bitmap.height
        if (w < MIN_KEEP * 2 || h < MIN_KEEP * 2) return Result(bitmap, false, 0)

        val bg = cornerColor(bitmap)
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)

        fun near(p: Int): Boolean {
            val dr = kotlin.math.abs(((p shr 16) and 0xFF) - ((bg shr 16) and 0xFF))
            val dg = kotlin.math.abs(((p shr 8) and 0xFF) - ((bg shr 8) and 0xFF))
            val db = kotlin.math.abs((p and 0xFF) - (bg and 0xFF))
            return dr <= TOLERANCE && dg <= TOLERANCE && db <= TOLERANCE
        }

        var top = 0
        while (top < h - MIN_KEEP) {
            var row = true
            val base = top * w
            for (x in 0 until w) if (!near(px[base + x])) { row = false; break }
            if (!row) break
            top++
        }
        var bottom = h - 1
        while (bottom >= top + MIN_KEEP) {
            var row = true
            val base = bottom * w
            for (x in 0 until w) if (!near(px[base + x])) { row = false; break }
            if (!row) break
            bottom--
        }
        var left = 0
        while (left < w - MIN_KEEP) {
            var col = true
            for (y in top..bottom) if (!near(px[y * w + left])) { col = false; break }
            if (!col) break
            left++
        }
        var right = w - 1
        while (right >= left + MIN_KEEP) {
            var col = true
            for (y in top..bottom) if (!near(px[y * w + right])) { col = false; break }
            if (!col) break
            right--
        }

        val cut = top + (h - 1 - bottom) + left + (w - 1 - right)
        if (cut <= 0) return Result(bitmap, false, 0)

        // 整块本来就是一片纯色（比如留白的末块）：裁完只剩个边角，反而是破坏，原样放行
        val keptW = right - left + 1
        val keptH = bottom - top + 1
        if (keptW * keptH * 100 < w * h * 25) return Result(bitmap, false, 0)

        val out = Bitmap.createBitmap(bitmap, left, top, right - left + 1, bottom - top + 1)
        if (out !== bitmap) bitmap.recycle()
        return Result(out, true, cut)
    }

    /** 四角平均色。四角差异过大（说明没有统一底色）就返回一个不可能匹配的值，让整块原样保留。 */
    private fun cornerColor(bitmap: Bitmap): Int {
        val w = bitmap.width
        val h = bitmap.height
        val c = intArrayOf(
            bitmap.getPixel(0, 0),
            bitmap.getPixel(w - 1, 0),
            bitmap.getPixel(0, h - 1),
            bitmap.getPixel(w - 1, h - 1),
        )
        val r = c.sumOf { (it shr 16) and 0xFF } / 4
        val g = c.sumOf { (it shr 8) and 0xFF } / 4
        val b = c.sumOf { it and 0xFF } / 4
        val spread = c.maxOf { it } - c.minOf { it }
        // 四角本身差很多 → 没有统一底色，直接给个绝不匹配的负数标记
        if (spread > 120) return -1
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}

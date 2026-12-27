package com.doubao.imagesplitter.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 轻量放大镜：直接用 drawImage 的 src 区域做一次局部采样，不建 GraphicsLayer、不录制整幅内容。
 *
 * 摆位原则（这一版改的）：镜头永远"悬"在手指上方，镜头下沿和手指中心之间留出 [minGap]，
 * 拇指再厚也挡不住镜面；同时从镜头拉一条虚线连到手指，并在手指落点画一个小空心圈，
 * 明确告诉用户"取的是这个点"，不会出现镜头里看到的那块料和手指下面那块对不上的错觉。
 *
 * @param finger 手指在画布上的位置（画布坐标，不是位图坐标）
 * @param minGap 镜头下沿与手指中心的最小间距，默认 auto（按半径算）
 * @param lift 显式指定镜头中心比手指高多少；null = 按半径和 [minGap] 自动算
 */
fun DrawScope.drawMagnifier(
    bitmap: ImageBitmap,
    finger: Offset,
    zoom: Float = 2.2f,
    radius: Dp = 46.dp,
    minGap: Dp = 0.dp,
    lift: Dp? = null,
    ring: Color = Color.White,
    tint: Color = Color(0xFF0A84FF),
    showPointer: Boolean = true,
) {
    val r = radius.toPx()
    if (r <= 0f || size.width <= 1f || size.height <= 1f) return
    // 默认留 34dp 缝隙：手指中心到镜面下沿，拇指肉再厚也压不住镜面
    val gap = if (minGap > 0.dp) minGap.toPx() else 34.dp.toPx()
    val liftPx = lift?.toPx() ?: (r + gap)

    var cx = finger.x.coerceIn(r + 2f, size.width - r - 2f)
    var cy = finger.y - liftPx
    val canGoAbove = finger.y - liftPx >= r + 2f
    if (canGoAbove) {
        // 上方够地方：正上方悬停，手指太靠边时往里挪一点，别让连线太歪
        cy = cy.coerceIn(r + 2f, size.height - r - 2f)
        if (finger.x < r + 2f) cx = (finger.x + r * 0.5f).coerceIn(r + 2f, size.width - r - 2f)
        if (finger.x > size.width - r - 2f) cx = (finger.x - r * 0.5f).coerceIn(r + 2f, size.width - r - 2f)
    } else {
        // 上方不够（图很矮 / 手指贴顶）：往"斜上方"让开，镜头和手指拉出一个 45° 的安全距离，
        // 手指往哪边偏就让它往对面偏，保证拇指肉压不到镜面。
        val clear = r + gap * 1.1f
        val dirX = if (finger.x < size.width / 2f) 1f else -1f
        cx = (finger.x + dirX * clear * 0.72f).coerceIn(r + 2f, size.width - r - 2f)
        cy = (finger.y - clear * 0.72f).coerceIn(r + 2f, size.height - r - 2f)
    }

    val bmpW = bitmap.width
    val bmpH = bitmap.height
    val scaleX = bmpW.toFloat() / size.width
    val scaleY = bmpH.toFloat() / size.height

    val winW = (r * 2f / zoom) * scaleX
    val winH = (r * 2f / zoom) * scaleY
    val srcCx = finger.x * scaleX
    val srcCy = finger.y * scaleY

    val left = (srcCx - winW / 2f).roundToInt().coerceIn(0, (bmpW - 1).coerceAtLeast(0))
    val top = (srcCy - winH / 2f).roundToInt().coerceIn(0, (bmpH - 1).coerceAtLeast(0))
    val w = winW.roundToInt().coerceIn(1, bmpW - left)
    val h = winH.roundToInt().coerceIn(1, bmpH - top)

    // 连线 + 落点圈：先画，镜头会把压住的那截盖掉
    if (showPointer) {
        // 连线从镜面朝向手指的那一点出发，镜头在正上方还是侧边都指得对
        val dxc = finger.x - cx
        val dyc = finger.y - cy
        val dist = kotlin.math.sqrt(dxc * dxc + dyc * dyc)
        val ux = if (dist > 0.5f) dxc / dist else 0f
        val uy = if (dist > 0.5f) dyc / dist else 1f
        val startAt = Offset(cx + ux * (r - 1f), cy + uy * (r - 1f))
        drawLine(
            color = tint.copy(alpha = 0.55f),
            start = startAt,
            end = finger,
            strokeWidth = 1.4.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
        )
        val dot = 6.dp.toPx()
        drawCircle(color = tint.copy(alpha = 0.10f), radius = dot * 2.4f, center = finger)
        drawCircle(color = ring.copy(alpha = 0.9f), radius = dot, center = finger)
        drawCircle(color = tint, radius = dot * 0.42f, center = finger)
    }

    val circle = Path().apply {
        addOval(Rect(cx - r, cy - r, cx + r, cy + r))
    }

    // 外圈柔光，让镜头从图上"浮"起来
    drawCircle(
        color = Color(0x33000000),
        radius = r + 2.5f,
        center = Offset(cx, cy),
        style = Stroke(width = 6.dp.toPx()),
    )
    clipPath(circle) {
        drawImage(
            image = bitmap,
            srcOffset = IntOffset(left, top),
            srcSize = IntSize(w, h),
            dstOffset = IntOffset((cx - r).roundToInt(), (cy - r).roundToInt()),
            dstSize = IntSize((r * 2f).roundToInt(), (r * 2f).roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
    drawCircle(
        color = ring,
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = 2.dp.toPx()),
    )
    // 镜头中心十字：告诉用户"取的就是这一点"
    val cross = 7.dp.toPx()
    val crossGap = 3.dp.toPx()
    drawLine(tint.copy(alpha = 0.85f), Offset(cx + crossGap, cy), Offset(cx + cross, cy), 1.4.dp.toPx())
    drawLine(tint.copy(alpha = 0.85f), Offset(cx - cross, cy), Offset(cx - crossGap, cy), 1.4.dp.toPx())
    drawLine(tint.copy(alpha = 0.85f), Offset(cx, cy + crossGap), Offset(cx, cy + cross), 1.4.dp.toPx())
    drawLine(tint.copy(alpha = 0.85f), Offset(cx, cy - cross), Offset(cx, cy - crossGap), 1.4.dp.toPx())
}

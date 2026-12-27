package com.doubao.imagesplitter.ui

import ui.feice.mochi.basic.MochiFocusLens
import ui.feice.mochi.basic.rememberMochiFocusLensState
import androidx.compose.ui.unit.DpSize
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.ColorMath
import com.doubao.imagesplitter.ImageInfoDetails
import com.doubao.imagesplitter.SplitterUiState
import com.doubao.imagesplitter.SplitterViewModel
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

@Composable
fun InspectTab(
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    onPickImage: () -> Unit,
) {
    val image = state.image

    if (image == null) {
        PickImageCard(
            loading = state.loadingImage,
            title = "选择要取色 / 体检的图片",
            subtitle = "点击图片按原图像素精确取色，并自动提取主色、读取 EXIF 与隐私信息",
            onPickImage = onPickImage,
        )
        return
    }

    val context = LocalContext.current

    ImageInfoSection(image = image, onPickAnother = onPickImage)

    MochiListSection(
        header = "图上取色",
        footer = "按住图片会弹出 3 倍放大镜，拖到要的那一点再松手才取色；颜色按原图 1×1 像素解码，不受预览缩放影响。",
    ) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val aspect = image.width.toFloat() / image.height.toFloat().coerceAtLeast(1f)
                val maxStageHeight = 330.dp
                val naturalHeight = maxWidth / aspect.coerceAtLeast(0.05f)
                val stageHeight = if (naturalHeight <= maxStageHeight) naturalHeight else maxStageHeight
                val stageWidth = stageHeight * aspect.coerceAtLeast(0.05f)

                val stage = rememberStageBitmap(image.preview, 1080)
                val finger = remember { mutableStateOf<Offset?>(null) }
                val scheme = MochiTheme.colorScheme

                Box(
                    modifier = Modifier.fillMaxWidth().height(stageHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(stageWidth)
                            .height(stageHeight)
                            .clip(RoundedCornerShape(10.dp)),
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(stageHeight)) {
                            drawImage(
                                image = stage,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.Low,
                            )
                            // 按住时一次局部采样出放大镜，不建图层、不录整图
                            finger.value?.let { touch ->
                                drawMagnifier(
                                    bitmap = stage,
                                    finger = touch,
                                    zoom = 3f,
                                    radius = 40.dp,
                                    tint = scheme.primary,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(image.uri) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        var last = down.position
                                        finger.value = last
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) break
                                            last = change.position
                                            finger.value = last
                                            change.consume()
                                        }
                                        finger.value = null
                                        val previewX = (last.x * image.preview.width / size.width).roundToInt()
                                        val previewY = (last.y * image.preview.height / size.height).roundToInt()
                                        viewModel.pickColorAt(previewX, previewY)
                                    }
                                },
                        )
                    }
                }
            }

            state.pickedColor?.let { color ->
                val hex = ColorMath.hex(color)
                val rgb = "rgb(${(color shr 16) and 255}, ${(color shr 8) and 255}, ${color and 255})"
                val px = state.pickedPoint

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                            .clip(CircleShape),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = hex, style = MochiTheme.textStyles.headlineSmall, color = MochiTheme.colorScheme.onSurface)
                        Text(
                            text = if (px != null) "$rgb · 原图坐标 (${px.first}, ${px.second})" else rgb,
                            style = MochiTheme.textStyles.footnote,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
                    MochiButton(
                        onClick = { copyText(context, hex, "HEX") },
                        style = MochiButtonStyle.Tonal,
                        modifier = Modifier.weight(1f),
                    ) {
                        MochiLucideIcon(name = "pipette", size = 16.dp, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("复制 HEX")
                    }
                    MochiButton(
                        onClick = { copyText(context, "$rgb · $hex", "RGB") },
                        style = MochiButtonStyle.Tonal,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("复制 RGB")
                    }
                }
            } ?: Text(
                text = if (state.picking) "正在解码原图像素…" else "按住图片拖动对准，松手取色",
                style = MochiTheme.textStyles.footnote,
                color = MochiTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    PaletteSection(state = state, viewModel = viewModel)

    InfoSection(info = state.info)

    InspectAdviceSection(info = state.info)
}

@Composable
private fun PaletteSection(state: SplitterUiState, viewModel: SplitterViewModel) {
    val context = LocalContext.current
    val colors = MochiTheme.colorScheme

    MochiListSection(
        header = "主色色板",
        footer = "对缩略图像素做加权 k-means，按占比排序取 5 个主色；点色块复制 HEX。",
    ) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
                if (state.palette.isEmpty()) {
                    Text(
                        text = "这张图还没取到主色",
                        style = MochiTheme.textStyles.subhead,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    MochiChip(label = "重新提取", selected = false, onClick = viewModel::refreshPalette)
                } else {
                    state.palette.forEach { paletteColor ->
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(paletteColor))
                                    .pointerInput(paletteColor) {
                                        detectTapGestures {
                                            copyText(context, ColorMath.hex(paletteColor), "主色")
                                        }
                                    },
                            )
                            Text(
                                text = ColorMath.hex(paletteColor),
                                style = MochiTheme.textStyles.footnote,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (state.palette.isNotEmpty()) {
                SecondaryCta(
                    text = "重新提取主色",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = viewModel::refreshPalette,
                )
            }
        }
    }
}

@Composable
private fun InfoSection(info: ImageInfoDetails?) {
    val colors = MochiTheme.colorScheme

    MochiListSection(
        header = "图片体检",
        footer = "EXIF 只读取本地文件头，不上传；分辨率 / DPI 来自文件元数据。本 App 的一切导出都走 Bitmap 重编码，原图 EXIF / GPS 不会被写进新文件。",
    ) {
        if (info == null) {
            MochiListRow(
                title = "暂时读不到元信息",
                subtitle = "可能不是标准图片文件，或系统未返回文件名与大小。",
            )
            return@MochiListSection
        }

        MochiListRow(
            title = "像素尺寸",
            subtitle = "${info.width} × ${info.height} px · ${info.megapixels} MP · 比例 ${info.ratio}",
        )
        MochiListRow(
            title = "文件格式与体积",
            subtitle = "${info.mimeType} · ${info.fileSizeText}",
        )
        MochiListRow(
            title = "DPI",
            subtitle = info.dpiText,
        )
        MochiListRow(
            title = "拍摄设备",
            subtitle = info.cameraText,
        )
        MochiListRow(
            title = "拍摄时间",
            subtitle = info.shotTime,
        )
        MochiListRow(
            title = "曝光参数",
            subtitle = info.exposureText,
        )
        MochiListRow(
            title = "方向标记",
            subtitle = info.orientationText,
        )
        MochiListRow(
            title = if (info.hasGps) "含 GPS 位置信息（隐私风险）" else "不含 GPS 位置信息",
            subtitle = if (info.hasGps) {
                "这张图的 EXIF 里带拍摄坐标，原图直发会暴露位置。用本 App 任意功能导出时都会重新编码，不会带出 GPS。"
            } else {
                "EXIF 中没有 GPS 坐标，可以放心分享。"
            },
            trailing = if (info.hasGps) {
                {
                    MochiLucideIcon(
                        name = "image",
                        size = 18.dp,
                        tint = colors.primary,
                        contentDescription = "隐私提示",
                    )
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun InspectAdviceSection(info: ImageInfoDetails?) {
    if (info == null) return
    val colors = MochiTheme.colorScheme
    val tips = buildList {
        if (info.hasGps) {
            add("含定位信息：直接发原图会泄露拍摄地点，用本 App 导出（切图 / 超分 / 转换 / 拼接）得到的文件不含任何 EXIF。")
        }
        if (info.width.toLong() * info.height.toLong() > 32_000_000L) {
            add("像素超过 3200 万：切图与超分会等比缩小预览，像素级操作仍按原图区域解码，注意留出内存。")
        }
        if (maxOf(info.width, info.height) > 6000) {
            add("长边超过 6000 px：部分社交平台会自动压缩，发原图前可用「拼接与格式」页压到目标体积。")
        }
        if (info.mimeType.contains("png", ignoreCase = true)) {
            add("PNG 已无损：转 JPG 体积能小很多，但会丢掉透明通道。")
        }
        if (isEmpty()) add("这张图没有明显隐患，尺寸、体积与元信息都正常。")
    }

    MochiListSection(header = "体检建议") {
        tips.forEach { tip ->
            MochiListRow(
                title = tip,
                leading = {
                    MochiLucideIcon(
                        name = "info",
                        size = 18.dp,
                        tint = if (info.hasGps) colors.primary else colors.onSurfaceVariant,
                        contentDescription = null,
                    )
                },
            )
        }
    }
}

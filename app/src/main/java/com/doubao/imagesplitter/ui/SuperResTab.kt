package com.doubao.imagesplitter.ui

import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiLightboxState
import ui.feice.mochi.basic.mochiLightboxSource
import ui.feice.mochi.basic.rememberMochiLightboxState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.LoadedImage
import com.doubao.imagesplitter.SavedImagePart
import com.doubao.imagesplitter.SrModel
import com.doubao.imagesplitter.SplitterUiState
import com.doubao.imagesplitter.SplitterViewModel
import com.doubao.imagesplitter.SuperResolutionMath
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SuperResTab(
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    onPickImage: () -> Unit,
) {
    val image = state.image

    if (image == null) {
        PickImageCard(
            loading = state.loadingImage,
            title = "选择要超分的图片",
            subtitle = "三个本地 ONNX 模型可切换，全程离线推理",
            onPickImage = onPickImage,
        )
        return
    }

    ImageInfoSection(image = image, onPickAnother = onPickImage)

    // 出结果后结果直接顶上去（含前后对比），参数留在下面继续调；没结果时先给一眼原图
    val result = state.srResult
    if (result != null) {
        SrResultSection(
            part = result,
            state = state,
            viewModel = viewModel,
            image = image,
        )
    } else {
        SourcePreview(image = image, maxHeight = 300.dp, label = "超分输入")
    }

    SrSettingsSection(state = state, image = image, viewModel = viewModel)
}

@Composable
private fun SrSettingsSection(
    state: SplitterUiState,
    image: LoadedImage,
    viewModel: SplitterViewModel,
) {
    val colors = MochiTheme.colorScheme
    val (outW, outH) = SuperResolutionMath.outputSize(image.width, image.height, state.srScale)
    val planError = SuperResolutionMath.validatePlan(image.width, image.height, state.srScale)
    val megaPixels = (outW.toLong() * outH.toLong() / 100_000L) / 10.0

    MochiListSection(
        header = "超清放大",
        footer = buildString {
            append(state.srModel.description.trimEnd('。'))
            append("。2× 由模型 4× 结果做 2×2 均值合成，更快；超大图建议先切块。")
            if (state.srModel.heavy) append(" 23 层重模型在 CPU 上很慢。")
        },
    ) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            MochiSegmentedControl(
                selectedIndex = state.srModel.ordinal,
                onSelect = { index -> viewModel.setSrModel(SrModel.entries[index]) },
                items = persistentListOf("轻量通用", "高清通用", "动漫插画"),
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.srRunning,
            )

            MochiSegmentedControl(
                selectedIndex = if (state.srScale == 2) 0 else 1,
                onSelect = { index -> viewModel.setSrScale(if (index == 0) 2 else 4) },
                items = persistentListOf("2× 均衡", "4× 高清"),
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.srRunning,
            )

            ParamRow(
                label = "输出尺寸",
                value = "$outW × $outH px · $megaPixels MP",
            )

            if (planError != null) {
                Hint(text = planError)
            }

            if (state.srRunning) {
                ProgressRow(
                    progress = state.srProgress,
                    text = state.srProgressText,
                    hint = "本地 AI 正在逐块重建，可中途取消",
                    onCancel = viewModel::cancelSuperResolution,
                )
            } else {
                MochiButton(
                    onClick = viewModel::startSuperResolution,
                    enabled = planError == null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MochiLucideIcon(name = "sparkles", size = 18.dp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("开始 ${state.srScale}× 超分（${state.srModel.shortLabel}）")
                }
            }
        }
    }
}

@Composable
private fun SrResultSection(
    part: SavedImagePart,
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    image: LoadedImage,
) {
    val context = LocalContext.current
    val colors = MochiTheme.colorScheme
    val srPreview = state.srPreview
    val lightbox = rememberMochiLightboxState()
    val scale = (part.width / image.width).coerceAtLeast(1)

    MochiListSection(
        header = "超分结果",
        footer = if (state.srSaved) {
            "${part.fileName} · 已保存到 相册/Pictures/图片分割"
        } else {
            "${part.fileName} · 还没进相册：满意再存，不满意可以换模型/倍率重跑"
        },
    ) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            Text(
                text = "${part.width} × ${part.height} px",
                style = MochiTheme.textStyles.body,
                color = colors.onSurface,
            )

            if (srPreview != null) {
                BeforeAfterCompare(
                    original = rememberStageBitmap(image.preview, 1200),
                    superImage = rememberStageBitmap(srPreview, 1200),
                    aspect = image.width.toFloat() / image.height.toFloat().coerceAtLeast(1f),
                    fraction = state.compareFraction,
                    onFraction = viewModel::setCompareFraction,
                    lightbox = lightbox,
                )
            }

            if (srPreview != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "细节看不准就全屏放大，双指继续放大",
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    MochiChip(
                        label = "全屏看",
                        selected = false,
                        onClick = { lightbox.open("superres") },
                    )
                }
                SingleImageLightbox(
                    state = lightbox,
                    bitmap = srPreview,
                    aspect = image.width.toFloat() / image.height.coerceAtLeast(1),
                    caption = "超分结果 · ${image.width} × ${image.height} px",
                )
            }

            MochiButton(
                onClick = { viewModel.saveSrResult() },
                enabled = !state.srSaved,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.srSaved) "已保存到相册" else "保存到相册")
            }

            if (state.srSaved) {
                Row(horizontalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
                    MochiButton(
                        onClick = { openImage(context, part) },
                        style = MochiButtonStyle.Tonal,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("打开")
                    }
                    MochiButton(
                        onClick = { shareImage(context, part) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("分享")
                    }
                }
            }
        }
    }

    DetailCompareSection(
        image = image,
        scale = scale,
        state = state,
        viewModel = viewModel,
    )
}

@Composable
private fun BeforeAfterCompare(
    original: ImageBitmap,
    superImage: ImageBitmap,
    aspect: Float,
    fraction: Float,
    onFraction: (Float) -> Unit,
    lightbox: MochiLightboxState,
) {
    val colors = MochiTheme.colorScheme
    val safe = fraction.coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "原图",
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "超分后（按住分割线左右拖）",
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )
        }

        MochiSurface(color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                val maxStageHeight = 340.dp
                val naturalHeight = maxWidth / aspect.coerceAtLeast(0.05f)
                val stageHeight = if (naturalHeight <= maxStageHeight) naturalHeight else maxStageHeight
                val stageWidth = stageHeight * aspect.coerceAtLeast(0.05f)

                Box(
                    modifier = Modifier.fillMaxWidth().height(stageHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(stageWidth)
                            .height(stageHeight)
                            .clip(RoundedCornerShape(10.dp))
                            .mochiLightboxSource(lightbox, "superres", 10.dp),
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(stageHeight)) {
                            val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
                            val split = size.width * safe
                            clipRect(right = split) {
                                drawImage(
                                    image = original,
                                    dstSize = dst,
                                    filterQuality = FilterQuality.Low,
                                )
                            }
                            clipRect(left = split) {
                                drawImage(
                                    image = superImage,
                                    dstSize = dst,
                                    filterQuality = FilterQuality.Low,
                                )
                            }
                            drawLine(
                                color = Color(0xCC000000),
                                start = Offset(split, 0f),
                                end = Offset(split, size.height),
                                strokeWidth = 6f,
                            )
                            drawLine(
                                color = Color.White,
                                start = Offset(split, 0f),
                                end = Offset(split, size.height),
                                strokeWidth = 3f,
                            )
                            // 圆形抓手：提示这根线可以直接用手指拖
                            val handleRadius = 13.dp.toPx()
                            val centerY = size.height / 2f
                            drawCircle(color = Color.White, radius = handleRadius, center = Offset(split, centerY))
                            drawCircle(
                                color = Color(0x55000000),
                                radius = handleRadius,
                                center = Offset(split, centerY),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f),
                            )
                            drawLine(
                                color = Color(0x99000000),
                                start = Offset(split - handleRadius * 0.55f, centerY),
                                end = Offset(split - handleRadius * 0.2f, centerY),
                                strokeWidth = 3f,
                            )
                            drawLine(
                                color = Color(0x99000000),
                                start = Offset(split + handleRadius * 0.2f, centerY),
                                end = Offset(split + handleRadius * 0.55f, centerY),
                                strokeWidth = 3f,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(stageHeight)
                                .pointerInput(aspect) {
                                    // 以前按下就 consume，整块图把页面滚动全吃了。
                                    // 现在：只有"横向为主"的滑动才接管（分割线本来就是左右拖），轻点才跳线，竖直滑动照常滚页面。
                                    val slopPx = 10.dp.toPx()
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        var moved = false
                                        var grabbed = false
                                        drag(down.id) { change ->
                                            val dx = change.position.x - down.position.x
                                            val dy = change.position.y - down.position.y
                                            if (!grabbed) {
                                                if (abs(dx) < slopPx && abs(dy) < slopPx) return@drag
                                                if (abs(dx) <= abs(dy)) return@drag
                                                grabbed = true
                                            }
                                            moved = true
                                            onFraction((change.position.x / size.width).coerceIn(0f, 1f))
                                            change.consume()
                                        }
                                        if (!moved) {
                                            onFraction((down.position.x / size.width).coerceIn(0f, 1f))
                                        }
                                    }
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailCompareSection(
    image: LoadedImage,
    scale: Int,
    state: SplitterUiState,
    viewModel: SplitterViewModel,
) {
    val colors = MochiTheme.colorScheme
    val density = LocalDensity.current
    val scaleSafe = scale.coerceAtLeast(1)

    MochiListSection(
        header = "100% 原像素",
        footer = "上面图里白框就是正在取样的一块：按住框直接拖到你想看的位置，或者用下面两个进度条精调；松手才裁一次（拖动中绝不解码），所以不会卡。" +
            "底线两张 1:1 是同一块的原图 / 超分结果，最近邻不插值。",
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.CardPadH, vertical = Ui.CardPadV)) {
            val stageWidth = maxWidth
            val aspect = image.width.toFloat() / image.height.toFloat().coerceAtLeast(1f)
            val stageHeight = minOf(stageWidth / aspect.coerceAtLeast(0.05f), 240.dp)
            val fittedWidth = minOf(stageWidth, stageHeight * aspect.coerceAtLeast(0.05f))
            val viewPx = with(density) { fittedWidth.toPx() }
            val viewOrig = (viewPx / scaleSafe).roundToInt().coerceAtLeast(8)
            val boxWdp = fittedWidth * (viewOrig.toFloat() / image.width).coerceIn(0.02f, 1f)
            val boxHdp = stageHeight * (viewOrig.toFloat() / image.height).coerceIn(0.02f, 1f)
            val paneSize = ((stageWidth - 12.dp) / 2f).coerceAtLeast(80.dp)

            var dragCenter by remember(image.uri) { mutableStateOf<Offset?>(null) }

            LaunchedEffect(viewPx, scaleSafe, image.uri, state.srResult?.uri) {
                viewModel.loadDetailCrop(scaleSafe, viewPx, viewPx)
            }

            Column(verticalArrangement = Arrangement.spacedBy(Ui.Gap)) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(fittedWidth)
                            .height(stageHeight)
                            .clip(RoundedCornerShape(10.dp)),
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(stageHeight)) {
                            drawImage(
                                image = image.preview,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.Low,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(stageHeight)
                                .pointerInput(stageWidth, boxWdp, boxHdp) {
                                    val halfW = with(density) { boxWdp.toPx() } / 2f
                                    val halfH = with(density) { boxHdp.toPx() } / 2f
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val cx0 = (state.detailViewX * size.width)
                                            .coerceIn(halfW, size.width - halfW)
                                        val cy0 = (state.detailViewY * size.height)
                                            .coerceIn(halfH, size.height - halfH)
                                        // 只有按在白框里才开始拖框；按在外面竖着划照常滚页面
                                        val inside = abs(down.position.x - cx0) <= halfW && abs(down.position.y - cy0) <= halfH
                                        if (!inside) return@awaitEachGesture
                                        dragCenter = Offset(cx0, cy0)
                                        drag(down.id) { change ->
                                            dragCenter = Offset(
                                                (cx0 + (change.position.x - down.position.x)).coerceIn(halfW, size.width - halfW),
                                                (cy0 + (change.position.y - down.position.y)).coerceIn(halfH, size.height - halfH),
                                            )
                                            change.consume()
                                        }
                                        val end = dragCenter
                                        dragCenter = null
                                        if (end != null) {
                                            viewModel.setDetailPosition(end.x / size.width, end.y / size.height)
                                            viewModel.loadDetailCrop(scaleSafe, viewPx, viewPx)
                                        }
                                    }
                                },
                        )
                        // 取样框：跟着滑块走，尺寸 = 视窗对应的原图面积。
                        // 白框本身也能直接按住拖（拖框只在本地态里走，松手才落库 + 裁一次），
                        // 所以既保留滑块精调，又能"想比哪块就按着框挪过去"。
                        Canvas(modifier = Modifier.fillMaxWidth().height(stageHeight)) {
                            val cx = dragCenter?.x?.coerceIn(boxWdp.toPx() / 2f, size.width - boxWdp.toPx() / 2f)
                                ?: (state.detailViewX * size.width).coerceIn(boxWdp.toPx() / 2f, size.width - boxWdp.toPx() / 2f)
                            val cy = dragCenter?.y?.coerceIn(boxHdp.toPx() / 2f, size.height - boxHdp.toPx() / 2f)
                                ?: (state.detailViewY * size.height).coerceIn(boxHdp.toPx() / 2f, size.height - boxHdp.toPx() / 2f)
                            val left = cx - boxWdp.toPx() / 2f
                            val top = cy - boxHdp.toPx() / 2f
                            val w = boxWdp.toPx()
                            val h = boxHdp.toPx()
                            drawRect(
                                color = Color(0x55000000),
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f),
                            )
                            drawRect(
                                color = if (dragCenter != null) colors.primary else Color.White,
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f),
                            )
                            val tick = 9.dp.toPx()
                            drawLine(Color.White, Offset(left, top), Offset(left + tick, top), 3f)
                            drawLine(Color.White, Offset(left, top), Offset(left, top + tick), 3f)
                            drawLine(Color.White, Offset(left + w, top), Offset(left + w - tick, top), 3f)
                            drawLine(Color.White, Offset(left + w, top), Offset(left + w, top + tick), 3f)
                            drawLine(Color.White, Offset(left, top + h), Offset(left + tick, top + h), 3f)
                            drawLine(Color.White, Offset(left, top + h), Offset(left, top + h - tick), 3f)
                            drawLine(Color.White, Offset(left + w, top + h), Offset(left + w - tick, top + h), 3f)
                            drawLine(Color.White, Offset(left + w, top + h), Offset(left + w, top + h - tick), 3f)
                        }
                    }
                }

                // 位置两个"进度条"（细轨道 + 胶囊拇指，按住可相对拖动）直接放在图下面，好点
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("水平位置", style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${(state.detailViewX * 100).roundToInt()}%",
                            style = MochiTheme.textStyles.footnote,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(1f).wrapContentWidth(Alignment.End),
                        )
                    }
                    MochiSlider(
                        value = state.detailViewX,
                        onValueChange = { viewModel.setDetailPosition(it, state.detailViewY) },
                        onValueChangeFinished = { viewModel.loadDetailCrop(scaleSafe, viewPx, viewPx) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("垂直位置", style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${(state.detailViewY * 100).roundToInt()}%",
                            style = MochiTheme.textStyles.footnote,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(1f).wrapContentWidth(Alignment.End),
                        )
                    }
                    MochiSlider(
                        value = state.detailViewY,
                        onValueChange = { viewModel.setDetailPosition(state.detailViewX, it) },
                        onValueChangeFinished = { viewModel.loadDetailCrop(scaleSafe, viewPx, viewPx) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text(
                    text = "取样块 ${viewOrig} × ${viewOrig} px（原图坐标 ${(state.detailViewX * image.width).roundToInt()}, ${(state.detailViewY * image.height).roundToInt()}）" +
                        if (state.detailCropLoading) " · 正在裁…" else "",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(Ui.Gap), modifier = Modifier.fillMaxWidth()) {
                    DetailPane(
                        label = "原图 1:1",
                        image = state.detailOriginal,
                        sideLen = paneSize,
                        modifier = Modifier.weight(1f),
                    )
                    DetailPane(
                        label = "超分同区域 1:1",
                        image = state.detailSuper,
                        sideLen = paneSize,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailPane(
    label: String,
    image: ImageBitmap?,
    sideLen: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val colors = MochiTheme.colorScheme

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(sideLen)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            if (image == null) {
                Checkerboard(modifier = Modifier.fillMaxWidth().height(sideLen))
                Text(
                    text = "等待取样",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                Canvas(modifier = Modifier.fillMaxWidth().height(sideLen)) {
                    drawImage(
                        image = image,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        filterQuality = FilterQuality.None,
                    )
                }
            }
        }
    }
}

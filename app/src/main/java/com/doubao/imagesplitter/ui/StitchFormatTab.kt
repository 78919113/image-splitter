package com.doubao.imagesplitter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.ExportFormat
import com.doubao.imagesplitter.ImageIo
import com.doubao.imagesplitter.SplitterUiState
import com.doubao.imagesplitter.SplitterViewModel
import com.doubao.imagesplitter.StitchDirection
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiIntensitySlider
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiStepper
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListIconTile
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

@Composable
fun StitchFormatTab(
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    onPickImage: () -> Unit,
    onPickMultiple: () -> Unit,
) {
    StitchSection(state = state, viewModel = viewModel, onPickMultiple = onPickMultiple)
    ConvertSection(state = state, viewModel = viewModel, onPickImage = onPickImage)
}

@Composable
private fun StitchSection(
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    onPickMultiple: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MochiTheme.colorScheme
    val count = state.stitchUris.size

    MochiListSection(
        header = "多图无损拼接",
        footer = "每张图按自己的原始像素绘制，不缩放；画布不足处用背景色补齐，导出无损 PNG。单次最多 20 张、4800 万像素。",
    ) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (count == 0) "还没有选择图片" else "已选 $count 张（按顺序拼接）",
                    style = MochiTheme.textStyles.body,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                MochiButton(onClick = onPickMultiple, style = MochiButtonStyle.Tonal) {
                    Text(if (count == 0) "选择图片" else "追加")
                }
            }

            if (state.stitchThumbs.isNotEmpty()) {
                var picked by remember(state.stitchThumbs.size) { mutableStateOf<Int?>(null) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    state.stitchThumbs.forEachIndexed { index, thumb ->
                        val isPicked = picked == index
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .then(
                                    if (isPicked) {
                                        Modifier.border(2.dp, colors.primary, RoundedCornerShape(8.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable {
                                    val current = picked
                                    when {
                                        current == null -> picked = index
                                        current == index -> picked = null
                                        else -> {
                                            viewModel.moveStitch(current, index)
                                            picked = null
                                        }
                                    }
                                },
                        ) {
                            Canvas(modifier = Modifier.size(72.dp)) {
                                drawImage(
                                    image = thumb,
                                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                    filterQuality = FilterQuality.Low,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(3.dp)
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(colors.scrim.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MochiTheme.textStyles.footnote,
                                    color = colors.onPrimary,
                                )
                            }
                            MochiIconButton(
                                onClick = { viewModel.removeStitchAt(index) },
                                style = MochiButtonStyle.Tonal,
                                size = 26.dp,
                                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp),
                            ) {
                                Text(
                                    text = "×",
                                    style = MochiTheme.textStyles.footnote,
                                    color = colors.onSurface,
                                )
                            }
                        }
                    }
                }
                Text(
                    text = if (picked == null) "点一张、再点另一张，两张互换拼接顺序。" else "已选中第 ${(picked ?: 0) + 1} 张，再点一张换过去。",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }

            MochiSegmentedControl(
                selectedIndex = when {
                    state.stitchGridMode -> 2
                    state.stitchDirection == StitchDirection.VERTICAL -> 0
                    else -> 1
                },
                onSelect = { index ->
                    if (index == 2) {
                        viewModel.setStitchGridMode(true)
                    } else {
                        viewModel.setStitchGridMode(false)
                        viewModel.setStitchDirection(if (index == 0) StitchDirection.VERTICAL else StitchDirection.HORIZONTAL)
                    }
                },
                items = persistentListOf("上下竖拼", "左右横拼", "网格模板"),
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.stitchRunning,
            )

            if (state.stitchGridMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "网格列数",
                        style = MochiTheme.textStyles.body,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    MochiStepper(
                        value = state.stitchCols,
                        onValueChange = viewModel::setStitchCols,
                        range = 1..6,
                        format = { "$it 列" },
                        enabled = !state.stitchRunning,
                    )
                }
                Text(
                    text = "行数自动算：${state.stitchUris.size} 张 ÷ ${state.stitchCols} 列 = " +
                        "${(state.stitchUris.size + state.stitchCols - 1) / state.stitchCols} 行；每格统一尺寸，图按比例缩放居中，不裁边。",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "图片间距",
                    style = MochiTheme.textStyles.body,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${state.stitchGap} px",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }

            MochiIntensitySlider(
                value = (state.stitchGap.toFloat() / 200f).coerceIn(0f, 1f),
                onValueChange = { value -> viewModel.setStitchGap((value * 200f).roundToInt()) },
                detent = null,
                enabled = !state.stitchRunning,
                modifier = Modifier.fillMaxWidth(),
            )

            MochiSegmentedControl(
                selectedIndex = state.stitchBackgroundIndex,
                onSelect = viewModel::setStitchBackground,
                items = persistentListOf("白底", "黑底", "透明"),
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.stitchRunning,
            )

            if (state.stitchRunning) {
                ProgressRow(
                    progress = 0f,
                    text = state.stitchProgressText.ifBlank { "正在拼接…" },
                    hint = "逐张读取原图并按原像素合成画布",
                    onCancel = viewModel::cancelStitch,
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
                    MochiButton(
                        onClick = viewModel::stitchImages,
                        enabled = count >= 2,
                        modifier = Modifier.weight(1f),
                    ) {
                        MochiLucideIcon(name = "layers", size = 18.dp, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("开始拼接")
                    }
                    if (count > 0) {
                        MochiButton(
                            onClick = viewModel::clearStitchList,
                            style = MochiButtonStyle.Tonal,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("清空列表")
                        }
                    }
                }
            }

            state.stitchResult?.let { part ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MochiListIconTile(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                        size = 34.dp,
                    ) {
                        MochiLucideIcon(name = "check", size = 16.dp, contentDescription = null)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = part.label,
                            style = MochiTheme.textStyles.body,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "${part.width} × ${part.height} px · ${part.fileName}",
                            style = MochiTheme.textStyles.footnote,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    MochiIconButton(onClick = { shareImage(context, part) }) {
                        MochiLucideIcon(name = "share", size = 18.dp, contentDescription = "分享拼接结果")
                    }
                }
            }
        }
    }
}

@Composable
private fun ConvertSection(
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    onPickImage: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MochiTheme.colorScheme
    val image = state.image

    MochiListSection(
        header = "格式转换与体积压缩",
        footer = "PNG / JPG / WebP 无损 / WebP 有损；有损格式可用二分法在不超过目标体积的前提下找最高编码质量。导出文件由像素重新编码，原图的 EXIF 与 GPS 都不会保留。",
    ) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            if (image == null) {
                Text(
                    text = "先在上方「取色与信息」或「切图」页选一张图，再回来转换。",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
                MochiButton(onClick = onPickImage, style = MochiButtonStyle.Tonal, modifier = Modifier.fillMaxWidth()) {
                    Text("选择图片")
                }
                return@Column
            }

            MochiSegmentedControl(
                selectedIndex = ExportFormat.entries.indexOf(state.exportFormat),
                onSelect = { index -> viewModel.setExportFormat(ExportFormat.entries[index]) },
                items = persistentListOf("PNG", "JPG", "WebP 无损", "WebP 有损"),
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.convertRunning,
            )

            if (!state.exportFormat.lossless) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "编码质量",
                        style = MochiTheme.textStyles.body,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${state.exportQuality}",
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                    )
                }
                MochiIntensitySlider(
                    value = ((state.exportQuality - 10).toFloat() / 85f).coerceIn(0f, 1f),
                    onValueChange = { value -> viewModel.setExportQuality(10 + (value * 85f).roundToInt()) },
                    detent = null,
                    enabled = !state.convertRunning && !state.targetSizeEnabled,
                    modifier = Modifier.fillMaxWidth(),
                )

                MochiListRow(
                    title = "按目标体积压缩",
                    subtitle = "用二分法找不超过目标体积的最高质量；无损格式不支持体积压缩。",
                    trailing = {
                        MochiSwitch(
                            checked = state.targetSizeEnabled,
                            onCheckedChange = { checked -> viewModel.setTargetSizeEnabled(checked) },
                            enabled = !state.convertRunning,
                        )
                    },
                )

                if (state.targetSizeEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "目标体积",
                            style = MochiTheme.textStyles.body,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        MochiStepper(
                            value = state.targetSizeMb,
                            onValueChange = viewModel::setTargetSizeMb,
                            range = 1..100,
                            format = { value -> "$value MB" },
                            enabled = !state.convertRunning,
                        )
                    }
                }
            } else {
                Text(
                    text = "无损格式保持每个像素完全一致，不支持按体积压缩。",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }

            if (state.convertRunning) {
                ProgressRow(
                    progress = 0f,
                    text = state.convertProgressText.ifBlank { "正在转换…" },
                    hint = state.exportFormat.label,
                    onCancel = viewModel::cancelConvert,
                )
            } else {
                MochiButton(onClick = viewModel::convertCurrentImage, modifier = Modifier.fillMaxWidth()) {
                    MochiLucideIcon(name = "file-image", size = 18.dp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("转换并保存为 ${state.exportFormat.label}")
                }
            }

            state.convertResult?.let { result ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MochiListIconTile(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                        size = 34.dp,
                    ) {
                        MochiLucideIcon(name = "check", size = 16.dp, contentDescription = null)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = result.part.label,
                            style = MochiTheme.textStyles.body,
                            color = colors.onSurface,
                        )
                        Text(
                            text = "${ImageIo.formatBytes(result.bytes)} · 质量 ${result.qualityUsed} · " +
                                (if (result.reachedTarget) "已达到目标体积" else "最低质量仍超目标"),
                            style = MochiTheme.textStyles.footnote,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    MochiIconButton(onClick = { shareImage(context, result.part) }) {
                        MochiLucideIcon(name = "share", size = 18.dp, contentDescription = "分享转换结果")
                    }
                }
            }
        }
    }
}

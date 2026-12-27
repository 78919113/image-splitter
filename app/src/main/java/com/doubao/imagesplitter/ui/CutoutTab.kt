package com.doubao.imagesplitter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.MattingModel
import com.doubao.imagesplitter.SavedImagePart
import com.doubao.imagesplitter.SplitterUiState
import com.doubao.imagesplitter.SplitterViewModel
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIntensitySlider
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.mochiLightboxSource
import ui.feice.mochi.basic.rememberMochiLightboxState
import ui.feice.mochi.icons.MochiLucideIcon
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

@Composable
fun CutoutTab(
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    onPickImage: () -> Unit,
) {
    val image = state.image

    if (image == null) {
        PickImageCard(
            loading = state.loadingImage,
            title = "选择要抠图的图片",
            subtitle = "两个本地抠图模型可切换，高清 1024 模型边缘更干净，导出带透明通道 PNG",
            onPickImage = onPickImage,
        )
        return
    }

    ImageInfoSection(image = image, onPickAnother = onPickImage)

    // 出结果后结果直接顶上去（棋盘格透明预览），参数留在下面继续调；没结果时先给一眼原图
    val result = state.cutoutResult
    if (result != null) {
        CutoutResultSection(part = result, state = state, viewModel = viewModel)
    } else {
        SourcePreview(image = image, maxHeight = 300.dp, label = "抠图输入")
    }

    CutoutSettingsSection(state = state, viewModel = viewModel)

    MochiListSection(header = "抠图说明") {
        MochiListRow(
            title = "全程本地",
            subtitle = "两个模型都在本机 CPU 跑，图片不上传；isnet 首次使用要解压 170MB 模型。",
        )
        MochiListRow(
            title = "边缘硬度与透明通道",
            subtitle = "0 保留原始软蒙版，发丝更自然；越大边缘越利落。输出带 Alpha 的 PNG。",
        )
    }
}

@Composable
private fun CutoutSettingsSection(state: SplitterUiState, viewModel: SplitterViewModel) {
    val colors = MochiTheme.colorScheme
    val percent = (state.cutoutEdge * 100).roundToInt()

    MochiListSection(
        header = "抠图设置",
        footer = "isnet 模型 170MB，首次使用要先解压；原图超 3200 万像素会等比缩小再推理。",
    ) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            MochiSegmentedControl(
                selectedIndex = state.cutoutModel.ordinal,
                onSelect = { index -> viewModel.setCutoutModel(MattingModel.entries[index]) },
                items = persistentListOf(*MattingModel.entries.map { it.title }.toTypedArray()),
                enabled = !state.cutoutRunning,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "边缘硬度",
                    style = MochiTheme.textStyles.body,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$percent%",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }

            MochiIntensitySlider(
                value = state.cutoutEdge.coerceIn(0f, 1f),
                onValueChange = viewModel::setCutoutEdge,
                detent = null,
                enabled = !state.cutoutRunning,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "蒙版反相",
                    style = MochiTheme.textStyles.body,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                MochiSwitch(
                    colors = primarySwitchColors(),
                    checked = state.cutoutInvert,
                    onCheckedChange = viewModel::setCutoutInvert,
                    enabled = !state.cutoutRunning,
                )
            }

            Hint(text = "主体和背景判反时打开「蒙版反相」再抠一次即可。")

            if (state.cutoutRunning) {
                ProgressRow(
                    progress = state.cutoutProgress,
                    text = state.cutoutProgressText,
                    hint = "本地 AI 正在识别主体轮廓并逐行写 PNG",
                    onCancel = viewModel::cancelCutout,
                )
            } else {
                MochiButton(
                    onClick = viewModel::startCutout,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MochiLucideIcon(name = "wand-sparkles", size = 18.dp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("开始离线抠图")
                }
            }
        }
    }
}

@Composable
private fun CutoutResultSection(
    part: SavedImagePart,
    state: SplitterUiState,
    viewModel: SplitterViewModel,
) {
    val context = LocalContext.current
    val colors = MochiTheme.colorScheme
    val preview = state.cutoutPreview
    val lightbox = rememberMochiLightboxState()

    MochiListSection(
        header = "抠图结果",
        footer = if (state.cutoutSaved) {
            "${part.fileName} · 带透明通道 PNG，已保存到 相册/Pictures/图片分割"
        } else {
            "${part.fileName} · 带透明通道 PNG，还没进相册：不满意可以调参数重抠"
        },
    ) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            if (preview != null) {
                val stagePreview = rememberStageBitmap(preview, 1080)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val aspect = part.width.toFloat() / part.height.toFloat().coerceAtLeast(1f)
                    val maxStageHeight = 320.dp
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
                                .mochiLightboxSource(lightbox, "cutout", 10.dp)
                                .clickable(onClickLabel = "全屏查看抠图结果") { lightbox.open("cutout") },
                        ) {
                            Checkerboard(modifier = Modifier.fillMaxWidth().height(stageHeight))
                            Canvas(modifier = Modifier.fillMaxWidth().height(stageHeight)) {
                                drawImage(
                                    image = stagePreview,
                                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                    filterQuality = FilterQuality.Low,
                                )
                            }
                        }
                    }
                }
            }

            if (preview != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "点图可全屏放大看发丝边缘",
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    MochiChip(
                        label = "全屏看",
                        selected = false,
                        onClick = { lightbox.open("cutout") },
                    )
                }
                SingleImageLightbox(
                    state = lightbox,
                    bitmap = preview,
                    aspect = part.width.toFloat() / part.height.coerceAtLeast(1),
                    caption = part.fileName + " · 透明 PNG",
                )
            }

            Text(
                text = "${part.width} × ${part.height} px" + (state.cutoutNote?.let { " · $it" } ?: ""),
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )

            // 先自己确认，满意再进相册；没保存前不暴露打开/分享（别人也读不到 pending 文件）
            MochiButton(
                onClick = { viewModel.saveCutout() },
                enabled = !state.cutoutSaved,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.cutoutSaved) "已保存到相册" else "保存到相册")
            }

            if (state.cutoutSaved) {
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
                        Text("分享透明 PNG")
                    }
                }
            }
        }
    }
}

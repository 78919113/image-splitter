package com.doubao.imagesplitter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import ui.feice.mochi.basic.MochiLightboxState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import android.widget.Toast
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import android.graphics.RectF
import com.doubao.imagesplitter.DouyinSeamless
import com.doubao.imagesplitter.DouyinTarget
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import ui.feice.mochi.basic.MochiFocusLens
import ui.feice.mochi.basic.rememberMochiFocusLensState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.BatchStatus
import com.doubao.imagesplitter.ExportFormat
import com.doubao.imagesplitter.CutMode
import com.doubao.imagesplitter.CutPlanner
import com.doubao.imagesplitter.CutPreset
import com.doubao.imagesplitter.CutSpec
import com.doubao.imagesplitter.LoadedImage
import com.doubao.imagesplitter.SavedImagePart
import com.doubao.imagesplitter.SplitDirection
import com.doubao.imagesplitter.SplitterUiState
import com.doubao.imagesplitter.SplitterViewModel
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiIntensitySlider
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiStepper
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListIconTile
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.basic.mochiLightboxSource
import ui.feice.mochi.basic.rememberMochiLightboxState
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private data class CutMark(
    val fraction: Float,
    val vertical: Boolean,
    val draggable: Boolean,
    val cutIndex: Int,
    val active: Boolean,
)

private fun buildMarks(spec: CutSpec, width: Int, height: Int, activeCut: Int): List<CutMark> {
    val marks = mutableListOf<CutMark>()
    fun addVertical(pixel: Int, draggable: Boolean, index: Int, active: Boolean) {
        if (width <= 0) return
        marks.add(CutMark(pixel.toFloat() / width, true, draggable, index, active))
    }

    fun addHorizontal(pixel: Int, draggable: Boolean, index: Int, active: Boolean) {
        if (height <= 0) return
        marks.add(CutMark(pixel.toFloat() / height, false, draggable, index, active))
    }

    when (spec.mode) {
        CutMode.HALF -> {
            if (spec.direction == SplitDirection.VERTICAL) {
                addVertical(spec.halfPosition, true, -1, true)
            } else {
                addHorizontal(spec.halfPosition, true, -1, true)
            }
        }

        CutMode.MULTI -> spec.cutLines.forEachIndexed { index, line ->
            if (spec.direction == SplitDirection.VERTICAL) {
                addVertical(line, true, index, index == activeCut)
            } else {
                addHorizontal(line, true, index, index == activeCut)
            }
        }

        CutMode.GRID -> {
            val cols = spec.gridCols.coerceAtLeast(1)
            val rows = spec.gridRows.coerceAtLeast(1)
            for (c in 1 until cols) {
                addVertical((c.toLong() * width / cols).toInt(), false, -1, false)
            }
            for (r in 1 until rows) {
                addHorizontal((r.toLong() * height / rows).toInt(), false, -1, false)
            }
        }

        CutMode.FIXED -> {
            val total = if (spec.direction == SplitDirection.VERTICAL) width else height
            val size = spec.sliceSize.coerceIn(1, total.coerceAtLeast(1))
            val step = (size - spec.overlap).coerceAtLeast(1)
            var start = step
            var guard = 0
            while (start < total && guard < 400) {
                if (spec.direction == SplitDirection.VERTICAL) {
                    addVertical(start, false, -1, false)
                } else {
                    addHorizontal(start, false, -1, false)
                }
                start += step
                guard++
            }
        }
    }
    return marks
}

@Composable
fun CutTab(
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    onPickImage: () -> Unit,
    onPickMultiple: () -> Unit,
) {
    val image = state.image

    // 次要功能默认收起：主流程只有选图 / 预览 / 切法 / 生成 / 结果，
    // 输出规格、宫格发布、批量队列、说明都在下面的「更多设置」里。
    // 放在 early return 之前，每次重组都会调用，remember 顺序才稳定。
    var showMore by rememberSaveable { mutableStateOf(false) }

    if (image == null) {
        PickImageCard(
            loading = state.loadingImage,
            title = "选择要切分的图片",
            subtitle = "原像素无损切分，导出 PNG，不缩放、不重采样",
            onPickImage = onPickImage,
        )
        return
    }

    // 编辑器布局：画布先行，文件信息收进画布卡里，预设收进切分设置卡里，
    // 不再是「当前图片 / 切法预设 / 预览与切线」一长串灰色分组标题。
    val direction = state.cutDirection
    val total = if (direction == SplitDirection.VERTICAL) image.width else image.height
    val seamlessActive = state.douyinSeamless && state.cutMode == CutMode.HALF && direction == SplitDirection.VERTICAL
    val spec = CutSpec(
        mode = state.cutMode,
        direction = direction,
        // 无缝模式按画布正中一切两半，切线跟着显示在正中，避免"滑块在 600、实际在中心"的错觉
        halfPosition = if (seamlessActive) (image.width / 2) else state.halfPosition,
        cutLines = state.cutLines,
        gridRows = state.gridRows,
        gridCols = state.gridCols,
        sliceSize = state.sliceSize,
        overlap = state.overlap,
    )
    val plan = remember(spec, image.width, image.height) {
        runCatching { CutPlanner.planRects(image.width, image.height, spec) }.getOrDefault(emptyList())
    }

    CutPreviewSection(
        image = image,
        onPickAnother = onPickImage,
        spec = spec,
        activeCut = state.activeCut,
        onDragHalf = { fraction ->
            viewModel.setHalfPosition((fraction * total).roundToInt().coerceIn(1, (total - 1).coerceAtLeast(1)))
        },
        onDragCut = { index, fraction ->
            viewModel.moveCutLine(index, (fraction * total).roundToInt())
        },
        keepFraction = if (state.douyinSeamless && state.cutMode == CutMode.HALF && direction == SplitDirection.VERTICAL) {
            remember(image.width, image.height, state.douyinTarget) {
                val rect = DouyinSeamless.cropRect(image.width, image.height, state.douyinTarget)
                RectF(
                    rect.left.toFloat() / image.width,
                    rect.top.toFloat() / image.height,
                    rect.right.toFloat() / image.width,
                    rect.bottom.toFloat() / image.height,
                )
            }
        } else {
            null
        },
        onTapCut = viewModel::selectCutLine,
        onAddCut = { fraction ->
            viewModel.addCutLine((fraction * total).roundToInt().coerceIn(1, (total - 1).coerceAtLeast(1)))
        },
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        onUndo = viewModel::undoCut,
        onRedo = viewModel::redoCut,
    )

    // 切分设置紧跟画布：改切法不用滚到底，预设也收在这张卡里。
    CutModeSection(
        image = image,
        state = state,
        viewModel = viewModel,
        total = total,
        presets = state.presets,
        onApplyPreset = viewModel::applyPreset,
        onSavePreset = viewModel::saveCurrentAsPreset,
        onDeletePreset = viewModel::deletePreset,
    )

    // 主按钮紧跟设置：常驻生成条本来就一直在，卡片里的按钮是第二条路。
    CutActionSection(
        plan = plan,
        mode = state.cutMode,
        rows = state.gridRows,
        cols = state.gridCols,
        direction = direction,
        saving = state.saving,
        progressText = state.cutProgressText,
        specText = if (state.douyinSeamless && state.cutMode == CutMode.HALF && direction == SplitDirection.VERTICAL) {
            state.douyinTarget.summary
        } else {
            viewModel.outputSpec().summary
        },
        seamlessText = if (state.douyinSeamless && state.cutMode == CutMode.HALF && direction == SplitDirection.VERTICAL) {
            "两半各自等于平台展示框（${state.douyinTarget.label}），平台不再补黑底"
        } else {
            null
        },
        onGenerate = viewModel::saveCutResult,
    )

    if (state.savedParts.isNotEmpty()) {
        ResultSection(
            parts = state.savedParts,
            cutSaved = state.cutSaved,
            saving = state.saving,
            sourceName = state.image?.fileName.orEmpty(),
            onSaveAll = { prefix, start, digits, reverse -> viewModel.saveCutResults(prefix, start, digits, reverse) },
            onSavePart = viewModel::saveCutPart,
        )
    }

    // 一个展开区收起所有次要功能：输出规格、宫格发布、批量队列、说明。
    // 默认合上，主流程只有画布、切法、生成、结果四张卡。
    MoreSettingsToggle(expanded = showMore, onToggle = { showMore = !showMore })
    if (showMore) {
        OutputSpecSection(state = state, viewModel = viewModel)

        if (state.savedParts.isNotEmpty() && state.cutMode == CutMode.GRID) {
            GridPublishSection(
                parts = state.savedParts,
                cutSaved = state.cutSaved,
                rows = state.gridRows,
                cols = state.gridCols,
                saving = state.saving,
                onSaveAll = { viewModel.saveCutResults() },
            )
        }

        BatchQueueSection(
            state = state,
            viewModel = viewModel,
            onPickMultiple = onPickMultiple,
        )

        CutNotesSection()
    }
}


/** 「更多设置」展开开关：次要功能默认收起，只留一个按钮，不占一整组。 */
@Composable
private fun MoreSettingsToggle(expanded: Boolean, onToggle: () -> Unit) {
    MochiButton(
        onClick = onToggle,
        style = MochiButtonStyle.Tonal,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(if (expanded) "收起更多设置" else "更多设置")
    }
}

@Composable
internal fun ImageInfoSection(image: LoadedImage, onPickAnother: () -> Unit) {
    val colors = MochiTheme.colorScheme

    MochiListSection(header = "当前图片") {
        Column(
            modifier = Modifier.cardContentCompact(),
            verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ImageThumb(image = image)
                Spacer(modifier = Modifier.width(Ui.GapTight))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = image.fileName,
                        style = MochiTheme.textStyles.navTitle,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ValueText("${image.width} × ${image.height} px")
                }
                MochiChip(label = "换一张", selected = false, onClick = onPickAnother)
            }
        }
    }
}

@Composable
private fun CutPresetRows(
    presets: List<CutPreset>,
    onApply: (CutPreset) -> Unit,
    onSaveCurrent: () -> Unit,
    onDelete: (String) -> Unit,
) {
    // 预设不再单独成组：没有预设时只剩一行「还没有预设 + 存为预设」，
    // 有预设时才出现套用 / 删除两行，都收进切分设置卡里。
    Column(verticalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (presets.isEmpty()) {
                MiniLabel(text = "还没有预设", modifier = Modifier.weight(1f))
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Ui.GapTight),
                ) {
                    presets.forEach { preset ->
                        MochiChip(
                            label = preset.label,
                            selected = false,
                            onClick = { onApply(preset) },
                        )
                    }
                }
            }
            MochiChip(label = "存为预设", selected = false, onClick = onSaveCurrent)
        }
        if (presets.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Ui.GapTight),
            ) {
                presets.forEach { preset ->
                    MochiChip(
                        label = "删除 ${preset.label}",
                        selected = false,
                        onClick = { onDelete(preset.label) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CutModeSection(
    image: LoadedImage,
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    total: Int,
    presets: List<CutPreset>,
    onApplyPreset: (CutPreset) -> Unit,
    onSavePreset: () -> Unit,
    onDeletePreset: (String) -> Unit,
) {
    // 切分设置是一张工具卡，不是设置列表：标题收进卡里，预设行也收在卡底。
    MochiListCard {
        Column(
            modifier = Modifier.cardContentCompact(),
            verticalArrangement = Arrangement.spacedBy(Ui.GapCompact),
        ) {
            Text(
                text = "切分设置",
                style = MochiTheme.textStyles.headlineSmall,
                color = MochiTheme.colorScheme.onSurface,
            )
            MochiSegmentedControl(
                selectedIndex = state.cutMode.ordinal,
                onSelect = { index -> viewModel.setCutMode(CutMode.entries[index]) },
                items = persistentListOf("对半切", "多刀切", "宫格切", "定高切"),
                modifier = Modifier.fillMaxWidth(),
            )

            when (state.cutMode) {
                CutMode.HALF -> HalfSettings(
                    direction = state.cutDirection,
                    total = total,
                    position = state.halfPosition,
                    onChangeDirection = viewModel::setCutDirection,
                    onChange = viewModel::setHalfPosition,
                    onReset = viewModel::resetHalfToCenter,
                    onGestureEnd = viewModel::endCutGesture,
                    seamless = state.douyinSeamless,
                    seamTarget = state.douyinTarget,
                    seamCropText = remember(image.width, image.height, state.douyinTarget) {
                        DouyinSeamless.cropSummary(image.width, image.height, state.douyinTarget)
                    },
                    onSeamless = viewModel::setDouyinSeamless,
                    onSeamTarget = viewModel::setDouyinTarget,
                )

                CutMode.MULTI -> MultiSettings(
                    direction = state.cutDirection,
                    total = total,
                    lines = state.cutLines,
                    activeCut = state.activeCut,
                    onChangeDirection = viewModel::setCutDirection,
                    onSelect = viewModel::selectCutLine,
                    onMove = viewModel::moveCutLine,
                    onAdd = { viewModel.addCutLine() },
                    onRemove = viewModel::removeActiveCutLine,
                    onGestureEnd = viewModel::endCutGesture,
                )

                CutMode.GRID -> GridSettings(
                    rows = state.gridRows,
                    cols = state.gridCols,
                    onRows = viewModel::setGridRows,
                    onCols = viewModel::setGridCols,
                    onNineGrid = viewModel::applyNineGrid,
                )

                CutMode.FIXED -> FixedSettings(
                    direction = state.cutDirection,
                    total = total,
                    sliceSize = state.sliceSize,
                    overlap = state.overlap,
                    segments = remember(state.cutMode, state.sliceSize, state.overlap, image.width, image.height) {
                        runCatching {
                            CutPlanner.planRects(
                                image.width,
                                image.height,
                                CutSpec(
                                    mode = CutMode.FIXED,
                                    direction = state.cutDirection,
                                    sliceSize = state.sliceSize,
                                    overlap = state.overlap,
                                ),
                            ).size
                        }.getOrDefault(0)
                    },
                    onChangeDirection = viewModel::setCutDirection,
                    onSliceSize = viewModel::setSliceSize,
                    onOverlap = viewModel::setOverlap,
                    onGestureEnd = viewModel::endCutGesture,
                )
            }
            CutPresetRows(
                presets = presets,
                onApply = onApplyPreset,
                onSaveCurrent = onSavePreset,
                onDelete = onDeletePreset,
            )
        }
    }
}

@Composable
private fun DirectionControl(
    direction: SplitDirection,
    onChange: (SplitDirection) -> Unit,
) {
    MochiSegmentedControl(
        selectedIndex = if (direction == SplitDirection.VERTICAL) 0 else 1,
        onSelect = { index -> onChange(if (index == 0) SplitDirection.VERTICAL else SplitDirection.HORIZONTAL) },
        items = persistentListOf("左右切", "上下切"),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** 切线位置的进度条：细轨道 + 胶囊拇指，就在切分方式下面，拇指不用够到屏幕另一头。 */
@Composable
private fun CutPositionSlider(
    position: Int,
    total: Int,
    onPositionChange: (Int) -> Unit,
    onPositionChangeFinished: () -> Unit = {},
) {
    val colors = MochiTheme.colorScheme
    val maxPosition = (total - 1).coerceAtLeast(1)
    val fraction = (position.toFloat() / maxPosition.toFloat()).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "切线位置",
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "$position / $total px",
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )
        }
        MochiSlider(
            value = fraction,
            onValueChange = { value ->
                onPositionChange((value * maxPosition).roundToInt().coerceIn(1, maxPosition))
            },
            onValueChangeFinished = onPositionChangeFinished,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PixelPositionField(
    position: Int,
    total: Int,
    onPositionChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember(position) { mutableStateOf(position.toString()) }

    MochiTextField(
        value = text,
        onValueChange = { input ->
            val digits = input.filter { it.isDigit() }.take(6)
            text = digits
            digits.toIntOrNull()?.let { onPositionChange(it.coerceIn(1, (total - 1).coerceAtLeast(1))) }
        },
        modifier = modifier.width(104.dp),
        placeholder = "像素",
        clearButton = false,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = MochiTheme.textStyles.body.copy(textAlign = TextAlign.End),
    )
}

@Composable
private fun HalfSettings(
    direction: SplitDirection,
    total: Int,
    position: Int,
    onChangeDirection: (SplitDirection) -> Unit,
    onChange: (Int) -> Unit,
    onReset: () -> Unit,
    onGestureEnd: () -> Unit,
    seamless: Boolean,
    seamTarget: DouyinTarget,
    seamCropText: String,
    onSeamless: (Boolean) -> Unit,
    onSeamTarget: (DouyinTarget) -> Unit,
) {
    val colors = MochiTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(Ui.GapCompact)) {
        DirectionControl(direction = direction, onChange = onChangeDirection)
        if (!seamless) {
            CutPositionSlider(
                position = position,
                total = total,
                onPositionChange = onChange,
                onPositionChangeFinished = onGestureEnd,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "精确到像素",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                PixelPositionField(position = position, total = total, onPositionChange = onChange)
                Text(
                    text = "/ $total",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.weight(1f))
                MochiChip(label = "回到正中间", selected = false, onClick = onReset)
            }
        }

        Text(
            text = if (seamless) {
                "无缝模式固定按画布正中一切两半（切线位置不参与）；两半尺寸严格一致，平台不再补黑底。"
            } else {
                "切线两侧不重叠、不丢边；总长 $total px，奇数尺寸时其中一块会多 1 像素。"
            },
            style = MochiTheme.textStyles.footnote,
            color = colors.onSurfaceVariant,
        )

        // 抖音图文拼图：平台按固定展示框等比缩小 + 补黑底，两张半图比例不一致时接缝就会露黑带。
        // 这里直接把整图先裁成"两倍目标比例"，一切两半后每半正好等于展示框，平台无处补黑。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "抖音图文无缝",
                    style = MochiTheme.textStyles.body,
                    color = colors.onSurface,
                )
                Text(
                    text = if (seamless) {
                        "整图先居中裁成两倍目标比例，两半尺寸严格一致，滑到接缝不露黑边"
                    } else {
                        "只在左右对半切时可用；打开后会按平台展示框重排各半比例"
                    },
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }
            MochiSwitch(
                colors = primarySwitchColors(),
                checked = seamless,
                onCheckedChange = onSeamless,
                enabled = direction == SplitDirection.VERTICAL,
            )
        }

        if (seamless && direction == SplitDirection.VERTICAL) {
            MochiSegmentedControl(
                selectedIndex = seamTarget.ordinal,
                onSelect = { index -> onSeamTarget(DouyinTarget.entries[index]) },
                items = persistentListOf("每半 3:4 · 1080×1440", "每半 9:16 · 1080×1920"),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = seamCropText,
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MultiSettings(
    direction: SplitDirection,
    total: Int,
    lines: List<Int>,
    activeCut: Int,
    onChangeDirection: (SplitDirection) -> Unit,
    onSelect: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    onGestureEnd: () -> Unit,
) {
    val colors = MochiTheme.colorScheme
    val activeLine = lines.getOrNull(activeCut)

    Column(verticalArrangement = Arrangement.spacedBy(Ui.GapCompact)) {
        DirectionControl(direction = direction, onChange = onChangeDirection)

        if (lines.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                lines.forEachIndexed { index, line ->
                    MochiChip(
                        label = "${index + 1}· $line px",
                        selected = index == activeCut,
                        onClick = { onSelect(index) },
                    )
                }
            }
        }

        if (activeLine != null) {
            CutPositionSlider(
                position = activeLine,
                total = total,
                onPositionChange = { onMove(activeCut, it) },
                onPositionChangeFinished = onGestureEnd,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "第 ${activeCut + 1} 条精确到像素",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                PixelPositionField(
                    position = activeLine,
                    total = total,
                    onPositionChange = { onMove(activeCut, it) },
                )
                Text(
                    text = "/ $total",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        } else {
            Text(
                text = "还没有切线，点「添加切线」或在预览图上点一下即可加线。",
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
            MochiButton(
                onClick = onAdd,
                style = MochiButtonStyle.Tonal,
                modifier = Modifier.weight(1f),
            ) {
                Text("添加切线")
            }
            MochiButton(
                onClick = onRemove,
                style = MochiButtonStyle.Tonal,
                enabled = activeLine != null,
                modifier = Modifier.weight(1f),
            ) {
                Text("删除选中")
            }
        }

        Text(
            text = "最多 8 条；预览图上直接拖动切线也能调位置。",
            style = MochiTheme.textStyles.footnote,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun GridSettings(
    rows: Int,
    cols: Int,
    onRows: (Int) -> Unit,
    onCols: (Int) -> Unit,
    onNineGrid: () -> Unit,
) {
    val colors = MochiTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(Ui.GapCompact)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "行数",
                style = MochiTheme.textStyles.body,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            MochiStepper(value = rows, onValueChange = onRows, range = 1..9)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "列数",
                style = MochiTheme.textStyles.body,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            MochiStepper(value = cols, onValueChange = onCols, range = 1..9)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Ui.GapTight), verticalAlignment = Alignment.CenterVertically) {
            MochiButton(onClick = onNineGrid, style = MochiButtonStyle.Tonal) {
                Text("九宫格 3×3")
            }
            Text(
                text = "当前 ${cols} 列 × ${rows} 行 = ${cols * rows} 块",
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )
        }
        Text(
            text = "按行列等比均分原图像素；除不尽时前几块各多 1 像素，不重叠也不丢边。",
            style = MochiTheme.textStyles.footnote,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun FixedSettings(
    direction: SplitDirection,
    total: Int,
    sliceSize: Int,
    overlap: Int,
    segments: Int,
    onChangeDirection: (SplitDirection) -> Unit,
    onSliceSize: (Int) -> Unit,
    onOverlap: (Int) -> Unit,
    onGestureEnd: () -> Unit,
) {
    val colors = MochiTheme.colorScheme
    val maxOverlap = (sliceSize / 2).coerceAtLeast(0)
    val sizeRange = 64..maxOf(64, total)

    Column(verticalArrangement = Arrangement.spacedBy(Ui.GapCompact)) {
        DirectionControl(direction = direction, onChange = onChangeDirection)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "每段高度",
                style = MochiTheme.textStyles.body,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            MochiStepper(
                value = sliceSize.coerceIn(sizeRange),
                onValueChange = onSliceSize,
                range = sizeRange,
                step = 50,
                format = { value -> "$value px" },
            )
        }

        MochiSlider(
            value = ((sliceSize - sizeRange.first).toFloat() /
                (sizeRange.last - sizeRange.first).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f),
            onValueChange = { value ->
                val span = (sizeRange.last - sizeRange.first).coerceAtLeast(1)
                onSliceSize(sizeRange.first + (value * span).roundToInt())
            },
            onValueChangeFinished = onGestureEnd,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "重叠高度",
                style = MochiTheme.textStyles.body,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "$overlap px",
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )
        }

        MochiSlider(
            value = if (maxOverlap > 0) (overlap.toFloat() / maxOverlap.toFloat()).coerceIn(0f, 1f) else 0f,
            onValueChange = { value -> onOverlap((value * maxOverlap).roundToInt()) },
            onValueChangeFinished = onGestureEnd,
            enabled = maxOverlap > 0,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = "总长 $total px，当前可切 $segments 段；重叠让相邻两张保留公共画面，适合长图连读。",
            style = MochiTheme.textStyles.footnote,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun CutPreviewSection(
    image: LoadedImage,
    onPickAnother: () -> Unit,
    spec: CutSpec,
    activeCut: Int,
    keepFraction: RectF? = null,
    onDragHalf: (Float) -> Unit,
    onDragCut: (Int, Float) -> Unit,
    onTapCut: (Int) -> Unit,
    onAddCut: (Float) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
) {
    val colors = MochiTheme.colorScheme
    val marks = remember(spec, activeCut, image.width, image.height) {
        buildMarks(spec, image.width, image.height, activeCut)
    }
    val blockCount = remember(spec, image.width, image.height) {
        runCatching { CutPlanner.planRects(image.width, image.height, spec).size }.getOrDefault(0)
    }
    // 拖动期间只用这些本地状态，松手才写回 ViewModel：
    // 每帧写 VM 会让整页卡片重组，这正是上一版"拉不动"的根因之一。
    val dragFraction = remember { mutableFloatStateOf(Float.NaN) }
    val dragCut = remember { mutableIntStateOf(-1) }
    val finger = remember { mutableStateOf<Offset?>(null) }
    val hint = if (spec.mode == CutMode.HALF || spec.mode == CutMode.MULTI) {
        "按住切线拖动时会出现 2.2 倍放大镜，细到 3px 的偏差也能对得准；导出仍按原图区域解码，原像素、不缩放、不插值。"
    } else {
        "预览图仅用于定位；导出的每块都按原图区域解码，原像素、不缩放、不插值。"
    }

    // 编辑器工作区：一张卡就是整个画布，没有灰色分组标题挡在前面。
    // 文件信息直接贴在画布下方（文件名 + 尺寸 + 换一张），不再单独占一组。
    MochiSurface(color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = Ui.GapTight, vertical = Ui.GapTight)) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val aspect = image.width.toFloat() / image.height.toFloat().coerceAtLeast(1f)
                // 舞台上限 320dp：竖图在首屏就能整张露出在浮动条之上，切线不用滚下去才看得到；
                // 横图本来就矮，不受影响。
                val maxStageHeight = 320.dp
                val naturalHeight = maxWidth / aspect
                val stageHeight = if (naturalHeight <= maxStageHeight) naturalHeight else maxStageHeight
                val stageWidth = stageHeight * aspect

                // 舞台只画一份"显示够用"的小图：原图长边 2560 每帧采样太贵，滚动/拖动都会掉帧
                val stage = rememberStageBitmap(image.preview, 1080)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(stageHeight + Ui.Gap)
                        .clip(RoundedCornerShape(Ui.StageRadius))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    colors.surfaceContainerHigh.copy(alpha = 0.30f),
                                    colors.surfaceContainerHighest.copy(alpha = 0.18f),
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(stageWidth)
                            .height(stageHeight)
                            .clip(RoundedCornerShape(Ui.StageRadius))
                            .border(
                                width = Ui.Hairline,
                                color = colors.outlineVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(Ui.StageRadius),
                            ),
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(stageHeight)) {
                            drawImage(
                                image = stage,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.Low,
                            )

                            // 抖音无缝：把要裁掉的边压暗，一眼看清会切掉哪里
                            if (keepFraction != null) {
                                val keepLeft = keepFraction.left * size.width
                                val keepTop = keepFraction.top * size.height
                                val keepRight = keepFraction.right * size.width
                                val keepBottom = keepFraction.bottom * size.height
                                val shade = Color.Black.copy(alpha = 0.45f)
                                drawRect(shade, Offset(0f, 0f), Size(size.width, keepTop))
                                drawRect(shade, Offset(0f, keepBottom), Size(size.width, size.height - keepBottom))
                                drawRect(shade, Offset(0f, keepTop), Size(keepLeft, keepBottom - keepTop))
                                drawRect(shade, Offset(keepRight, keepTop), Size(size.width - keepRight, keepBottom - keepTop))
                                drawRect(
                                    color = colors.primary.copy(alpha = 0.9f),
                                    topLeft = Offset(keepLeft, keepTop),
                                    size = Size(keepRight - keepLeft, keepBottom - keepTop),
                                    style = Stroke(width = 1.6.dp.toPx()),
                                )
                            }

                            val liveFraction = dragFraction.floatValue
                            val liveCut = dragCut.intValue
                            marks.forEach { mark ->
                                val vertical = mark.vertical
                                val dragging = liveFraction.isFinite() && when (spec.mode) {
                                    CutMode.HALF -> true
                                    CutMode.MULTI -> mark.cutIndex == liveCut
                                    else -> false
                                }
                                val fraction = if (dragging) liveFraction else mark.fraction
                                val active = mark.active || dragging
                                val inset = 10.dp.toPx()
                                val coreWidth = if (active) 2.dp.toPx() else 1.4.dp.toPx()
                                val coreColor = when {
                                    active -> Color.White
                                    mark.draggable -> Color.White.copy(alpha = 0.9f)
                                    else -> Color.White.copy(alpha = 0.62f)
                                }
                                if (vertical) {
                                    val x = fraction * size.width
                                    // 一层极淡的贴边阴影，避免白线在亮照片上消失
                                    drawLine(
                                        color = Color(0x1F000000),
                                        start = Offset(x, inset),
                                        end = Offset(x, size.height - inset),
                                        strokeWidth = coreWidth + 2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                    drawLine(
                                        color = coreColor,
                                        start = Offset(x, inset),
                                        end = Offset(x, size.height - inset),
                                        strokeWidth = coreWidth,
                                        cap = StrokeCap.Round,
                                    )
                                    if (active) {
                                        drawCutGrip(center = Offset(x, size.height / 2f), vertical = true)
                                    }
                                } else {
                                    val y = fraction * size.height
                                    drawLine(
                                        color = Color(0x1F000000),
                                        start = Offset(inset, y),
                                        end = Offset(size.width - inset, y),
                                        strokeWidth = coreWidth + 2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                    drawLine(
                                        color = coreColor,
                                        start = Offset(inset, y),
                                        end = Offset(size.width - inset, y),
                                        strokeWidth = coreWidth,
                                        cap = StrokeCap.Round,
                                    )
                                    if (active) {
                                        drawCutGrip(center = Offset(size.width / 2f, y), vertical = false)
                                    }
                                }
                            }

                            // 放大镜：一次局部采样，跟着手指走
                            val touch = finger.value
                            if (touch != null) {
                                drawMagnifier(
                                    bitmap = stage,
                                    finger = touch,
                                    zoom = 2.2f,
                                    radius = 44.dp,
                                    ring = Color.White,
                                    tint = colors.primary,
                                )
                            }
                        }

                        if (spec.mode == CutMode.HALF || spec.mode == CutMode.MULTI) {
                            val vertical = spec.direction == SplitDirection.VERTICAL
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(stageHeight)
                                    .pointerInput(spec.mode, spec.direction, marks, activeCut) {
                                        // 关键：只在"按在切线附近"或"沿切线方向滑动"时才接管手势，
                                        // 否则竖直/横向的翻页滑动会被吃掉，页面滚不动 —— 这是上一版最反人类的地方。
                                        val tolerancePx = 30.dp.toPx()
                                        // 12dp 起步、且必须"沿轴位移明显大于跨轴"，长按不动不会弹放大镜
                                        val slopPx = 12.dp.toPx()
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val downFraction = if (vertical) {
                                                down.position.x / size.width
                                            } else {
                                                down.position.y / size.height
                                            }
                                            val nearest = marks
                                                .filter { it.draggable }
                                                .minByOrNull { abs(it.fraction - downFraction) }
                                                ?.takeIf {
                                                    abs(it.fraction - downFraction) *
                                                        (if (vertical) size.width else size.height) <= tolerancePx
                                                }

                                            var moved = false
                                            var grabbed = false
                                            var committed = false
                                            try {
                                            drag(down.id) { change ->
                                                val dx = change.position.x - down.position.x
                                                val dy = change.position.y - down.position.y
                                                if (!grabbed) {
                                                    if (abs(dx) < slopPx && abs(dy) < slopPx) return@drag
                                                    val along = if (vertical) abs(dx) else abs(dy)
                                                    val across = if (vertical) abs(dy) else abs(dx)
                                                    // 横向为主的滑动留给页面滚动
                                                    if (along <= across) return@drag
                                                    // 多刀模式必须按在线上才开始拖，避免随手把某条线拖走
                                                    if (spec.mode == CutMode.MULTI && nearest == null) return@drag
                                                    grabbed = true
                                                }
                                                moved = true
                                                finger.value = change.position
                                                val fraction = (
                                                    if (vertical) change.position.x / size.width
                                                    else change.position.y / size.height
                                                    ).coerceIn(0f, 1f)
                                                // 只改本地状态：Canvas 在绘制阶段读它，只重绘、不重组、不动 ViewModel
                                                dragFraction.floatValue = fraction
                                                if (spec.mode == CutMode.MULTI) {
                                                    dragCut.intValue = nearest?.cutIndex ?: -1
                                                }
                                                change.consume()
                                            }
                                            // 正常松手：先落库再清临时态，避免线先弹回原位再跳到新位置的那一帧闪动
                                            if (moved) {
                                                val landed = dragFraction.floatValue
                                                if (landed.isFinite()) {
                                                    when (spec.mode) {
                                                        CutMode.HALF -> onDragHalf(landed)
                                                        CutMode.MULTI -> {
                                                            val target = dragCut.intValue
                                                            if (target >= 0) onDragCut(target, landed)
                                                        }
                                                        else -> Unit
                                                    }
                                                }
                                                committed = true
                                            }
                                            } finally {
                                                // 不管正常松手还是被列表/翻页手势抢走，镜头都要立刻收回、临时拖动态要清掉：
                                                // 之前"长按之后放大镜一直挂在屏幕上、线还停在半路"就是取消路径没有复位。
                                                finger.value = null
                                                    if (!committed) {
                                                    dragFraction.floatValue = Float.NaN
                                                    dragCut.intValue = -1
                                                } else {
                                                    dragFraction.floatValue = Float.NaN
                                                    dragCut.intValue = -1
                                                }
                                            }

                                            if (!moved) {
                                                // 轻点：多刀模式在空白处加线，其它模式点哪切哪
                                                when {
                                                    spec.mode == CutMode.MULTI && nearest != null ->
                                                        onTapCut(nearest.cutIndex)

                                                    spec.mode == CutMode.MULTI ->
                                                        onAddCut(downFraction.coerceIn(0f, 1f))

                                                    spec.mode == CutMode.HALF ->
                                                        onDragHalf(downFraction.coerceIn(0f, 1f))

                                                    else -> Unit
                                                }
                                            }
                                        }
                                    },
                            )
                        }

                    }
                }
            }

            Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Ui.GapTight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Ui.GapTight),
                ) {
                    HistoryChip(name = "undo", label = "撤销", enabled = canUndo, onClick = onUndo)
                    HistoryChip(name = "redo", label = "重做", enabled = canRedo, onClick = onRedo)
                    Spacer(modifier = Modifier.weight(1f))
                    GlassPill {
                        Text(
                            text = "$blockCount 块",
                            style = MochiTheme.textStyles.subhead,
                            color = colors.primary,
                            maxLines = 1,
                        )
                    }
            }
            // 文件条：文件名 + 尺寸 + 换一张，紧贴画布下方，不再单独成组。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Ui.GapTight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ImageThumb(image = image, size = 36.dp, corner = 10.dp)
                Spacer(modifier = Modifier.width(Ui.GapTight))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = image.fileName,
                        style = MochiTheme.textStyles.navTitle,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ValueText("${image.width} × ${image.height} px")
                }
                MochiChip(label = "换一张", selected = false, onClick = onPickAnother)
            }
            Hint(text = hint)
        }
    }
}

/** 活跃切线中央的抓手：中性白圆点，不抢画面颜色。 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCutGrip(
    center: Offset,
    vertical: Boolean,
) {
    val r = 11.dp.toPx()
    drawCircle(
        color = Color(0x27000000),
        radius = r + 3.dp.toPx(),
        center = Offset(center.x, center.y + 1.5.dp.toPx()),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5.dp.toPx()),
    )
    drawCircle(color = Color.White, radius = r, center = center)
    drawCircle(
        color = Color(0x22000000),
        radius = r,
        center = center,
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
    )
    // 中间三小点，暗示"可以拖动这一条"
    val gap = 4.dp.toPx()
    val dotR = 1.6.dp.toPx()
    repeat(3) { index ->
        val offset = (index - 1) * gap
        val at = if (vertical) Offset(center.x + offset, center.y) else Offset(center.x, center.y + offset)
        drawCircle(color = Color(0x66000000), radius = dotR, center = at)
    }
}

@Composable
private fun HistoryChip(name: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MochiTheme.colorScheme
    // 撤销 / 重做是同一款玻璃药丸（GlassPill）：固定 30dp 高、同一内边距、同一形状，
    // 不传 color 让主题玻璃材质生效。禁用时 GlassPill 本身不再整体降透明度
    // （整颗降到 0.45 后在浅灰页上几乎看不见，截图里撤销那颗就是这么没的），
    // 只把图标和文字颜色变淡，药丸永远看得见、尺寸也永远不变。
    GlassPill(enabled = enabled, onClick = onClick) {
        MochiLucideIcon(
            name = name,
            size = 14.dp,
            tint = if (enabled) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.55f),
        )
        Text(
            text = label,
            style = MochiTheme.textStyles.subhead,
            color = if (enabled) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.55f),
            maxLines = 1,
        )
    }
}

/** 计划摘要 + 主按钮放同一张卡：先确认"会切出几块"，紧接着就能点生成，不用来回滚。 */
@Composable
private fun CutActionSection(
    plan: List<Pair<android.graphics.Rect, String>>,
    mode: CutMode,
    rows: Int,
    cols: Int,
    direction: SplitDirection,
    saving: Boolean,
    progressText: String,
    specText: String,
    seamlessText: String? = null,
    onGenerate: () -> Unit,
) {
    val colors = MochiTheme.colorScheme
    val planCount = if (seamlessText != null) 2 else plan.size
    val summary = seamlessText ?: planSummary(plan, mode, rows, cols, direction)

    MochiListCard {
        Column(
            modifier = Modifier.cardContentCompact(),
            verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "本次计划",
                    style = MochiTheme.textStyles.body,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                AccentValue(text = "$planCount 块")
            }
            ParamRow(label = "切分结果", value = summary)
            ParamRow(label = "输出规格", value = specText)

            MochiButton(
                onClick = onGenerate,
                enabled = !saving && planCount > 0,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (saving) {
                    MochiProgressRing(
                        progress = null,
                        color = colors.onPrimary,
                        size = 20.dp,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("正在导出…")
                } else {
                    MochiLucideIcon(name = "scissors", size = 18.dp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("生成 $planCount 块（先不保存）")
                }
            }

            if (progressText.isNotBlank()) {
                Text(
                    text = progressText,
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

private fun planSummary(
    plan: List<Pair<android.graphics.Rect, String>>,
    mode: CutMode,
    rows: Int,
    cols: Int,
    direction: SplitDirection,
): String {
    if (plan.isEmpty()) return "当前设置切不出有效块，检查切线位置或段高"
    val verticalAxis = direction == SplitDirection.VERTICAL || mode == CutMode.GRID
    return when (mode) {
        CutMode.GRID -> {
            val widths = plan.map { it.first.width() }.distinct()
            val heights = plan.map { it.first.height() }.distinct()
            "共 ${plan.size} 块（$cols 列 × $rows 行），列宽 ${widths.joinToString("/")} px，行高 ${heights.joinToString("/")} px"
        }

        else -> CutPlanner.summaryOf(plan, verticalAxis)
    }
}


@Composable
private fun OutputSpecSection(state: SplitterUiState, viewModel: SplitterViewModel) {
    val colors = MochiTheme.colorScheme

    // 收在「更多设置」里：没有灰色分组标题，标题收进卡里。
    MochiListSection {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.CardPadH, vertical = Ui.GapTight)) {
            Text(
                text = "输出规格",
                style = MochiTheme.textStyles.headlineSmall,
                color = colors.onSurface,
            )
        }
        MochiListRow(
            title = "限制长边",
            subtitle = if (state.specMaxEdgeEnabled) "超过就等比缩小，保持原图比例" else "关闭时保持原像素，不做任何缩放",
            trailing = {
                MochiSwitch(
                    colors = primarySwitchColors(),
                    checked = state.specMaxEdgeEnabled,
                    onCheckedChange = viewModel::setSpecMaxEdgeEnabled,
                )
            },
        )
        if (state.specMaxEdgeEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Ui.CardPadH, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniLabel(text = "最长边上限")
                Spacer(modifier = Modifier.weight(1f))
                MochiStepper(
                    value = state.specMaxEdge,
                    onValueChange = viewModel::setSpecMaxEdge,
                    range = 256..12000,
                    step = 128,
                    format = { "$it px" },
                )
            }
        }

        MochiListRow(
            title = "限制体积",
            subtitle = if (state.specMaxBytesEnabled) {
                "有损格式会自动压质量，优先保住画质"
            } else {
                "关闭时不限体积"
            },
            trailing = {
                MochiSwitch(
                    colors = primarySwitchColors(),
                    checked = state.specMaxBytesEnabled,
                    onCheckedChange = viewModel::setSpecMaxBytesEnabled,
                )
            },
        )
        if (state.specMaxBytesEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Ui.CardPadH, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniLabel(text = "体积上限")
                Spacer(modifier = Modifier.weight(1f))
                MochiStepper(
                    value = state.specMaxMb,
                    onValueChange = viewModel::setSpecMaxMb,
                    range = 1..50,
                    format = { "$it MB" },
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.CardPadH, vertical = Ui.GapTight)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("输出格式", style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
                MochiSegmentedControl(
                    selectedIndex = when (state.specFormat) {
                        ExportFormat.PNG -> 0
                        ExportFormat.JPG -> 1
                        ExportFormat.WEBP_LOSSLESS -> 2
                        ExportFormat.WEBP_LOSSY -> 3
                    },
                    onSelect = { index ->
                        viewModel.setSpecFormat(
                            when (index) {
                                0 -> ExportFormat.PNG
                                1 -> ExportFormat.JPG
                                2 -> ExportFormat.WEBP_LOSSLESS
                                else -> ExportFormat.WEBP_LOSSY
                            },
                        )
                    },
                    items = persistentListOf("PNG", "JPG", "WebP 无损", "WebP 有损"),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        MochiListRow(
            title = "四周留白（宫格发布）",
            subtitle = if (state.specPadEnabled) "每块加 ${state.specPadPercent}% 白边，发到社交平台九宫格更整齐" else "关闭时紧贴切分线，不留边",
            trailing = {
                MochiSwitch(
                    colors = primarySwitchColors(),
                    checked = state.specPadEnabled,
                    onCheckedChange = viewModel::setSpecPadEnabled,
                )
            },
        )
        if (state.specPadEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Ui.CardPadH, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniLabel(text = "留白比例")
                Spacer(modifier = Modifier.weight(1f))
                MochiStepper(
                    value = state.specPadPercent,
                    onValueChange = viewModel::setSpecPadPercent,
                    range = 1..12,
                    format = { "$it%" },
                )
            }
        }

        // 分镜稿 / 条漫 / 扫描件自带的黑边白边，切完按块各自裁掉，不发脏边出去
        MochiListRow(
            title = "自动裁掉纯色边",
            subtitle = if (state.specTrimEdges) {
                "每块从四边往里扫，整行整列都是同一种底色就裁掉；只裁像素，不重采样"
            } else {
                "关闭时原样保留切出来的每一块"
            },
            trailing = {
                MochiSwitch(
                    colors = primarySwitchColors(),
                    checked = state.specTrimEdges,
                    onCheckedChange = viewModel::setSpecTrimEdges,
                )
            },
        )
    }
}

@Composable
private fun GridPublishSection(
    parts: List<SavedImagePart>,
    cutSaved: Boolean,
    rows: Int,
    cols: Int,
    saving: Boolean,
    onSaveAll: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MochiTheme.colorScheme
    val order = remember(parts.size, cols) {
        mutableStateListOf<Int>().apply { addAll(parts.indices) }
    }
    var picked by remember(parts.size) { mutableStateOf<Int?>(null) }

    // 收在「更多设置」里：没有灰色分组标题，标题和说明都收进卡里。
    MochiListSection {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.CardPadH, vertical = Ui.CardPadV)) {
            Column(verticalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
                Text(
                    text = "宫格发布向导",
                    style = MochiTheme.textStyles.headlineSmall,
                    color = colors.onSurface,
                )
                for (r in 0 until rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Ui.GapTight),
                    ) {
                        for (c in 0 until cols) {
                            val slot = r * cols + c
                            val partIndex = order.getOrNull(slot)
                            val exists = partIndex != null
                            val isPicked = exists && picked == slot
                            val shape = RoundedCornerShape(10.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(shape)
                                    .background(colors.surfaceContainerHigh)
                                    .then(
                                        if (isPicked) {
                                            Modifier.border(2.dp, colors.primary, shape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable(enabled = exists && cutSaved) {
                                        val current = picked
                                        when {
                                            current == null -> picked = slot
                                            current == slot -> picked = null
                                            else -> {
                                                val a = order.getOrNull(current)
                                                val b = order.getOrNull(slot)
                                                if (a != null && b != null) {
                                                    order[current] = b
                                                    order[slot] = a
                                                }
                                                picked = null
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (exists) {
                                    PartThumb(
                                        part = parts[partIndex],
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    MochiLucideIcon(
                                        name = "image",
                                        size = 16.dp,
                                        tint = colors.onSurfaceVariant.copy(alpha = 0.4f),
                                        contentDescription = null,
                                    )
                                }
                                if (exists) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(4.dp)
                                            .size(16.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(
                                                if (isPicked) colors.primary else colors.scrim.copy(alpha = 0.55f)
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${slot + 1}",
                                            style = MochiTheme.textStyles.footnote,
                                            color = colors.onPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Hint(
                    text = if (cutSaved) {
                        "点一张、再点另一张，两张就互换位置；分享时按格子从左到右、从上到下的顺序排。"
                    } else {
                        "先保存到相册，再按这个顺序一次性分享出去。"
                    },
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.CardPadH, vertical = Ui.GapTight)) {
            if (cutSaved) {
                val ordered = order.mapNotNull { parts.getOrNull(it) }
                MochiButton(
                    onClick = { shareImages(context, ordered) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    MochiLucideIcon(name = "share", size = 18.dp, contentDescription = null)
                    Spacer(Modifier.width(Ui.GapTight))
                    Text("按此顺序分享 ${ordered.size} 张")
                }
            } else {
                MochiButton(
                    onClick = onSaveAll,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (saving) "正在保存…" else "保存全部 ${parts.size} 张，再做向导分享")
                }
            }
        }
    }
}

@Composable
private fun BatchQueueSection(
    state: SplitterUiState,
    viewModel: SplitterViewModel,
    onPickMultiple: () -> Unit,
) {
    val colors = MochiTheme.colorScheme
    val pending = state.batchItems.count { it.status == BatchStatus.PENDING || it.status == BatchStatus.FAILED }
    val doneParts = state.batchItems.filter { it.status == BatchStatus.DONE }.sumOf { it.parts.size }

    // 收在「更多设置」里：没有灰色分组标题，标题收进卡里。
    MochiListSection {
        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.CardPadH, vertical = Ui.GapTight)) {
            Column(verticalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
                Text(
                    text = "批量队列",
                    style = MochiTheme.textStyles.headlineSmall,
                    color = colors.onSurface,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochiButton(
                        onClick = onPickMultiple,
                        style = MochiButtonStyle.Tonal,
                        modifier = Modifier.weight(1f),
                    ) {
                        MochiLucideIcon(name = "image-plus", size = 18.dp, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("添加图片")
                    }
                    if (state.batchItems.isNotEmpty()) {
                        MochiButton(
                            onClick = viewModel::clearBatchQueue,
                            style = MochiButtonStyle.Tonal,
                            enabled = !state.batchRunning,
                        ) {
                            Text("清空")
                        }
                    }
                }
            }
        }

        state.batchItems.forEachIndexed { index, item ->
            MochiListRow(
                title = item.fileName,
                subtitle = if (item.width > 0) {
                    "${item.width} × ${item.height} px · ${item.status.label}" + if (item.note.isNotBlank()) " · ${item.note}" else ""
                } else {
                    item.status.label + if (item.note.isNotBlank()) " · ${item.note}" else ""
                },
                leading = {
                    MochiListIconTile(
                        containerColor = when (item.status) {
                            BatchStatus.DONE, BatchStatus.SAVED -> colors.primaryContainer
                            BatchStatus.FAILED -> colors.errorContainer
                            else -> colors.surfaceContainerHigh
                        },
                        contentColor = when (item.status) {
                            BatchStatus.DONE, BatchStatus.SAVED -> colors.onPrimaryContainer
                            BatchStatus.FAILED -> colors.onErrorContainer
                            else -> colors.onSurfaceVariant
                        },
                    ) {
                        MochiLucideIcon(
                            name = when (item.status) {
                                BatchStatus.DONE, BatchStatus.SAVED -> "check"
                                BatchStatus.FAILED -> "circle-alert"
                                BatchStatus.RUNNING -> "loader"
                                else -> "clock"
                            },
                            size = 18.dp,
                            contentDescription = null,
                        )
                    }
                },
                trailing = if (!state.batchRunning) {
                    {
                        MochiIconButton(onClick = { viewModel.removeBatchAt(index) }, style = MochiButtonStyle.Tonal) {
                            MochiLucideIcon(name = "x", size = 16.dp, contentDescription = "移出队列")
                        }
                    }
                } else {
                    null
                },
            )
        }

        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = Ui.CardPadH, vertical = Ui.CardPadV)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.batchRunning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MochiProgressRing(progress = null, color = colors.primary, size = 18.dp, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = state.batchProgressText.ifBlank { "正在批量切图…" },
                            style = MochiTheme.textStyles.footnote,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        MochiChip(label = "取消", selected = false, onClick = viewModel::cancelBatch)
                    }
                } else {
                    MochiButton(
                        onClick = viewModel::startBatch,
                        enabled = pending > 0,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        MochiLucideIcon(name = "layers", size = 18.dp, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (pending > 0) "开始批量切图（$pending 张待处理）" else "没有待处理的图片")
                    }
                }

                if (doneParts > 0 && !state.batchSavedAll) {
                    MochiButton(
                        onClick = viewModel::saveBatchResults,
                        style = MochiButtonStyle.Tonal,
                        enabled = !state.batchRunning,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("保存全部到相册（$doneParts 张）")
                    }
                }
                if (state.batchSavedAll) {
                    Text(
                        text = "已全部保存到 相册/Pictures/图片分割",
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                    )
                }
                Hint(text = "队列里每张图都按当前切法 + 输出规格处理；成果先留在应用内，点「保存全部到相册」才写进 相册/Pictures/图片分割。单次最多 30 张。")
            }
        }
    }
}

@Composable
private fun ResultSection(
    parts: List<SavedImagePart>,
    cutSaved: Boolean,
    saving: Boolean,
    sourceName: String,
    onSaveAll: (prefix: String?, start: Int, digits: Int, reverse: Boolean) -> Unit,
    onSavePart: (SavedImagePart) -> Unit,
) {
    val context = LocalContext.current
    val lightbox = rememberMochiLightboxState()
    val colors = MochiTheme.colorScheme
    val scope = rememberCoroutineScope()
    val fallbackBase = remember(sourceName) { defaultExportBase(sourceName) }
    var prefix by rememberSaveable(sourceName) { mutableStateOf(fallbackBase) }
    var startNo by rememberSaveable { mutableIntStateOf(1) }
    var digits by rememberSaveable { mutableIntStateOf(2) }
    var reverseNo by rememberSaveable { mutableStateOf(false) }
    var zipping by remember { mutableStateOf(false) }
    val shownBase = prefix.ifBlank { fallbackBase }

    // 结果是主流程的一部分：没有灰色分组标题，标题和说明都收进卡里。
    MochiListSection {
        Column(
            modifier = Modifier.cardContentCompact(),
            verticalArrangement = Arrangement.spacedBy(Ui.GapCompact),
        ) {
            Text(
                text = "切分结果",
                style = MochiTheme.textStyles.headlineSmall,
                color = colors.onSurface,
            )
            if (!cutSaved) {
                // 命名规则：落盘前定好，导出的一批就是「前缀_01、前缀_02…」整整齐齐
                Column(verticalArrangement = Arrangement.spacedBy(Ui.GapTight)) {
                    Text(
                        text = "文件名",
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                    )
                    MochiTextField(
                        value = prefix,
                        onValueChange = { prefix = it.take(40) },
                        placeholder = fallbackBase,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Ui.GapTight),
                    ) {
                        Text(
                            text = "起始序号",
                            style = MochiTheme.textStyles.footnote,
                            color = colors.onSurfaceVariant,
                        )
                        MochiStepper(
                            value = startNo,
                            onValueChange = { startNo = it },
                            range = 1..999,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "位数",
                            style = MochiTheme.textStyles.footnote,
                            color = colors.onSurfaceVariant,
                        )
                        MochiStepper(
                            value = digits,
                            onValueChange = { digits = it },
                            range = 1..4,
                        )
                    }
                    // 倒序编号：跟上面的序号同一排风格，不另起一张列表卡
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "倒序编号",
                                style = MochiTheme.textStyles.body,
                                color = colors.onSurface,
                            )
                            Text(
                                text = if (reverseNo) "最后一块拿 $startNo 号，第一块拿最大号" else "按切块顺序从 $startNo 号往上排",
                                style = MochiTheme.textStyles.footnote,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        MochiSwitch(
                            colors = primarySwitchColors(),
                            checked = reverseNo,
                            onCheckedChange = { reverseNo = it },
                        )
                    }
                    Text(
                        text = "预览：" + partFileName(shownBase, 0, startNo, digits, parts.size, reverseNo) +
                            " … " + partFileName(shownBase, parts.size - 1, startNo, digits, parts.size, reverseNo),
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                    )
                }

                PrimaryCta(
                    text = if (saving) "正在保存…" else "保存全部 ${parts.size} 张（按上面的命名）",
                    enabled = !saving && !zipping,
                    onClick = { onSaveAll(prefix.ifBlank { fallbackBase }, startNo, digits, reverseNo) },
                )
                if (parts.size > 1) {
                    SecondaryCta(
                        text = if (zipping) "正在打包…" else "打包成 ZIP 分享（不进相册）",
                        enabled = !saving && !zipping,
                        onClick = {
                            zipping = true
                            scope.launch {
                                val file = runCatching {
                                    buildPartsZip(context, parts, shownBase, startNo, digits, reverseNo)
                                }.getOrNull()
                                zipping = false
                                if (file == null) {
                                    Toast.makeText(context, "打包失败，请重试", Toast.LENGTH_SHORT).show()
                                } else {
                                    shareArchive(context, file)
                                }
                            }
                        },
                    )
                }
            }

            parts.chunked(2).forEach { rowParts ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Ui.Gap),
                ) {
                    rowParts.forEach { part ->
                        PartResultTile(
                            modifier = Modifier.weight(1f),
                            part = part,
                            saved = cutSaved,
                            lightbox = lightbox,
                            onSave = { onSavePart(part) },
                            onOpen = { openImage(context, part) },
                            onShare = { shareImage(context, part) },
                        )
                    }
                    if (rowParts.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            Hint(
                text = if (cutSaved) {
                    "已写进 相册/Pictures/图片分割；点缩略图可全屏看细节，双指 / 双击继续放大，下拉缩回。"
                } else {
                    "成果先留在应用内，满意再保存；点缩略图能全屏逐块检查。"
                },
            )
        }
    }

    PartsLightbox(state = lightbox, parts = parts)
}

@Composable
private fun PartResultTile(
    modifier: Modifier,
    part: SavedImagePart,
    saved: Boolean,
    lightbox: MochiLightboxState,
    onSave: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
) {
    val colors = MochiTheme.colorScheme
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(Ui.RadiusThumb))
                .mochiLightboxSource(lightbox, part.fileName, Ui.RadiusThumb)
                .clickable(onClickLabel = "查看${part.label}大图") { lightbox.open(part.fileName) },
        ) {
            PartThumb(part = part, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.scrim.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                MochiLucideIcon(
                    name = "maximize",
                    size = 13.dp,
                    tint = colors.onPrimary,
                    contentDescription = null,
                )
            }
        }

        Text(
            text = part.label,
            style = MochiTheme.textStyles.subhead,
            color = colors.onSurface,
            maxLines = 1,
        )
        Text(
            text = "${part.width} × ${part.height} px",
            style = MochiTheme.textStyles.footnote,
            color = colors.onSurfaceVariant,
            maxLines = 1,
        )

        if (saved) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MochiIconButton(onClick = onOpen, style = MochiButtonStyle.Tonal) {
                    MochiLucideIcon(name = "image", size = 17.dp, contentDescription = "打开${part.label}")
                }
                MochiIconButton(onClick = onShare, style = MochiButtonStyle.Tonal) {
                    MochiLucideIcon(name = "share", size = 17.dp, contentDescription = "分享${part.label}")
                }
            }
        } else {
            MochiChip(label = "保存这张", selected = false, onClick = onSave)
        }
    }
}

@Composable
private fun CutNotesSection() {
    // 收在「更多设置」最底下：没有灰色分组标题，只留两行说明。
    MochiListSection {
        MochiListRow(
            title = "原像素区域解码",
            subtitle = "每块用 BitmapRegionDecoder 只解需要的区域；宽高严格等于目标像素，不丢边、不重叠。",
        )
        MochiListRow(
            title = "忽略 DPI 缩放",
            subtitle = "解码统一 inScaled=false，高 DPI 图不会被系统偷偷缩小；JPG 一律转存 PNG。",
        )
    }
}

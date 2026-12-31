package com.doubao.imagesplitter.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.CutMode
import com.doubao.imagesplitter.CutPlanner
import com.doubao.imagesplitter.CutSpec
import com.doubao.imagesplitter.SplitDirection
import com.doubao.imagesplitter.SplitterViewModel
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme

internal const val TAB_CUT = 0
internal const val TAB_SUPER_RES = 1
internal const val TAB_CUTOUT = 2
internal const val TAB_STITCH = 3
internal const val TAB_INSPECT = 4

private val TAB_HEADLINES = persistentListOf("图片分割", "AI 超分", "AI 抠图", "拼接与格式", "取色与信息")
private val TAB_SUBTITLES = persistentListOf(
    "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高",
    "三个本地 ONNX 模型 · 全程离线",
    "本地 isnet / u2netp · 导出透明 PNG",
    "多图拼接 · 网格模板 · 格式转换",
    "原图取色 · 主色色板 · EXIF 体检",
)

/**
 * 底栏比库默认（64dp 高、每格 92dp）收窄，但不再贴满整屏：5 个页签 × 68dp + 库自身的 8dp 内边距
 * ≈ 348dp，在 400dp+ 的屏上左右各留 ~26dp 屏边距，才能看出是独立胶囊（贴边时玻璃阴影贴着屏幕边缘，最显"不协调"）。
 * 高度 60dp：图标 22dp + 标签一行，刚好不挤。
 */
private val TAB_BAR_BEHAVIOR = MochiTabBarDefaults.behavior(height = 62.dp, itemWidth = 68.dp)

/**
 * 两条浮在内容上方的操作条（后台任务浮标、切图常驻生成条）共用同一个胶囊形状，
 * 和液态玻璃底栏同一圆角家族；改一处，两条一起变，不会再各写一个 50。
 * 注意：玻璃质感本身来自 MochiTabBar 的 backdrop 参数，库里没有现成的玻璃 MochiSurface，
 * 这两条仍用 surfaceContainerHigh 纯色，只在形状、边距、内边距上和底栏对齐。
 */
private val FLOATING_BAR_SHAPE = RoundedCornerShape(50)

/** 液态玻璃底栏的 5 个页签，图标名都来自 mochi-icons 的 lucide 索引。 */
private val TAB_ITEMS = persistentListOf(
    MochiTabItem(
        label = "切图",
        icon = { tint ->
            MochiLucideIcon(name = "scissors", tint = tint, size = 22.dp, contentDescription = null)
        },
    ),
    MochiTabItem(
        label = "超分",
        icon = { tint ->
            MochiLucideIcon(name = "sparkles", tint = tint, size = 22.dp, contentDescription = null)
        },
    ),
    MochiTabItem(
        label = "抠图",
        icon = { tint ->
            MochiLucideIcon(name = "wand-sparkles", tint = tint, size = 22.dp, contentDescription = null)
        },
    ),
    MochiTabItem(
        label = "拼接",
        icon = { tint ->
            MochiLucideIcon(name = "layers", tint = tint, size = 22.dp, contentDescription = null)
        },
    ),
    MochiTabItem(
        label = "取色",
        icon = { tint ->
            MochiLucideIcon(name = "pipette", tint = tint, size = 22.dp, contentDescription = null)
        },
    ),
)

@Composable
fun SplitterScreen(
    viewModel: SplitterViewModel,
    onPickImage: () -> Unit,
    onPickMultiple: () -> Unit,
    onPickBatch: () -> Unit = onPickMultiple,
    themeSettings: AppThemeSettings,
    onThemeChange: (AppThemeSettings) -> Unit,
    onResetTheme: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val toastState = rememberMochiToastState()

    var selectedTab by rememberSaveable { mutableIntStateOf(TAB_CUT) }
    // 首页大卡片：首次进应用先看首页，点卡才进功能页；切到功能页后 showHome=false。
    var showHome by rememberSaveable { mutableStateOf(true) }
    var showThemeSettings by rememberSaveable { mutableStateOf(false) }
    var showAbout by rememberSaveable { mutableStateOf(false) }

    val requestedTab by viewModel.requestedTab.collectAsState()
    LaunchedEffect(requestedTab) {
        requestedTab?.let { tab ->
            // 分享进来的图要直达功能页，不能停在首页。
            if (tab in 0..4) selectedTab = tab
            showHome = false
            viewModel.consumeRequestedTab()
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            toastState.show(it)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(state.error) {
        state.error?.let {
            toastState.show(it)
            viewModel.clearError()
        }
    }

    if (showAbout) {
        AboutScreen(onBack = { showAbout = false })
        return
    }

    if (showThemeSettings) {
        BackHandler(onBack = { showThemeSettings = false })
        ThemeSettingsScreen(
            settings = themeSettings,
            onSettingsChange = onThemeChange,
            onReset = onResetTheme,
            onBack = { showThemeSettings = false },
        )
        return
    }

    // 功能页里按系统返回键回首页（BackHandler 已在同文件给主题设置页用过）。
    if (!showHome) {
        BackHandler(onBack = { showHome = true })
    }

    // 液态玻璃需要背景来源：页面内容作为底栏的取景源，没有来源时底栏只会画成纯色。
    val backdrop = rememberMochiBackdrop(MochiTheme.colorScheme.background)
    // 首页和功能页各用各的滚动位置，来回切不会互相带走滚动条。
    val scrollState = remember(selectedTab, showHome) { ScrollState(0) }

    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalMochiBackdrop provides backdrop) {
            MochiLargeTitleScaffold(
                title = if (showHome) "图片工具箱" else TAB_HEADLINES[selectedTab],
                subtitle = if (showHome) "本地离线修图 · 点一张卡开始" else TAB_SUBTITLES[selectedTab],
                scrollState = scrollState,
                // 回首页的路：左上角返回箭头，和关于页/主题设置页同一个插槽同一写法。
                navigationIcon = if (showHome) null else {
                    {
                        HeaderIconButton(
                            onClick = { showHome = true },
                            name = "chevron-left",
                            description = "返回首页",
                        )
                    }
                },
                actions = {
                    if (showHome) {
                        // 首页不放「选择图片」：点了选图也看不到图，只会让人困惑；只留主题和关于。
                        HeaderActionGroup {
                            HeaderGroupItem(
                                onClick = { showThemeSettings = true },
                                name = "palette",
                                description = "主题设置",
                            )
                            HeaderGroupItem(
                                onClick = { showAbout = true },
                                name = "info",
                                description = "关于",
                            )
                        }
                    } else {
                        HeaderActionGroup {
                            HeaderGroupItem(
                                onClick = { showThemeSettings = true },
                                name = "palette",
                                description = "主题设置",
                            )
                            HeaderGroupItem(
                                onClick = { showAbout = true },
                                name = "info",
                                description = "关于",
                            )
                        }
                        HeaderIconButton(
                            onClick = onPickImage,
                            name = "image-plus",
                            description = "选择图片",
                            primary = true,
                        )
                    }
                },
                modifier = Modifier.mochiBackdropSource(backdrop),
            ) {
                if (showHome) {
                    HomeTab(onSelectTab = { tab ->
                        selectedTab = tab
                        showHome = false
                    })
                } else {
                    when (selectedTab) {
                        TAB_CUT -> CutTab(
                            state = state,
                            viewModel = viewModel,
                            onPickImage = onPickImage,
                            onPickMultiple = onPickBatch,
                        )
                        TAB_SUPER_RES -> SuperResTab(state = state, viewModel = viewModel, onPickImage = onPickImage)
                        TAB_CUTOUT -> CutoutTab(state = state, viewModel = viewModel, onPickImage = onPickImage)
                        TAB_STITCH -> StitchFormatTab(
                            state = state,
                            viewModel = viewModel,
                            onPickImage = onPickImage,
                            onPickMultiple = onPickMultiple,
                        )
                        else -> InspectTab(state = state, viewModel = viewModel, onPickImage = onPickImage)
                    }
                }

                // 底栏浮在内容上方，留一段空白让最后一组卡片能滚出玻璃栏外。
                // 切图页底栏上方还有一条常驻的「生成 N 块」操作条（高约 64dp：按钮 48dp + 上下各 8dp 内边距，
                // 与底栏间隔 24dp——之前只留 12dp，操作条贴着底栏，看着像坐到 dock 上了），
                // 底栏 62dp + 间隔 24dp + 操作条 64dp = 150dp；留 194dp，余量 44dp，
                // 生成按钮和结果缩略图永远不会被底栏盖住，也不多留一截死空白。
                Spacer(modifier = Modifier.height(TAB_BAR_BEHAVIOR.height + 132.dp))
            }
        }

        // 长任务常跑几十秒：切到别的页签时给一条浮标，避免以为卡死了却找不到进度
        val runningTask: Triple<Int, String, String>? = when {
            state.saving -> Triple(TAB_CUT, "切图导出中", state.cutProgressText)
            state.srRunning -> Triple(TAB_SUPER_RES, "超分进行中", state.srProgressText)
            state.cutoutRunning -> Triple(TAB_CUTOUT, "抠图进行中", state.cutoutProgressText)
            state.stitchRunning -> Triple(TAB_STITCH, "拼接进行中", state.stitchProgressText)
            state.convertRunning -> Triple(TAB_STITCH, "转换进行中", state.convertProgressText)
            else -> null
        }
        runningTask?.takeIf { it.first != selectedTab || showHome }?.let { (tab, label, text) ->
            MochiSurface(
                onClick = {
                    selectedTab = tab
                    showHome = false
                },
                shape = FLOATING_BAR_SHAPE,
                color = MochiTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Ui.CardPadH)
                    .padding(bottom = TAB_BAR_BEHAVIOR.height + 24.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = Ui.CardPadH, vertical = Ui.GapTight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MochiProgressRing(
                        progress = null,
                        color = MochiTheme.colorScheme.primary,
                        size = 16.dp,
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = "$label · ${text.ifBlank { "处理中" }}",
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 顺手改动：切图页的主按钮常驻在底栏上方，不用滚页面找。
        // 首页上不显示这条（selectedTab 默认就是 TAB_CUT，不加 showHome 判断它会飘在首页上）。
        // 计划块数跟 CutTab 里同一套算法算，按钮点下去就是 saveCutResult()。
        if (!showHome && selectedTab == TAB_CUT) {
            val image = state.image
            if (image != null) {
            val seamlessActive = state.douyinSeamless && state.cutMode == CutMode.HALF &&
                state.cutDirection == SplitDirection.VERTICAL
            val planCount = if (seamlessActive) {
                2
            } else {
                val spec = CutSpec(
                    mode = state.cutMode,
                    direction = state.cutDirection,
                    halfPosition = state.halfPosition,
                    cutLines = state.cutLines,
                    gridRows = state.gridRows,
                    gridCols = state.gridCols,
                    sliceSize = state.sliceSize,
                    overlap = state.overlap,
                )
                runCatching { CutPlanner.planRects(image.width, image.height, spec) }
                    .getOrDefault(emptyList()).size
            }
            MochiSurface(
                shape = FLOATING_BAR_SHAPE,
                color = MochiTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Ui.CardPadH)
                    .padding(bottom = TAB_BAR_BEHAVIOR.height + 24.dp)
                    .fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = Ui.CardPadH, vertical = Ui.GapTight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (planCount > 0) "本次计划切 $planCount 块" else "当前设置切不出有效块",
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    MochiButton(
                        onClick = viewModel::saveCutResult,
                        enabled = !state.saving && planCount > 0,
                    ) {
                        if (state.saving) {
                            MochiProgressRing(
                                progress = null,
                                color = MochiTheme.colorScheme.onPrimary,
                                size = 16.dp,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("正在导出…")
                        } else {
                            Text("生成 $planCount 块")
                        }
                    }
                }
            }
            }
        }

        MochiTabBar(
            selectedIndex = selectedTab,
            onSelect = { index ->
                selectedTab = index
                showHome = false
            },
            items = TAB_ITEMS,
            behavior = TAB_BAR_BEHAVIOR,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        MochiToastHost(state = toastState)
    }
}

class ImagePickers(
    val pickSingle: () -> Unit,
    val pickMultiple: () -> Unit,
    /** 多选后进批量队列，而不是拼接列表 */
    val pickBatch: () -> Unit,
)

/** 在 MainActivity 里注册两个系统相册选择器，供各页签复用。 */
@Composable
fun rememberImagePickers(viewModel: SplitterViewModel): ImagePickers {
    val context = LocalContext.current

    val singlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            viewModel.selectImage(uri)
        }
    }

    val multiplePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20),
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            viewModel.addStitchUris(uris)
        }
    }

    val batchPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(30),
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            viewModel.addBatchUris(uris)
        }
    }

    return remember(singlePicker, multiplePicker, batchPicker) {
        ImagePickers(
            pickSingle = {
                singlePicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            pickMultiple = {
                multiplePicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            pickBatch = {
                batchPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
        )
    }
}

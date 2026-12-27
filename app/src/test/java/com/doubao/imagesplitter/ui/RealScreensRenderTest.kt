package com.doubao.imagesplitter.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.doubao.imagesplitter.CutMode
import com.doubao.imagesplitter.ExportFormat
import com.doubao.imagesplitter.LoadedImage
import com.doubao.imagesplitter.SavedImagePart
import com.doubao.imagesplitter.SplitDirection
import com.doubao.imagesplitter.DouyinTarget
import com.doubao.imagesplitter.SplitterUiState
import com.doubao.imagesplitter.SplitterViewModel
import java.io.File
import kotlin.math.roundToInt
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.theme.MochiTheme

/**
 * 真机尺寸下把五个页签用真实代码离屏渲染成 PNG，用来看"打磨后的界面到底长什么样"。
 * 不是效果图：这里跑的就是 App 里的 CutTab / SuperResTab / 其余页签本身。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h1400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RealScreensRenderTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun fakeImage(w: Int = 1200, h: Int = 1600): LoadedImage {
        val bmp = Bitmap.createBitmap(w / 3, h / 3, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(bmp.width * bmp.height)
        for (y in 0 until bmp.height) {
            for (x in 0 until bmp.width) {
                val r = 40 + (x * 180 / bmp.width)
                val g = 60 + (y * 160 / bmp.height)
                val b = 120 + ((x + y) * 100 / (bmp.width + bmp.height))
                pixels[y * bmp.width + x] = AndroidColor.rgb(r, g, b)
            }
        }
        bmp.setPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return LoadedImage(
            uri = android.net.Uri.parse("content://fake/1"),
            fileName = "IMG_20261227_海边日落.jpg",
            width = w,
            height = h,
            preview = bmp.asImageBitmap(),
        )
    }

    /** 真落盘的小 PNG，好让结果区缩略图在离屏渲染里也能解码出图（content:// 假 uri 解不出来，只会是骨架屏）。 */
    private fun thumbBitmap(index: Int): ImageBitmap {
        val bmp = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(bmp.width * bmp.height)
        for (y in 0 until bmp.height) {
            for (x in 0 until bmp.width) {
                val r = (60 + index * 40 + x * 120 / bmp.width).coerceIn(0, 255)
                val g = (110 + y * 110 / bmp.height).coerceIn(0, 255)
                val b = (190 - index * 45).coerceIn(0, 255)
                pixels[y * bmp.width + x] = AndroidColor.rgb(r, g, b)
            }
        }
        bmp.setPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return bmp.asImageBitmap()
    }

    private fun parts(count: Int = 3): List<SavedImagePart> {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        return (0 until count).map { index ->
            val file = java.io.File(ctx.cacheDir, "part${index + 1}of$count.png")
            if (!file.exists()) {
                val bmp = Bitmap.createBitmap(360, 160, Bitmap.Config.ARGB_8888)
                val pixels = IntArray(bmp.width * bmp.height)
                for (y in 0 until bmp.height) {
                    for (x in 0 until bmp.width) {
                        val base = 30 + index * 55
                        val r = (base + x * 150 / bmp.width).coerceIn(0, 255)
                        val g = (base + y * 120 / bmp.height).coerceIn(0, 255)
                        val b = (180 - index * 40 + (x * 60 / bmp.width)).coerceIn(0, 255)
                        pixels[y * bmp.width + x] = AndroidColor.rgb(r, g, b)
                    }
                }
                bmp.setPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                file.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
            }
            SavedImagePart(
                label = "第${index + 1}块",
                suffix = "切图",
                uri = android.net.Uri.fromFile(file),
                width = 1200,
                height = 533,
                fileName = "IMG_part${index + 1}of$count.png",
            )
        }
    }

    private fun shoot(name: String, title: String, subtitle: String, tab: Int = 0, scroll: Int = 0, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            AppTheme(AppThemeSettings(glass = false, blur = false)) {
                val backdrop = rememberMochiBackdrop(MochiTheme.colorScheme.background)
                Box(modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalMochiBackdrop provides backdrop) {
                        MochiLargeTitleScaffold(
                            scrollState = remember { ScrollState(scroll) },
                            title = title,
                            subtitle = subtitle,
                            actions = {
                                HeaderActionGroup {
                                    HeaderGroupItem(onClick = {}, name = "palette", description = "主题设置")
                                    HeaderGroupItem(onClick = {}, name = "info", description = "关于")
                                }
                                HeaderIconButton(onClick = {}, name = "image-plus", description = "选择图片", primary = true)
                            },
                            modifier = Modifier.mochiBackdropSource(backdrop),
                        ) {
                            content()
                        }
                    }
                    MochiTabBar(
                        selectedIndex = tab,
                        onSelect = {},
                        items = persistentListOf(
                            MochiTabItem(label = "切图", icon = { tint -> MochiLucideIcon("scissors", tint = tint, size = 22.dp) }),
                            MochiTabItem(label = "超分", icon = { tint -> MochiLucideIcon("sparkles", tint = tint, size = 22.dp) }),
                            MochiTabItem(label = "抠图", icon = { tint -> MochiLucideIcon("wand-sparkles", tint = tint, size = 22.dp) }),
                            MochiTabItem(label = "拼接", icon = { tint -> MochiLucideIcon("layers", tint = tint, size = 22.dp) }),
                            MochiTabItem(label = "取色", icon = { tint -> MochiLucideIcon("pipette", tint = tint, size = 22.dp) }),
                        ),
                        behavior = MochiTabBarDefaults.behavior(height = 62.dp, itemWidth = 68.dp),
                        backdrop = backdrop,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        // 有些页签里带常驻动画/无限节拍，等 idle 会超时：手动推进时钟再截图。
        rule.mainClock.advanceTimeBy(600)
        val view = rule.activity.window.decorView
        val w = view.width.takeIf { it > 0 } ?: 822
        val h = view.height.takeIf { it > 0 } ?: 2800
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(AndroidCanvas(bitmap))
        val out = File("build/previews/$name.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun cut_screen() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(
            image = fakeImage(),
            cutMode = CutMode.HALF,
            cutDirection = SplitDirection.VERTICAL,
            halfPosition = 600,
            savedParts = parts(2),
            specMaxEdgeEnabled = true,
            specFormat = ExportFormat.JPG,
        )
        shoot("S1_cut", "图片分割", "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高") {
            CutTab(state = state, viewModel = vm, onPickImage = {}, onPickMultiple = {})
        }
    }

    @Test
    fun cut_screen_lower() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(
            image = fakeImage(),
            cutMode = CutMode.HALF,
            cutDirection = SplitDirection.VERTICAL,
            halfPosition = 600,
            savedParts = parts(2),
            specMaxEdgeEnabled = true,
            specMaxBytesEnabled = true,
            specFormat = ExportFormat.JPG,
            specPadEnabled = true,
            presets = emptyList(),
        )
        shoot("S1b_cut_lower", "图片分割", "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高", tab = 0, scroll = 1600) {
            CutTab(state = state, viewModel = vm, onPickImage = {}, onPickMultiple = {})
        }
    }

    @Test
    fun cut_screen_bottom() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(
            image = fakeImage(),
            cutMode = CutMode.HALF,
            cutDirection = SplitDirection.VERTICAL,
            halfPosition = 600,
            savedParts = parts(2),
            cutSaved = false,
            specFormat = ExportFormat.PNG,
        )
        shoot("S1c_cut_bottom", "图片分割", "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高", tab = 0, scroll = 2500) {
            CutTab(state = state, viewModel = vm, onPickImage = {}, onPickMultiple = {})
        }
    }

    @Test
    fun cut_douyin_seamless() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(
            image = fakeImage(),
            cutMode = CutMode.HALF,
            cutDirection = SplitDirection.VERTICAL,
            halfPosition = 600,
            douyinSeamless = true,
            douyinTarget = DouyinTarget.RATIO_3_4,
            savedParts = emptyList(),
        )
        shoot("S1f_cut_douyin", "图片分割", "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高", tab = 0, scroll = 520) {
            CutTab(state = state, viewModel = vm, onPickImage = {}, onPickMultiple = {})
        }
    }

    @Test
    fun cut_spec_trim_switch() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(
            image = fakeImage(),
            cutMode = CutMode.FIXED,
            savedParts = parts(3),
            specTrimEdges = true,
            specMaxEdgeEnabled = true,
            specFormat = ExportFormat.PNG,
        )
        shoot("S1d_cut_trim", "图片分割", "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高", tab = 0, scroll = 1750) {
            CutTab(state = state, viewModel = vm, onPickImage = {}, onPickMultiple = {})
        }
    }

    @Test
    fun cut_result_reverse_numbering() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(
            image = fakeImage(),
            cutMode = CutMode.GRID,
            gridRows = 1,
            gridCols = 3,
            savedParts = parts(3),
            cutSaved = false,
            specTrimEdges = true,
        )
        shoot("S1e_cut_reverse", "图片分割", "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高", tab = 0, scroll = 2600) {
            CutTab(state = state, viewModel = vm, onPickImage = {}, onPickMultiple = {})
        }
    }

    @Test
    fun superres_screen() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(image = fakeImage())
        shoot("S2_superres", "AI 超分", "三个本地 ONNX 模型 · 全程离线", tab = 1) {
            SuperResTab(state = state, viewModel = vm, onPickImage = {})
        }
    }

    @Test
    fun superres_detail() {
        val vm = SplitterViewModel(app)
        val image = fakeImage()
        val superBitmap = Bitmap.createBitmap(image.preview.width * 2, image.preview.height * 2, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(superBitmap)
        canvas.drawBitmap(image.preview.asAndroidBitmap(), null, android.graphics.Rect(0, 0, superBitmap.width, superBitmap.height), null)
        val crop = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
        val cropCanvas = android.graphics.Canvas(crop)
        cropCanvas.drawBitmap(superBitmap, android.graphics.Rect(200, 200, 320, 320), android.graphics.Rect(0, 0, 120, 120), null)
        val state = SplitterUiState(
            image = image,
            srResult = SavedImagePart("result", "超分", android.net.Uri.parse("content://fake/sr"), superBitmap.width, superBitmap.height, "sr.png"),
            srPreview = superBitmap.asImageBitmap(),
            detailOriginal = crop.asImageBitmap(),
            detailSuper = crop.asImageBitmap(),
            detailViewX = 0.5f,
            detailViewY = 0.42f,
        )
        shoot("S2b_superres_detail", "AI 超分", "三个本地 ONNX 模型 · 全程离线", tab = 1, scroll = 900) {
            SuperResTab(state = state, viewModel = vm, onPickImage = {})
        }
    }

    @Test
    fun cutout_screen() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(image = fakeImage())
        shoot("S3_cutout", "AI 抠图", "本地 isnet / u2netp · 导出透明 PNG", tab = 2) {
            CutoutTab(state = state, viewModel = vm, onPickImage = {})
        }
    }

    @Test
    fun stitch_screen() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(
            image = fakeImage(),
            stitchUris = listOf(android.net.Uri.parse("content://fake/a"), android.net.Uri.parse("content://fake/b")),
            stitchThumbs = listOf(thumbBitmap(0), thumbBitmap(1)),
            stitchGridMode = true,
        )
        shoot("S4_stitch", "拼接与格式", "多图拼接 · 网格模板 · 格式转换", tab = 3) {
            StitchFormatTab(state = state, viewModel = vm, onPickImage = {}, onPickMultiple = {})
        }
    }

    @Test
    fun theme_settings_screen() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            AppTheme(AppThemeSettings(glass = false, blur = false)) {
                ThemeSettingsScreen(
                    settings = AppThemeSettings(glass = true, blur = true),
                    onSettingsChange = {},
                    onReset = {},
                    onBack = {},
                )
            }
        }
        rule.mainClock.advanceTimeBy(600)
        val view = rule.activity.window.decorView
        val w = view.width.takeIf { it > 0 } ?: 822
        val h = view.height.takeIf { it > 0 } ?: 2800
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(AndroidCanvas(bitmap))
        val out = File("build/previews/S7_theme.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun about_screen() = renderAbout("S9_about", 0)

    @Test
    fun about_screen_lower() = renderAbout("S10_about_lower", 1600)

    @Test
    fun about_demo_sr() = renderAbout("S9b_about_sr", 0, 2500)

    @Test
    fun about_demo_cutout() = renderAbout("S9c_about_cutout", 0, 4400)

    @Test
    fun about_demo_stitch() = renderAbout("S9d_about_stitch", 0, 6500)

    @Test
    fun about_try_section() = renderAbout("S9e_about_try", 940)

    @Test
    fun about_try_section_dark() = renderAbout("S9f_about_try_dark", 940, dark = true)

    @Test
    fun about_shots_wall() = renderAbout("S9g_about_shots", 1560)

    @Test
    fun about_screen_dark() = renderAbout("S11_about_dark", 0, 600, dark = true)

    private fun renderAbout(name: String, scroll: Int, advance: Long = 600, dark: Boolean = false) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            AppTheme(
                AppThemeSettings(
                    appearance = if (dark) AppearanceMode.DARK else AppearanceMode.LIGHT,
                    glass = false,
                    blur = false,
                ),
            ) {
                AboutScreen(onBack = {}, scrollState = androidx.compose.foundation.ScrollState(scroll))
            }
        }
        rule.mainClock.advanceTimeBy(advance)
        val view = rule.activity.window.decorView
        val w = view.width.takeIf { it > 0 } ?: 822
        val h = view.height.takeIf { it > 0 } ?: 2800
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(AndroidCanvas(bitmap))
        val out = File("build/previews/$name.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun cut_screen_dark() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(
            image = fakeImage(),
            cutMode = CutMode.HALF,
            cutDirection = SplitDirection.VERTICAL,
            halfPosition = 600,
            savedParts = parts(2),
        )
        rule.mainClock.autoAdvance = false
        rule.setContent {
            AppTheme(AppThemeSettings(appearance = AppearanceMode.DARK, glass = false, blur = false)) {
                val backdrop = rememberMochiBackdrop(MochiTheme.colorScheme.background)
                Box(modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalMochiBackdrop provides backdrop) {
                        MochiLargeTitleScaffold(
                            title = "图片分割",
                            subtitle = "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高",
                            actions = {
                                HeaderIconButton(onClick = {}, name = "palette", description = "主题设置")
                                HeaderIconButton(onClick = {}, name = "image-plus", description = "选择图片", primary = true)
                            },
                            modifier = Modifier.mochiBackdropSource(backdrop),
                        ) {
                            CutTab(state = state, viewModel = vm, onPickImage = {}, onPickMultiple = {})
                        }
                    }
                    MochiTabBar(
                        selectedIndex = 0,
                        onSelect = {},
                        items = persistentListOf(
                            MochiTabItem(label = "切图", icon = { tint -> MochiLucideIcon("scissors", tint = tint, size = 22.dp) }),
                            MochiTabItem(label = "超分", icon = { tint -> MochiLucideIcon("sparkles", tint = tint, size = 22.dp) }),
                            MochiTabItem(label = "抠图", icon = { tint -> MochiLucideIcon("wand-sparkles", tint = tint, size = 22.dp) }),
                            MochiTabItem(label = "拼接", icon = { tint -> MochiLucideIcon("layers", tint = tint, size = 22.dp) }),
                            MochiTabItem(label = "取色", icon = { tint -> MochiLucideIcon("pipette", tint = tint, size = 22.dp) }),
                        ),
                        behavior = MochiTabBarDefaults.behavior(height = 62.dp, itemWidth = 68.dp),
                        backdrop = backdrop,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        val view = rule.activity.window.decorView
        val w = view.width.takeIf { it > 0 } ?: 822
        val h = view.height.takeIf { it > 0 } ?: 2800
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(AndroidCanvas(bitmap))
        val out = File("build/previews/S6_cut_dark.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun inspect_screen() {
        val vm = SplitterViewModel(app)
        val state = SplitterUiState(image = fakeImage())
        shoot("S5_inspect", "取色与信息", "原图取色 · 主色色板 · EXIF 体检", tab = 4) {
            InspectTab(state = state, viewModel = vm, onPickImage = {})
        }
    }

    /** 放大镜探针：不依赖触摸，直接把 drawMagnifier 画出来，验证它不崩、样子正确。 */
    @Test
    fun magnifier_probe() {
        rule.mainClock.autoAdvance = false
        val bmp = thumbBitmap(0)
        rule.setContent {
            Box(modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.White)) {
                Canvas(modifier = Modifier.size(300.dp, 380.dp)) {
                    drawImage(
                        image = bmp,
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    )
                    // 场景一：普通高度舞台、手指靠下 —— 镜头悬在手指正上方
                    drawMagnifier(
                        bitmap = bmp,
                        finger = Offset(size.width * 0.55f, size.height * 0.72f),
                        zoom = 2.2f,
                        radius = 44.dp,
                    )
                    // 场景二：矮舞台、手指在中间 —— 上方放不下，镜头挪到旁侧
                    clipRect(size.width * 0.02f, size.height * 0.78f, size.width * 0.98f, size.height * 0.99f) {
                        val w2 = size.width * 0.96f
                        val h2 = size.height * 0.21f
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset((size.width * 0.02f).roundToInt(), (size.height * 0.78f).roundToInt()),
                            dstSize = IntSize(w2.roundToInt(), h2.roundToInt()),
                        )
                        translate(left = size.width * 0.02f, top = size.height * 0.78f) {
                            drawMagnifier(
                                bitmap = bmp,
                                finger = Offset(w2 * 0.42f, h2 * 0.5f),
                                zoom = 2.2f,
                                radius = 26.dp,
                            )
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        val bitmap = Bitmap.createBitmap(660, 800, Bitmap.Config.ARGB_8888)
        rule.activity.window.decorView.draw(android.graphics.Canvas(bitmap))
        val out = java.io.File("app/build/previews/S8_magnifier.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

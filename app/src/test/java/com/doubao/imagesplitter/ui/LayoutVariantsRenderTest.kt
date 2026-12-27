package com.doubao.imagesplitter.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.ui.placeholder.Text as PText
import java.io.File
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutVariantsRenderTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shoot(name: String, content: @Composable () -> Unit) {
        rule.setContent { content() }
        rule.waitForIdle()
        val view: View = rule.activity.window.decorView
        val w = view.width.takeIf { it > 0 } ?: 822
        val h = view.height.takeIf { it > 0 } ?: 1782
        if (view.width == 0 || view.height == 0) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, w, h)
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(AndroidCanvas(bitmap))
        val out = File("build/previews/$name.png")
        out.parentFile?.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("shot $name ${bitmap.width}x${bitmap.height}")
    }

    @Test
    fun variantA_currentGlassTabBar() = shoot("A_glass_tabbar") {
        AppTheme(AppThemeSettings(glass = false, blur = false)) { VariantGlassTabBar() }
    }

    @Test
    fun variantB_topBarBottomTools() = shoot("B_topbar_bottomtools") {
        AppTheme(AppThemeSettings()) { VariantTopBarBottomTools() }
    }

    @Test
    fun variantC_darkStudio() = shoot("C_dark_studio") {
        AppTheme(AppThemeSettings(appearance = AppearanceMode.DARK, pureBlackDark = true)) { VariantDarkStudio() }
    }

    @Test
    fun variantD_lightStudio() = shoot("D_light_studio") {
        AppTheme(AppThemeSettings()) { VariantLightStudio() }
    }
}

/* ---------------- 公共小件 ---------------- */

private val PREVIEW_TABS = persistentListOf(
    MochiTabItem(label = "切图", icon = { tint -> MochiLucideIcon("scissors", tint = tint, size = 22.dp) }),
    MochiTabItem(label = "超分", icon = { tint -> MochiLucideIcon("sparkles", tint = tint, size = 22.dp) }),
    MochiTabItem(label = "抠图", icon = { tint -> MochiLucideIcon("wand-sparkles", tint = tint, size = 22.dp) }),
    MochiTabItem(label = "拼接", icon = { tint -> MochiLucideIcon("layers", tint = tint, size = 22.dp) }),
    MochiTabItem(label = "取色", icon = { tint -> MochiLucideIcon("pipette", tint = tint, size = 22.dp) }),
)

private val PREVIEW_BEHAVIOR = MochiTabBarDefaults.behavior(height = 60.dp, itemWidth = 68.dp)

@Composable
private fun SmallIcon(name: String) {
    val colors = MochiTheme.colorScheme
    MochiSurface(
        onClick = {},
        shape = RoundedCornerShape(11.dp),
        color = colors.surfaceContainer,
        modifier = Modifier.size(34.dp),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MochiLucideIcon(name, size = 17.dp, tint = colors.primary)
        }
    }
}

/** 占位"照片"：渐变天空 + 山体剪影，只为看布局，不代表内容。 */
@Composable
private fun Photo(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color(0xFF8FA6C4),
                0.45f to Color(0xFFD9B79A),
                1f to Color(0xFF3A4A55),
            ),
        )
        val w = size.width
        val h = size.height
        val peak = Path().apply {
            moveTo(0f, h * 0.62f)
            lineTo(w * 0.28f, h * 0.34f)
            lineTo(w * 0.46f, h * 0.55f)
            lineTo(w * 0.68f, h * 0.28f)
            lineTo(w * 0.92f, h * 0.58f)
            lineTo(w, h * 0.52f)
            lineTo(w, h * 0.72f)
            lineTo(0f, h * 0.72f)
            close()
        }
        drawPath(peak, Color(0xFF2B343C))
        drawRect(
            Color(0xFF22303A).copy(alpha = 0.9f),
            topLeft = Offset(0f, h * 0.7f),
            size = androidx.compose.ui.geometry.Size(w, h * 0.3f),
        )
        drawLine(Color(0x66FFFFFF), Offset(0f, h * 0.7f), Offset(w, h * 0.7f), strokeWidth = 2f)
    }
}

@Composable
private fun ParamCard() {
    MochiListSection(header = "切分设置") {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MochiSegmentedControl(
                selectedIndex = 0,
                onSelect = {},
                items = persistentListOf("对半", "多刀", "宫格", "定高"),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("切线位置", style = MochiTheme.textStyles.footnote, color = MochiTheme.colorScheme.onSurfaceVariant)
                Text("51%", style = MochiTheme.textStyles.footnote, color = MochiTheme.colorScheme.primary)
            }
            MochiSlider(value = 0.51f, onValueChange = {}, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiButton(onClick = {}, style = MochiButtonStyle.Tonal) { Text("重置") }
                MochiButton(onClick = {}, style = MochiButtonStyle.Tonal) { Text("锁定比例") }
            }
        }
    }
}

/* ---------------- A：现状（大标题 + 玻璃底栏） ---------------- */

@Composable
private fun VariantGlassTabBar() {
    val backdrop = rememberMochiBackdrop(MochiTheme.colorScheme.background)
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalMochiBackdrop provides backdrop) {
            MochiLargeTitleScaffold(
                title = "图片分割",
                subtitle = "原像素无损切分，对半 / 多刀 / 宫格 / 定高",
                scrollState = rememberScrollState(),
                actions = {
                    HeaderIconButton(onClick = {}, name = "palette", description = "主题")
                    HeaderIconButton(onClick = {}, name = "image-plus", description = "换图")
                },
                modifier = Modifier.mochiBackdropSource(backdrop),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    MochiListSection(header = "当前图片") {
                        MochiListRow(
                            title = "IMG_2048.HEIC",
                            subtitle = "5000 × 3750 px · 原图输出 PNG",
                            leading = { Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))) { Photo(Modifier.fillMaxSize()) } },
                            trailing = { MochiButton(onClick = {}, style = MochiButtonStyle.Tonal) { Text("换一张") } },
                        )
                    }
                    MochiListSection(header = "预览") {
                        Box(Modifier.fillMaxWidth().padding(10.dp)) {
                            Photo(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(10.dp)))
                            Spacer(Modifier.align(Alignment.Center).width(2.dp).height(300.dp).background(Color(0xFF1E88FF)))
                        }
                    }
                    ParamCard()
                    Spacer(Modifier.height(80.dp))
                }
            }
        }
        MochiTabBar(
            selectedIndex = 0,
            onSelect = {},
            items = PREVIEW_TABS,
            behavior = PREVIEW_BEHAVIOR,
            backdrop = backdrop,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
        )
    }
}

/* ---------------- B：顶部三钮 + 缩略条 + 底部五等分工具条 ---------------- */

@Composable
private fun VariantTopBarBottomTools() {
    val colors = MochiTheme.colorScheme
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderIconButton(onClick = {}, name = "chevron-left", description = "返回")
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("切图", style = MochiTheme.textStyles.navTitle, color = colors.onSurface)
                    Text("5000 × 3750 · 原像素无损", style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallIcon("image-plus")
                    SmallIcon("palette")
                    SmallIcon("more-horizontal")
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(4) { index ->
                    Box(
                        Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)).background(colors.surfaceContainer),
                    ) { Photo(Modifier.fillMaxSize()) }
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    Photo(Modifier.fillMaxWidth().height(330.dp).clip(RoundedCornerShape(12.dp)))
                    Spacer(Modifier.align(Alignment.Center).width(2.dp).height(330.dp).background(colors.primary))
                    MochiSurface(
                        onClick = {},
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainer.copy(alpha = 0.9f),
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(38.dp),
                    ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { MochiLucideIcon("maximize", size = 18.dp, tint = colors.primary) } }
                }
                ParamCard()
            }
            Row(
                Modifier.fillMaxWidth().background(colors.surfaceContainer.copy(alpha = 0.97f)).padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PREVIEW_TABS.forEachIndexed { index, item ->
                    Column(
                        Modifier.weight(1f).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            Modifier.size(32.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (index == 0) colors.primary else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) { item.icon(if (index == 0) colors.onPrimary else colors.onSurfaceVariant) }
                        Text(item.label, style = MochiTheme.textStyles.footnote, color = if (index == 0) colors.primary else colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/* ---------------- C：深色修图台 ---------------- */

@Composable
private fun VariantDarkStudio() {
    val colors = MochiTheme.colorScheme
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MochiLucideIcon("chevron-left", size = 20.dp, tint = colors.onSurface)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text("IMG_2048.HEIC", style = MochiTheme.textStyles.body, color = colors.onSurface)
                    Text("5000 × 3750 · 12.6MB", style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
                }
                MochiButton(onClick = {}) { Text("导出") }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Photo(Modifier.fillMaxWidth().height(400.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.align(Alignment.Center).width(2.dp).height(400.dp).background(Color(0xFFFF5A3C)))
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MochiSurface(color = colors.surfaceContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MochiSegmentedControl(
                            selectedIndex = 0,
                            onSelect = {},
                            items = persistentListOf("对半", "多刀", "宫格", "定高"),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("切线位置", style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
                            Text("51%", style = MochiTheme.textStyles.footnote, color = colors.primary)
                        }
                        MochiSlider(value = 0.51f, onValueChange = {}, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("输出 2 块", style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
                            Spacer(Modifier.weight(1f))
                            Text("每块 2500 × 3750", style = MochiTheme.textStyles.footnote, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().background(colors.surfaceContainer).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PREVIEW_TABS.take(5).forEachIndexed { index, item ->
                    Box(
                        Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (index == 0) colors.primary else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) { item.icon(if (index == 0) colors.onPrimary else colors.onSurfaceVariant) }
                }
                Spacer(Modifier.weight(1f))
                MochiButton(onClick = {}, style = MochiButtonStyle.Tonal, minHeight = 38.dp) { Text("保存") }
                MochiButton(onClick = {}, minHeight = 38.dp) { Text("生成") }
            }
        }
    }
}

/* ---------------- D：浅色修图台（同 C 的骨架，浅色） ---------------- */

@Composable
private fun VariantLightStudio() {
    val colors = MochiTheme.colorScheme
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("图片分割", style = MochiTheme.textStyles.titleLarge, color = colors.onSurface)
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HeaderIconButton(onClick = {}, name = "image-plus", description = "换图")
                    HeaderIconButton(onClick = {}, name = "palette", description = "主题")
                    HeaderIconButton(onClick = {}, name = "more-horizontal", description = "更多")
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Photo(Modifier.fillMaxWidth().height(390.dp).clip(RoundedCornerShape(12.dp)))
                Spacer(Modifier.align(Alignment.Center).width(2.dp).height(390.dp).background(colors.primary))
            }
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ParamCard()
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PREVIEW_TABS.forEachIndexed { index, item ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(34.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (index == 0) colors.primary.copy(alpha = 0.12f) else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            MochiLucideIcon(
                                name = listOf("scissors", "sparkles", "wand-sparkles", "layers", "pipette")[index],
                                size = 20.dp,
                                tint = if (index == 0) colors.primary else colors.onSurfaceVariant,
                            )
                        }
                        Text(item.label, style = MochiTheme.textStyles.footnote, color = if (index == 0) colors.primary else colors.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(4.dp))
                MochiButton(onClick = {}, style = MochiButtonStyle.Tonal, minHeight = 38.dp) { Text("保存") }
                MochiButton(onClick = {}, minHeight = 38.dp) { Text("生成") }
            }
        }
    }
}

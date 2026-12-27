package com.doubao.imagesplitter.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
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
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.theme.MochiTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutDraftERenderTest {

    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shoot(name: String, content: @Composable () -> Unit) {
        rule.setContent { AppTheme(AppThemeSettings()) { content() } }
        rule.waitForIdle()
        val view: View = rule.activity.window.decorView
        val w = view.width.takeIf { it > 0 } ?: 822
        val h = view.height.takeIf { it > 0 } ?: 1782
        if (view.width == 0) {
            view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, w, h)
        }
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(AndroidCanvas(bmp))
        File("build/previews").mkdirs()
        File("build/previews/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("shot $name")
    }

    @Test fun e1_cut() = shoot("E1_cut_workbench") { DraftScreen(selected = 0) { CutDraft() } }

    @Test fun e2_sr() = shoot("E2_sr_workbench") { DraftScreen(selected = 1) { SrDraft() } }
}

private val DOCK = listOf(
    Triple("切图", "scissors", 0),
    Triple("超分", "sparkles", 1),
    Triple("抠图", "wand-sparkles", 2),
    Triple("拼接", "layers", 3),
    Triple("取色", "pipette", 4),
)

@Composable
private fun DraftPhoto(modifier: Modifier = Modifier, dim: Float = 0f) {
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(0f to Color(0xFF93A8C6), 0.5f to Color(0xFFD8B493), 1f to Color(0xFF33424E)))
        val w = size.width; val h = size.height
        val m = Path().apply {
            moveTo(0f, h*0.64f); lineTo(w*0.26f, h*0.36f); lineTo(w*0.45f, h*0.56f)
            lineTo(w*0.67f, h*0.30f); lineTo(w*0.9f, h*0.58f); lineTo(w, h*0.52f)
            lineTo(w, h*0.74f); lineTo(0f, h*0.74f); close()
        }
        drawPath(m, Color(0xFF28323B))
        drawRect(Color(0xFF1F2C36), topLeft = Offset(0f, h*0.72f), size = androidx.compose.ui.geometry.Size(w, h*0.28f))
        if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
    }
}

@Composable
private fun CircleIcon(name: String, onClick: () -> Unit = {}) {
    val c = MochiTheme.colorScheme
    MochiSurface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = c.surfaceContainer.copy(alpha = 0.92f),
        modifier = Modifier.size(38.dp)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MochiLucideIcon(name, size = 18.dp, tint = c.primary)
        }
    }
}

@Composable
private fun DraftTopBar() {
    val c = MochiTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("IMG_2048.HEIC", style = MochiTheme.textStyles.body, color = c.onSurface)
            Text("5000 × 3750 · 12.6MB", style = MochiTheme.textStyles.footnote, color = c.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircleIcon("image-plus"); CircleIcon("palette"); CircleIcon("more-horizontal")
        }
    }
}

@Composable
private fun DraftDock(selected: Int) {
    val c = MochiTheme.colorScheme
    MochiSurface(
        color = c.surface,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .shadow(12.dp, RoundedCornerShape(28.dp), clip = false)
            .border(1.dp, c.onSurface.copy(alpha = 0.08f), RoundedCornerShape(28.dp)),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
            DOCK.forEach { (label, icon, index) ->
                val on = index == selected
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                        .background(if (on) c.primary.copy(alpha = 0.13f) else Color.Transparent)
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MochiLucideIcon(icon, size = 19.dp, tint = if (on) c.primary else c.onSurfaceVariant)
                    Text(label, style = MochiTheme.textStyles.footnote,
                        color = if (on) c.primary else c.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DraftScreen(selected: Int, content: @Composable () -> Unit) {
    val c = MochiTheme.colorScheme
    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize()) {
            DraftTopBar()
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
                Spacer(Modifier.height(96.dp))
            }
        }
        Box(Modifier.align(Alignment.BottomCenter)) { DraftDock(selected) }
    }
}

@Composable
private fun CutDraft() {
    val c = MochiTheme.colorScheme
    // 大画布 + 两端拖柄 + 百分比气泡
    Box(Modifier.fillMaxWidth().height(372.dp).clip(RoundedCornerShape(20.dp))) {
        DraftPhoto(Modifier.fillMaxSize())
        val lineX = 0.51f
        Canvas(Modifier.fillMaxSize()) {
            val x = size.width * lineX
            drawLine(Color(0xFF2F88FF), Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f)
            listOf(Offset(x, 26f), Offset(x, size.height - 26f)).forEach { o ->
                drawCircle(Color.White, radius = 13f, center = o)
                drawCircle(Color(0xFF2F88FF), radius = 5f, center = o)
            }
        }
        MochiSurface(color = Color(0xCC111418), shape = RoundedCornerShape(50),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp)) {
            Text("51%", color = Color.White, style = MochiTheme.textStyles.footnote,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
        }
        Row(Modifier.align(Alignment.BottomEnd).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircleIcon("maximize")
        }
    }

    // 合并的一张参数卡
    MochiSurface(color = c.surfaceContainer, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("切分方式", style = MochiTheme.textStyles.body, color = c.onSurface)
                Spacer(Modifier.weight(1f))
                Text("2 块 · 2500×3750", style = MochiTheme.textStyles.footnote, color = c.onSurfaceVariant)
            }
            MochiSegmentedControl(0, {}, persistentListOf("对半", "多刀", "宫格", "定高"), Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("切线位置", style = MochiTheme.textStyles.footnote, color = c.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text("51%", style = MochiTheme.textStyles.footnote, color = c.primary)
            }
            MochiSlider(0.51f, {}, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                MochiButton(onClick = {}, style = MochiButtonStyle.Tonal, minHeight = 40.dp) {
                    MochiLucideIcon("rotate-ccw", size = 15.dp, tint = c.onSurface)
                    Spacer(Modifier.width(6.dp)); Text("归中", color = c.onSurface)
                }
                Spacer(Modifier.weight(1f))
                MochiButton(onClick = {}, minHeight = 44.dp) { Text("生成 2 块") }
            }
        }
    }
}

@Composable
private fun SrDraft() {
    val c = MochiTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(350.dp).clip(RoundedCornerShape(20.dp))) {
        DraftPhoto(Modifier.fillMaxSize())
        // 右半"超分"用轻微提亮 + 中线拖柄表达前后对比
        Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.08f)))
        Canvas(Modifier.fillMaxSize()) {
            val x = size.width * 0.5f
            drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
            drawCircle(Color.White, radius = 16f, center = Offset(x, size.height/2))
            drawLine(Color(0xFF111111), Offset(x-6f, size.height/2-5f), Offset(x-6f, size.height/2+5f), strokeWidth = 2.5f)
            drawLine(Color(0xFF111111), Offset(x+6f, size.height/2-5f), Offset(x+6f, size.height/2+5f), strokeWidth = 2.5f)
        }
        Row(Modifier.align(Alignment.TopStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MochiSurface(color = Color(0x99000000), shape = RoundedCornerShape(50)) {
                Text("原图", color = Color.White, style = MochiTheme.textStyles.footnote, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
            }
            MochiSurface(color = c.primary, shape = RoundedCornerShape(50)) {
                Text("超分 2×", color = Color.White, style = MochiTheme.textStyles.footnote, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
            }
        }
    }

    MochiSurface(color = c.surfaceContainer, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("模型", style = MochiTheme.textStyles.body, color = c.onSurface)
            MochiSegmentedControl(0, {}, persistentListOf("轻量", "高清", "动漫"), Modifier.fillMaxWidth())
            Text("放大倍率", style = MochiTheme.textStyles.body, color = c.onSurface)
            MochiSegmentedControl(1, {}, persistentListOf("2×", "4×"), Modifier.fillMaxWidth())
            Text("高清模型约需 1–3 分钟，全程本机推理，不会上传图片。",
                style = MochiTheme.textStyles.footnote, color = c.onSurfaceVariant)
            Row {
                Spacer(Modifier.weight(1f))
                MochiButton(onClick = {}, minHeight = 44.dp) { Text("开始超分") }
            }
        }
    }
}

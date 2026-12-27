package com.doubao.imagesplitter.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.ImageIo
import com.doubao.imagesplitter.LoadedImage
import com.doubao.imagesplitter.SavedImagePart
import com.doubao.imagesplitter.SuperResolutionMath
import ui.feice.mochi.basic.MochiButton
import androidx.compose.foundation.layout.RowScope
import ui.feice.mochi.basic.MochiBarGroup
import ui.feice.mochi.basic.MochiBarGroupItem
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListIconTile
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.theme.MochiTheme
import java.util.Locale
import kotlin.math.roundToInt

/** 分享/打开时按扩展名区分 MIME，绝不写死 image/png。 */
fun shareImage(context: Context, part: SavedImagePart) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = ImageIo.mimeTypeFor(part.fileName)
        putExtra(Intent.EXTRA_STREAM, part.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "分享${part.label}"))
    }.onFailure {
        Toast.makeText(context, "分享失败：${it.message ?: "无法打开分享面板"}", Toast.LENGTH_SHORT).show()
    }
}

/** 一次分享多张（宫格发布、批量成果），走 ACTION_SEND_MULTIPLE。 */
fun shareImages(context: Context, parts: List<SavedImagePart>) {
    if (parts.isEmpty()) return
    if (parts.size == 1) {
        shareImage(context, parts.first())
        return
    }
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "image/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(parts.map { it.uri }))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "分享 ${parts.size} 张图"))
    }.onFailure {
        Toast.makeText(context, "分享失败：${it.message ?: "无法打开分享面板"}", Toast.LENGTH_SHORT).show()
    }
}

fun openImage(context: Context, part: SavedImagePart) {
    val mime = ImageIo.mimeTypeFor(part.fileName)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(part.uri, mime)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "查看${part.label}"))
    }.onFailure {
        Toast.makeText(context, "未找到可打开 $mime 的应用", Toast.LENGTH_SHORT).show()
    }
}

fun copyText(context: Context, text: String, label: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    if (manager == null) {
        Toast.makeText(context, "系统剪贴板不可用", Toast.LENGTH_SHORT).show()
        return
    }
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "已复制 $text", Toast.LENGTH_SHORT).show()
}

/** 透明像素的棋盘格底，用于抠图结果预览。 */
@Composable
fun Checkerboard(
    modifier: Modifier = Modifier,
    cell: Dp = 12.dp,
    light: Color = Color(0xFFE9E9E9),
    dark: Color = Color(0xFFBFBFBF),
) {
    Canvas(modifier) {
        val step = cell.toPx().coerceAtLeast(2f)
        var y = 0f
        var row = 0
        while (y < size.height) {
            var x = 0f
            var col = 0
            while (x < size.width) {
                drawRect(
                    color = if ((row + col) % 2 == 0) light else dark,
                    topLeft = Offset(x, y),
                    size = Size(minOf(step, size.width - x), minOf(step, size.height - y)),
                )
                x += step
                col++
            }
            y += step
            row++
        }
    }
}

@Composable
fun PickImageCard(
    loading: Boolean,
    title: String,
    subtitle: String,
    onPickImage: () -> Unit,
) {
    val colors = MochiTheme.colorScheme

    MochiSurface(
        onClick = if (loading) null else onPickImage,
        enabled = !loading,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MochiListIconTile(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                size = 64.dp,
                cornerRadius = 20.dp,
            ) {
                if (loading) {
                    MochiProgressRing(
                        progress = null,
                        color = colors.onPrimary,
                        size = 28.dp,
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    MochiLucideIcon(name = "image-plus", size = 30.dp, contentDescription = null)
                }
            }
            Text(
                text = if (loading) "正在读取图片…" else title,
                style = MochiTheme.textStyles.headlineSmall,
                color = colors.onSurface,
            )
            Text(
                text = subtitle,
                style = MochiTheme.textStyles.subhead,
                color = colors.onSurfaceVariant,
            )
            if (!loading) {
                MochiButton(onClick = onPickImage) {
                    Text("选择图片")
                }
                Text(
                    text = "JPG / PNG / WebP / HEIC 均可，超分与抠图前不需要先压缩",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/** 通用进度条 + 文案，超分 / 抠图 / 拼接 / 转换共用。 */
@Composable
fun ProgressRow(
    progress: Float,
    text: String,
    hint: String? = null,
    onCancel: (() -> Unit)? = null,
) {
    val colors = MochiTheme.colorScheme
    val safe = progress.coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MochiProgressRing(
                progress = safe,
                color = colors.primary,
                size = 26.dp,
                strokeWidth = 3.dp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = text, style = MochiTheme.textStyles.body, color = colors.onSurface)
                if (hint != null) {
                    Text(
                        text = hint,
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(colors.surfaceContainer),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safe)
                    .height(6.dp)
                    .background(colors.primary),
            )
        }

        if (onCancel != null) {
            MochiButton(
                onClick = onCancel,
                style = MochiButtonStyle.Tonal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("取消")
            }
        }
    }
}

/** 超分输出尺寸概述。 */
fun outputSummary(width: Int, height: Int, scale: Int): String {
    val (w, h) = SuperResolutionMath.outputSize(width, height, scale)
    val mp = String.format(Locale.US, "%.1f", w.toLong() * h.toLong() / 1_000_000.0)
    return "$w × $h px（约 $mp MP）"
}

/**
 * 顶栏图标按钮：走 mochi 的栏按钮（44dp 胶囊 / 圆），带按压发光与形变，
 * 和主题设置、关于页返回按钮同尺寸同材质，摆在任何一个顶栏里都齐。
 */
@Composable
fun HeaderIconButton(
    onClick: () -> Unit,
    name: String,
    description: String,
    primary: Boolean = false,
) {
    val colors = if (primary) MochiButtonDefaults.colors(MochiButtonStyle.Filled) else MochiButtonDefaults.barColors()
    MochiBarIconButton(
        onClick = onClick,
        colors = colors,
        contentKey = name,
    ) {
        MochiLucideIcon(
            name = name,
            size = 20.dp,
            tint = colors.content,
            contentDescription = description,
        )
    }
}

/** 顶栏两个次操作共用一个胶囊（iOS 26 的分组按钮）：按下整块发光、轻微放大。 */
@Composable
fun HeaderActionGroup(content: @Composable RowScope.() -> Unit) {
    MochiBarGroup(colors = MochiButtonDefaults.barColors(), content = content)
}

/** 分组里的一项。 */
@Composable
fun RowScope.HeaderGroupItem(
    onClick: () -> Unit,
    name: String,
    description: String,
) {
    val colors = MochiButtonDefaults.barColors()
    MochiBarGroupItem(onClick = onClick, contentKey = name) {
        MochiLucideIcon(
            name = name,
            size = 20.dp,
            tint = colors.content,
            contentDescription = description,
        )
    }
}

/** 行内小间距。 */
@Composable
fun TinySpacer(width: Dp = 6.dp) = Spacer(Modifier.width(width))

/**
 * 原图预览：统一成「浅灰台面 + 居中图 + 圆角 12 + 一行元信息」。
 * 台面比卡片底色深一档，竖图两侧的留白才不会像没画完；尺寸只显示一次，不跟卡片外说明重复。
 */
@Composable
fun SourcePreview(
    image: LoadedImage,
    maxHeight: Dp = 240.dp,
    label: String = "原图",
    footer: String? = null,
) {
    val colors = MochiTheme.colorScheme

    MochiListSection(header = "预览", footer = footer) {
        Column(
            modifier = Modifier.cardContent(),
            verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val aspect = image.width.toFloat() / image.height.toFloat().coerceAtLeast(0.05f)
                val naturalHeight = (maxWidth - 24.dp) / aspect
                val stageHeight = minOf(naturalHeight, maxHeight)
                val stageWidth = (stageHeight * aspect)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(stageHeight + 24.dp)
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
                            .clip(RoundedCornerShape(Ui.RadiusBlock)),
                    ) {
                        Canvas(modifier = Modifier.fillMaxWidth().height(stageHeight)) {
                            drawImage(
                                image = image.preview,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                filterQuality = FilterQuality.Low,
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniLabel(text = label)
                Spacer(modifier = Modifier.weight(1f))
                ValueText("${image.width} × ${image.height} px")
            }
        }
    }
}

/** 预览台面的"取景底"：把同一张图按 cover 裁切铺满，低透明度垫在主体后面，
 *  竖图不再两侧一片惨白，视觉上像修图软件的画布背景。 */
@Composable
fun StageBackdrop(
    image: LoadedImage,
    modifier: Modifier = Modifier,
    alpha: Float = 0.30f,
) {
    Canvas(modifier) {
        if (image.width <= 0 || image.height <= 0) return@Canvas
        val scale = maxOf(size.width / image.width, size.height / image.height)
        val sw = (size.width / scale).roundToInt().coerceIn(1, image.width)
        val sh = (size.height / scale).roundToInt().coerceIn(1, image.height)
        val ox = ((image.width - sw) / 2).coerceAtLeast(0)
        val oy = ((image.height - sh) / 2).coerceAtLeast(0)
        drawImage(
            image = image.preview,
            srcOffset = IntOffset(ox, oy),
            srcSize = IntSize(sw, sh),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Low,
            alpha = alpha,
        )
    }
}

@Composable
fun ImageThumb(image: LoadedImage, size: Dp = Ui.Thumb, corner: Dp = Ui.RadiusThumb) {
    Box(modifier = Modifier.size(size).clip(RoundedCornerShape(corner))) {
        Canvas(modifier = Modifier.size(size)) {
            drawImage(
                image = image.preview,
                dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
                filterQuality = FilterQuality.Low,
            )
        }
    }
}

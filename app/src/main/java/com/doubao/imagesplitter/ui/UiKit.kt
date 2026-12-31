package com.doubao.imagesplitter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import ui.feice.mochi.basic.MochiSwitchColors
import ui.feice.mochi.basic.MochiSwitchDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.Text
import ui.feice.mochi.theme.MochiTheme

/**
 * 全局视觉标尺。所有页签只从这里取值，避免每张卡各写一个 12dp / 16dp / 18dp 而看起来「没打磨」。
 * 节奏：卡片内 18/16，卡片之间交给 MochiLargeTitleScaffold 的 SectionSpacing，行内元素 14，小组件 8。
 * 切图页收紧版：卡片内竖向 18/12、组内行距 10，只在切图页用，别动 CardPadV / Gap（其它页签还在用）。
 */
object Ui {
    val CardPadH = 18.dp
    val CardPadV = 16.dp
    val CardPadVCompact = 12.dp
    val Gap = 14.dp
    val GapCompact = 10.dp
    val GapTight = 8.dp
    val RadiusCard = 20.dp
    val RadiusBlock = 14.dp
    val RadiusThumb = 12.dp
    val Thumb = 54.dp
    val StageRadius = 16.dp
    val Hairline = 1.dp
}

/** 卡片里自定义内容的统一内边距 + 行间距。 */
fun Modifier.cardContent(): Modifier = this
    .fillMaxWidth()
    .padding(horizontal = Ui.CardPadH, vertical = Ui.CardPadV)

/** 收紧版卡片内边距：横向不变，只把竖向 16dp 压到 12dp，切图页专用。 */
fun Modifier.cardContentCompact(): Modifier = this
    .fillMaxWidth()
    .padding(horizontal = Ui.CardPadH, vertical = Ui.CardPadVCompact)

/** 参数行：左边标签用正文色，右边数值用次要色等宽数字，中间自动撑开。 */
@Composable
fun ParamRow(
    label: String,
    value: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MochiTheme.colorScheme
    // 标签只占自己的一行、绝不换行；数值吃掉剩余宽度，太长就在右侧折行，不会把标签挤成竖排
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ui.GapTight),
    ) {
        Text(
            text = label,
            style = MochiTheme.textStyles.body,
            color = colors.onSurface,
            maxLines = 1,
            softWrap = false,
        )
        if (value != null) {
            Text(
                text = value,
                style = MochiTheme.textStyles.subhead.copy(
                    fontFeatureSettings = "tnum",
                    textAlign = TextAlign.End,
                ),
                color = colors.onSurfaceVariant,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
        }
        trailing?.invoke()
    }
}

/** 参数行里显示数值的小胶囊，等宽数字，长数字不会抖动。 */
@Composable
fun ValueText(text: String, modifier: Modifier = Modifier) {
    val colors = MochiTheme.colorScheme
    Text(
        text = text,
        style = MochiTheme.textStyles.subhead.copy(fontFeatureSettings = "tnum"),
        color = colors.onSurfaceVariant,
        maxLines = 1,
        modifier = modifier,
    )
}

/** 强调数值（块数 / 尺寸 / 倍数），比 ValueText 更显眼，只在关键结论上用。 */
@Composable
fun AccentValue(text: String, modifier: Modifier = Modifier) {
    val colors = MochiTheme.colorScheme
    MochiSurface(shape = RoundedCornerShape(50), color = colors.primaryContainer, modifier = modifier) {
        Text(
            text = text,
            style = MochiTheme.textStyles.footnote.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = colors.onPrimaryContainer,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * 玻璃药丸：所有手写小按钮（撤销 / 重做 / 块数）共用这一款。
 * 不传 color：MochiSurface 用主题默认面（和首页大卡、选图卡同一写法），
 * 主题开着液态玻璃时就是主题的玻璃材质；一旦自己写死 surfaceContainerHighest/High，
 * 玻璃就被纯色盖掉，禁用态和启用态还会变成两个颜色。
 * 紧凑版：高 30dp、横向内边距 10dp、图标与文字间距 4dp——36dp 高时 2 个字的药丸
 * 里大半是空白，看着发空。关键一点：里面的 Row 必须 fillMaxHeight()，因为 MochiSurface
 * 不会自己把内容垂直居中（全项目里凡是居中的内容都是外面再包一层
 * Box(contentAlignment = Center)），Row 只按内容高度排时会被顶到药丸上沿，
 * 文字就显得偏上、下面留一大截白。禁用时这里不再整体降透明度——整颗药丸
 * 降到 0.45 后在浅灰页上几乎看不见（截图里撤销那颗就是这么没的）；只由调用方
 * 把图标和文字颜色变淡，药丸本身永远看得见、尺寸也永远不变。
 */
@Composable
fun GlassPill(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    MochiSurface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        enabled = enabled,
        modifier = modifier.height(30.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

/** 卡片里的小节标签（比正文小半号，次要色，不加粗），用来分组参数。 */
@Composable
fun MiniLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MochiTheme.textStyles.footnote,
        color = MochiTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** 说明文字：统一 footnote + 次要色，卡片里最后一行讲原理时用。 */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MochiTheme.textStyles.footnote,
        color = MochiTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth(),
    )
}

/** 主操作：整宽、48dp（库默认高度）、带图标，一屏只出现一次。 */
@Composable
fun PrimaryCta(
    text: String,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    MochiButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        if (icon != null) {
            icon()
            androidx.compose.foundation.layout.Spacer(Modifier.width(Ui.GapTight))
        }
        Text(text)
    }
}

/** 次操作：并排两个时用，tonal 风格。 */
@Composable
fun SecondaryCta(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    MochiButton(
        onClick = onClick,
        style = MochiButtonStyle.Tonal,
        enabled = enabled,
        modifier = modifier,
    ) {
        Text(text)
    }
}

/** 参数卡的标准容器：卡片 + 统一内边距 + 统一行间距。 */
@Composable
fun ParamColumn(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.cardContent(),
        verticalArrangement = Arrangement.spacedBy(Ui.Gap),
        content = content,
    )
}

/** 百分比显示，统一取整，避免 0.7599999 这种。 */
fun percent(value: Float): String = "${(value * 100).roundToInt()}%"

/** 开关统一用主题主色，不用 Mochi 默认的 iOS 绿，和整套蓝色强调保持一致。 */
@Composable
fun primarySwitchColors(): MochiSwitchColors = MochiSwitchDefaults.colors(
    checkedTrack = MochiTheme.colorScheme.primary,
)

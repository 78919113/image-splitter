package com.doubao.imagesplitter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListIconTile
import ui.feice.mochi.theme.MochiTheme

/**
 * 首页：5 张大功能卡，先选功能再进对应页。
 * tab 序号直接复用 SplitterScreen.kt 里的 TAB_CUT..TAB_INSPECT（已改成 internal），
 * 不要在这里另写一套序号，改一处就两边一起变。
 * 图标名只用项目里已有的 lucide 名（scissors / sparkles / wand-sparkles / layers / pipette），
 * 副标题文案和 SplitterScreen 的 TAB_SUBTITLES 是同一套。
 */
private data class HomeEntry(
    val tab: Int,
    val icon: String,
    val title: String,
    val subtitle: String,
)

private val HOME_ENTRIES = listOf(
    HomeEntry(
        tab = TAB_CUT,
        icon = "scissors",
        title = "图片分割",
        subtitle = "原像素无损切分 · 对半 / 多刀 / 宫格 / 定高",
    ),
    HomeEntry(
        tab = TAB_SUPER_RES,
        icon = "sparkles",
        title = "AI 超分",
        subtitle = "三个本地 ONNX 模型 · 全程离线",
    ),
    HomeEntry(
        tab = TAB_CUTOUT,
        icon = "wand-sparkles",
        title = "AI 抠图",
        subtitle = "本地 isnet / u2netp · 导出透明 PNG",
    ),
    HomeEntry(
        tab = TAB_STITCH,
        icon = "layers",
        title = "拼接与格式",
        subtitle = "多图拼接 · 网格模板 · 格式转换",
    ),
    HomeEntry(
        tab = TAB_INSPECT,
        icon = "pipette",
        title = "取色与信息",
        subtitle = "原图取色 · 主色色板 · EXIF 体检",
    ),
)

@Composable
fun HomeTab(onSelectTab: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HOME_ENTRIES.forEach { entry ->
            HomeCard(entry = entry, onClick = { onSelectTab(entry.tab) })
        }
        Hint(text = "点一张卡进入对应功能；底栏也可以直接切换，左上角箭头回首页。")
    }
}

/**
 * 大功能卡：整张卡可点（MochiSurface onClick，和选图卡 PickImageCard 同一写法）。
 * 切图是主功能，图标底用主色；其余四张用主色容器，视觉上主次分明但还是同一套配色。
 * 没放右箭头：chevron-right 这个图标名在项目里没出现过，不凭空猜，卡片本身可点已足够明显。
 */
@Composable
private fun HomeCard(entry: HomeEntry, onClick: () -> Unit) {
    val colors = MochiTheme.colorScheme
    MochiSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Ui.CardPadH, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Ui.Gap),
        ) {
            MochiListIconTile(
                containerColor = if (entry.tab == TAB_CUT) colors.primary else colors.primaryContainer,
                contentColor = if (entry.tab == TAB_CUT) colors.onPrimary else colors.onPrimaryContainer,
                size = 56.dp,
                cornerRadius = 16.dp,
            ) {
                MochiLucideIcon(name = entry.icon, size = 28.dp, contentDescription = null)
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.title,
                    style = MochiTheme.textStyles.headlineSmall,
                    color = colors.onSurface,
                )
                Text(
                    text = entry.subtitle,
                    style = MochiTheme.textStyles.subhead,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                )
            }
        }
    }
}

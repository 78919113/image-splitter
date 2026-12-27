package com.doubao.imagesplitter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIntensitySlider
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListIconTile
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

/**
 * 主题设置页：单独成页，只放主题相关开关，功能页签里不再混排。
 * 所有改动即时生效（根主题由 AppTheme 按这些值重建）。
 */
@Composable
fun ThemeSettingsScreen(
    settings: AppThemeSettings,
    onSettingsChange: (AppThemeSettings) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val scrollState = remember { ScrollState(0) }

    MochiLargeTitleScaffold(
        title = "主题设置",
        subtitle = "液态玻璃底栏、配色来源与外观切换",
        scrollState = scrollState,
        navigationIcon = {
            HeaderIconButton(onClick = onBack, name = "chevron-left", description = "返回")
        },
    ) {
        FamilySection(settings = settings, onSettingsChange = onSettingsChange)
        AppearanceSection(settings = settings, onSettingsChange = onSettingsChange)
        if (settings.family == ThemeFamily.M3) {
            PaletteSection(settings = settings, onSettingsChange = onSettingsChange)
        } else {
            IosPaletteNoteSection()
        }
        GlassSection(settings = settings, onSettingsChange = onSettingsChange)
        ResetSection(onReset = onReset)
    }
}

@Composable
private fun FamilySection(
    settings: AppThemeSettings,
    onSettingsChange: (AppThemeSettings) -> Unit,
) {
    MochiListSection(
        header = "风格",
        footer = when (settings.family) {
            ThemeFamily.IOS -> "iOS：MochiIosTheme，系统语义色板 + 液态玻璃，外观最接近原生 iOS。"
            ThemeFamily.M3 -> "M3：Material 3 配色，可用壁纸取色或自定义种子色，适合想按自己喜好换整机配色的场景。"
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MochiSegmentedControl(
                selectedIndex = settings.family.ordinal,
                onSelect = { index ->
                    onSettingsChange(settings.copy(family = ThemeFamily.entries[index]))
                },
                items = persistentListOf(*ThemeFamily.entries.map { it.label }.toTypedArray()),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun IosPaletteNoteSection() {
    MochiListSection(
        header = "配色",
        footer = "切到 M3 风格后，这里会出现壁纸取色、主题色种子与配色风格。",
    ) {
        MochiListRow(
            title = "iOS 系统色板",
            subtitle = "系统蓝、分组背景、玻璃面色都由 MochiIosTheme 提供，不开放种子色",
        )
    }
}

@Composable
private fun AppearanceSection(
    settings: AppThemeSettings,
    onSettingsChange: (AppThemeSettings) -> Unit,
) {
    val colors = MochiTheme.colorScheme

    MochiListSection(
        header = "外观",
        footer = "跟随系统时按手机深浅色自动切换；深色纯黑会把深色背景压到 #000，OLED 更省电。",
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MochiSegmentedControl(
                selectedIndex = settings.appearance.ordinal,
                onSelect = { index ->
                    onSettingsChange(settings.copy(appearance = AppearanceMode.entries[index]))
                },
                items = persistentListOf(*AppearanceMode.entries.map { it.label }.toTypedArray()),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        MochiListRow(
            title = "深色纯黑",
            subtitle = "仅深色模式生效",
            leading = {
                MochiListIconTile(
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                ) {
                    MochiLucideIcon(name = "moon", size = 19.dp, contentDescription = null)
                }
            },
            trailing = {
                MochiSwitch(
                    colors = primarySwitchColors(),
                    checked = settings.pureBlackDark,
                    onCheckedChange = { checked -> onSettingsChange(settings.copy(pureBlackDark = checked)) },
                )
            },
            onClick = { onSettingsChange(settings.copy(pureBlackDark = !settings.pureBlackDark)) },
        )
    }
}

@Composable
private fun PaletteSection(
    settings: AppThemeSettings,
    onSettingsChange: (AppThemeSettings) -> Unit,
) {
    val colors = MochiTheme.colorScheme
    val dynamic = settings.paletteMode == PaletteMode.DYNAMIC
    val customEnabled = settings.paletteMode == PaletteMode.CUSTOM

    MochiListSection(
        header = "配色",
        footer = when (settings.paletteMode) {
            PaletteMode.DYNAMIC -> "壁纸取色按 Android 12+ 的动态配色生成整套色板，需要系统支持；低版本会自动回退。"
            else -> "自定义色用下方种子色生成整套色板，配色风格与对比度同样生效。"
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MochiSegmentedControl(
                selectedIndex = if (dynamic) 0 else 1,
                onSelect = { index ->
                    onSettingsChange(
                        settings.copy(paletteMode = if (index == 0) PaletteMode.DYNAMIC else PaletteMode.CUSTOM),
                    )
                },
                items = persistentListOf("壁纸取色", "自定义色"),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "主题色",
                    style = MochiTheme.textStyles.body,
                    color = if (customEnabled) colors.onSurface else colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = seedHex(settings.seedColor),
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val seedRgb = (settings.seedColorArgb and 0xFFFFFF).toInt()
                SeedColorPresets.forEach { color ->
                    val selected = (color.toArgb() and 0xFFFFFF) == seedRgb
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (customEnabled) color else color.copy(alpha = 0.35f))
                            .then(
                                if (selected && customEnabled) {
                                    Modifier.border(2.dp, colors.onSurface, CircleShape)
                                } else {
                                    Modifier.border(0.5.dp, colors.onSurfaceVariant.copy(alpha = 0.35f), CircleShape)
                                },
                            )
                            .clickable(enabled = customEnabled) {
                                if (customEnabled) {
                                    onSettingsChange(
                                        settings.copy(
                                            seedColorArgb = color.toArgbLong(),
                                            paletteMode = PaletteMode.CUSTOM,
                                        ),
                                    )
                                }
                            },
                    )
                }
            }

            Text(
                text = "配色风格",
                style = MochiTheme.textStyles.body,
                color = if (customEnabled) colors.onSurface else colors.onSurfaceVariant,
            )

            MochiSegmentedControl(
                selectedIndex = settings.paletteStyle.ordinal,
                onSelect = { index ->
                    onSettingsChange(settings.copy(paletteStyle = PaletteStyleOption.entries[index]))
                },
                items = persistentListOf(*PaletteStyleOption.entries.map { it.label }.toTypedArray()),
                enabled = customEnabled,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "对比度",
                    style = MochiTheme.textStyles.body,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (settings.family == ThemeFamily.IOS) {
                        if (settings.contrast >= 0.5f) "增强" else "标准"
                    } else {
                        "${(settings.contrast * 100).roundToInt()}%"
                    },
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                )
            }

            MochiIntensitySlider(
                value = settings.contrast,
                onValueChange = { value -> onSettingsChange(settings.copy(contrast = value)) },
                detent = null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GlassSection(
    settings: AppThemeSettings,
    onSettingsChange: (AppThemeSettings) -> Unit,
) {
    val colors = MochiTheme.colorScheme

    MochiListSection(
        header = "液态玻璃",
        footer = "玻璃要看到背后的内容才有质感：底栏和卡片会实时取景页面内容，关闭后改成纯色材质。",
    ) {
        MochiListRow(
            title = "玻璃材质",
            subtitle = if (settings.glass) "栏、卡片与控件都用液态玻璃" else "全部改成纯色材质",
            leading = {
                MochiListIconTile(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ) {
                    MochiLucideIcon(name = "layers", size = 19.dp, contentDescription = null)
                }
            },
            trailing = {
                MochiSwitch(
                    colors = primarySwitchColors(),
                    checked = settings.glass,
                    onCheckedChange = { checked -> onSettingsChange(settings.copy(glass = checked)) },
                )
            },
            onClick = { onSettingsChange(settings.copy(glass = !settings.glass)) },
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Ui.CardPadH, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
        ) {
            MochiSegmentedControl(
                selectedIndex = settings.glassStyle.ordinal,
                onSelect = { index ->
                    onSettingsChange(settings.copy(glassStyle = GlassStyleOption.entries[index]))
                },
                items = persistentListOf(*GlassStyleOption.entries.map { it.label }.toTypedArray()),
                enabled = settings.glass,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "标准适合底栏，厚实透出的背景更少，磨砂是原地高斯模糊的另一种质感。",
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant,
            )
        }

        MochiListRow(
            title = "顶栏模糊",
            subtitle = "滚动到边缘时顶栏的模糊与渐变",
            leading = {
                MochiListIconTile(
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                ) {
                    MochiLucideIcon(name = "sparkles", size = 19.dp, contentDescription = null)
                }
            },
            trailing = {
                MochiSwitch(
                    colors = primarySwitchColors(),
                    checked = settings.blur,
                    onCheckedChange = { checked -> onSettingsChange(settings.copy(blur = checked)) },
                )
            },
            onClick = { onSettingsChange(settings.copy(blur = !settings.blur)) },
        )
    }
}

@Composable
private fun ResetSection(onReset: () -> Unit) {
    val colors = MochiTheme.colorScheme
    Spacer(modifier = Modifier.height(4.dp))
    MochiListSection(header = "恢复") {
        MochiListRow(
            title = "恢复默认主题",
            subtitle = "iOS 原生色 · 跟随系统 · 标准玻璃",
            leading = {
                MochiListIconTile(
                    containerColor = colors.surfaceContainerHigh,
                    contentColor = colors.onSurface,
                ) {
                    MochiLucideIcon(name = "palette", size = 19.dp, contentDescription = null)
                }
            },
            trailing = {
                MochiButton(onClick = onReset, style = MochiButtonStyle.Tonal) {
                    Text("重置")
                }
            },
            onClick = onReset,
        )
    }
    Spacer(modifier = Modifier.height(24.dp))
}

/** Color → 0x00RRGGBB 之外的完整 ARGB Long，方便存 SharedPreferences。 */
private fun Color.toArgbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL

package com.doubao.imagesplitter.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import ui.feice.mochi.ios.MochiIosTheme
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiScrollEdge
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.PaletteStyle
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.theme.mochiGlassMaterials

/** 明暗模式；对应 ThemeController 的 ColorSchemeMode 前三个值。 */
enum class AppearanceMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    fun staticMode(): ColorSchemeMode = when (this) {
        SYSTEM -> ColorSchemeMode.System
        LIGHT -> ColorSchemeMode.Light
        DARK -> ColorSchemeMode.Dark
    }

    fun monetMode(): ColorSchemeMode = when (this) {
        SYSTEM -> ColorSchemeMode.MonetSystem
        LIGHT -> ColorSchemeMode.MonetLight
        DARK -> ColorSchemeMode.MonetDark
    }
}

/** 主题风格：iOS（MochiIosTheme，系统语义色 + 液态玻璃）或 M3（MochiTheme + ThemeController）。 */
enum class ThemeFamily(val label: String) {
    IOS("iOS"),
    M3("M3"),
}

/** 配色来源：iOS 系统语义色 / Android 壁纸取色 / 自定义种子色。 */
enum class PaletteMode(val label: String) {
    IOS("iOS 原生色"),
    DYNAMIC("壁纸取色"),
    CUSTOM("自定义色"),
}

/** 玻璃档位，直接映射组件库的 MochiGlass。 */
enum class GlassStyleOption(val label: String) {
    REGULAR("标准"),
    THICK("厚实"),
    FROSTED("磨砂");

    val material: MochiGlass
        get() = when (this) {
            REGULAR -> MochiGlassDefaults.Regular
            THICK -> MochiGlassDefaults.Thick
            FROSTED -> MochiGlass(style = MochiGlassStyle.Frosted)
        }
}

/** 可选的配色风格（PaletteStyle 里对普通用户最直观的四档）。 */
enum class PaletteStyleOption(val label: String, val style: PaletteStyle) {
    TONAL_SPOT("淡雅", PaletteStyle.TonalSpot),
    EXPRESSIVE("活泼", PaletteStyle.Expressive),
    VIBRANT("鲜艳", PaletteStyle.Vibrant),
    NEUTRAL("中性", PaletteStyle.Neutral),
}

/** 主题种子色预设。 */
val SeedColorPresets: List<Color> = listOf(
    Color(0xFF007AFF), // 系统蓝
    Color(0xFF34C759), // 绿
    Color(0xFF2B6A5A), // 青绿（组件库默认种子）
    Color(0xFF7C4DFF), // 紫
    Color(0xFFFF2D55), // 粉红
    Color(0xFFFF6B3D), // 珊瑚
    Color(0xFFFFCC00), // 黄
    Color(0xFF8E8E93), // 石墨
)

data class AppThemeSettings(
    val family: ThemeFamily = ThemeFamily.IOS,
    val appearance: AppearanceMode = AppearanceMode.SYSTEM,
    val paletteMode: PaletteMode = PaletteMode.IOS,
    val seedColorArgb: Long = 0xFF007AFF,
    val paletteStyle: PaletteStyleOption = PaletteStyleOption.TONAL_SPOT,
    val contrast: Float = 0f,
    val pureBlackDark: Boolean = false,
    val glass: Boolean = true,
    val blur: Boolean = false,
    val glassStyle: GlassStyleOption = GlassStyleOption.REGULAR,
) {
    val seedColor: Color get() = Color(seedColorArgb)
}

/** 主题设置持久化：改一项就存盘，下次启动沿用。 */
class ThemePreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("mochi_theme", Context.MODE_PRIVATE)

    var settings by mutableStateOf(load())
        private set

    fun update(transform: (AppThemeSettings) -> AppThemeSettings) {
        apply(transform(settings))
    }

    fun apply(next: AppThemeSettings) {
        settings = next
        prefs.edit()
            .putString(KEY_FAMILY, next.family.name)
            .putString(KEY_APPEARANCE, next.appearance.name)
            .putString(KEY_PALETTE, next.paletteMode.name)
            .putLong(KEY_SEED, next.seedColorArgb)
            .putString(KEY_STYLE, next.paletteStyle.name)
            .putFloat(KEY_CONTRAST, next.contrast)
            .putBoolean(KEY_PURE_BLACK, next.pureBlackDark)
            .putBoolean(KEY_GLASS, next.glass)
            .putBoolean(KEY_BLUR, next.blur)
            .putString(KEY_GLASS_STYLE, next.glassStyle.name)
            .apply()
    }

    fun reset() {
        apply(AppThemeSettings())
    }

    private fun load(): AppThemeSettings {
        // 一次性迁移：液态玻璃底栏的背景模糊用 RuntimeShader 每帧算，是整机卡顿的大头。
        // 老配置里 blur=true 的，这里只关掉一次；用户之后仍可在主题设置里重新打开。
        if (!prefs.getBoolean("perf_migrated_blur_off", false)) {
            prefs.edit().putBoolean(KEY_BLUR, false).putBoolean("perf_migrated_blur_off", true).apply()
        }
        fun enumOf(name: String?, fallback: String) = name ?: fallback
        return AppThemeSettings(
            family = runCatching {
                ThemeFamily.valueOf(enumOf(prefs.getString(KEY_FAMILY, null), ThemeFamily.IOS.name))
            }.getOrDefault(ThemeFamily.IOS),
            appearance = runCatching {
                AppearanceMode.valueOf(enumOf(prefs.getString(KEY_APPEARANCE, null), AppearanceMode.SYSTEM.name))
            }.getOrDefault(AppearanceMode.SYSTEM),
            paletteMode = runCatching {
                PaletteMode.valueOf(enumOf(prefs.getString(KEY_PALETTE, null), PaletteMode.IOS.name))
            }.getOrDefault(PaletteMode.IOS),
            seedColorArgb = prefs.getLong(KEY_SEED, 0xFF007AFF),
            paletteStyle = runCatching {
                PaletteStyleOption.valueOf(enumOf(prefs.getString(KEY_STYLE, null), PaletteStyleOption.TONAL_SPOT.name))
            }.getOrDefault(PaletteStyleOption.TONAL_SPOT),
            contrast = prefs.getFloat(KEY_CONTRAST, 0f).coerceIn(0f, 1f),
            pureBlackDark = prefs.getBoolean(KEY_PURE_BLACK, false),
            glass = prefs.getBoolean(KEY_GLASS, true),
            blur = prefs.getBoolean(KEY_BLUR, false),
            glassStyle = runCatching {
                GlassStyleOption.valueOf(enumOf(prefs.getString(KEY_GLASS_STYLE, null), GlassStyleOption.REGULAR.name))
            }.getOrDefault(GlassStyleOption.REGULAR),
        )
    }

    private companion object {
        const val KEY_FAMILY = "family"
        const val KEY_APPEARANCE = "appearance"
        const val KEY_PALETTE = "palette"
        const val KEY_SEED = "seed"
        const val KEY_STYLE = "style"
        const val KEY_CONTRAST = "contrast"
        const val KEY_PURE_BLACK = "pure_black"
        const val KEY_GLASS = "glass"
        const val KEY_BLUR = "blur"
        const val KEY_GLASS_STYLE = "glass_style"
    }
}

/**
 * 根主题：iOS 原生色走 [MochiIosTheme]（系统语义色 + 液态玻璃）；
 * M3 走 [MochiTheme] + [ThemeController]（Monet 壁纸取色 / 种子色 + 配色风格 + 对比度）。
 * 两种分支共用同一套 Mochi 组件，所以页面代码不用感知当前风格。
 */
@Composable
fun AppTheme(settings: AppThemeSettings, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val isDark = settings.appearance.isDark(systemDark)
    val materials: MochiMaterials = remember(settings.glass, settings.blur, settings.glassStyle) {
        val edge = if (settings.blur) MochiScrollEdge.Default else null
        if (settings.glass) {
            mochiGlassMaterials(glass = settings.glassStyle.material, scrollEdge = edge)
        } else {
            MochiMaterials(scrollEdge = edge)
        }
    }

    when (settings.family) {
        ThemeFamily.IOS -> MochiIosTheme(
            isDark = isDark,
            highContrast = settings.contrast >= 0.5f,
            pureBlackDark = settings.pureBlackDark,
            glass = settings.glass,
            blur = settings.blur,
            glassMaterial = settings.glassStyle.material,
            materials = materials,
        ) {
            content()
        }

        ThemeFamily.M3 -> {
            // M3 分支：壁纸取色用 Monet* 模式，自定义色（以及从 iOS 切过来的旧配置）用带种子色的静态模式。
            val controller = remember(
                settings.appearance,
                settings.paletteMode,
                settings.seedColorArgb,
                settings.paletteStyle,
                settings.contrast,
                settings.pureBlackDark,
            ) {
                ThemeController(
                    colorSchemeMode = if (settings.paletteMode == PaletteMode.DYNAMIC) {
                        settings.appearance.monetMode()
                    } else {
                        settings.appearance.staticMode()
                    },
                    keyColor = settings.seedColor,
                    paletteStyle = settings.paletteStyle.style,
                    contrastLevel = settings.contrast.toDouble(),
                    pureBlackDark = settings.pureBlackDark,
                )
            }
            MochiTheme(controller = controller, materials = materials) {
                content()
            }
        }
    }
}

/** 给主题设置页用的 HEX 文案。 */
fun seedHex(color: Color): String = String.format(java.util.Locale.US, "#%06X", color.toArgb() and 0xFFFFFF)

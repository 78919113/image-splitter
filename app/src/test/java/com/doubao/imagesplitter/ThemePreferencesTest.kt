package com.doubao.imagesplitter

import android.content.Context
import com.doubao.imagesplitter.ui.AppearanceMode
import com.doubao.imagesplitter.ui.AppThemeSettings
import com.doubao.imagesplitter.ui.GlassStyleOption
import com.doubao.imagesplitter.ui.PaletteMode
import com.doubao.imagesplitter.ui.PaletteStyleOption
import com.doubao.imagesplitter.ui.ThemePreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 主题设置的持久化：默认值、写盘后被新实例读回、坏数据回退、重置。
 * 主题只影响外观，出问题不该连累功能页，所以容错路径也要锁住。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ThemePreferencesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("mochi_theme", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun defaultsAreIosSystemWithStandardGlass() {
        val settings = ThemePreferences(context).settings

        assertEquals(AppearanceMode.SYSTEM, settings.appearance)
        assertEquals(PaletteMode.IOS, settings.paletteMode)
        assertEquals(PaletteStyleOption.TONAL_SPOT, settings.paletteStyle)
        assertEquals(GlassStyleOption.REGULAR, settings.glassStyle)
        assertEquals(0xFF007AFFL, settings.seedColorArgb)
        assertEquals(0f, settings.contrast, 0.0001f)
        assertFalse(settings.pureBlackDark)
        assertTrue(settings.glass)
        // 背景模糊默认关：玻璃底栏的 RuntimeShader 每帧算，是卡顿大头，用户可在设置里再打开
        assertFalse(settings.blur)
    }

    @Test
    fun appliedSettingsSurviveNewInstance() {
        val changed = AppThemeSettings(
            appearance = AppearanceMode.DARK,
            paletteMode = PaletteMode.CUSTOM,
            seedColorArgb = 0xFF7C4DFF,
            paletteStyle = PaletteStyleOption.VIBRANT,
            contrast = 0.42f,
            pureBlackDark = true,
            glass = false,
            blur = false,
            glassStyle = GlassStyleOption.FROSTED,
        )
        ThemePreferences(context).apply(changed)

        val reloaded = ThemePreferences(context).settings
        assertEquals(changed, reloaded)
    }

    @Test
    fun corruptEnumNamesFallBackToDefaults() {
        context.getSharedPreferences("mochi_theme", Context.MODE_PRIVATE).edit()
            .putString("appearance", "NOT_A_MODE")
            .putString("palette", "NOT_A_PALETTE")
            .putString("style", "NOT_A_STYLE")
            .putString("glass_style", "NOT_A_GLASS")
            .putFloat("contrast", 9.5f)
            .commit()

        val settings = ThemePreferences(context).settings
        assertEquals(AppearanceMode.SYSTEM, settings.appearance)
        assertEquals(PaletteMode.IOS, settings.paletteMode)
        assertEquals(PaletteStyleOption.TONAL_SPOT, settings.paletteStyle)
        assertEquals(GlassStyleOption.REGULAR, settings.glassStyle)
        assertEquals(1f, settings.contrast, 0.0001f)
    }

    @Test
    fun resetRestoresDefaults() {
        ThemePreferences(context).apply(
            AppThemeSettings(appearance = AppearanceMode.LIGHT, paletteMode = PaletteMode.DYNAMIC, glass = false),
        )

        val preferences = ThemePreferences(context)
        preferences.reset()

        assertEquals(AppThemeSettings(), preferences.settings)
        assertEquals(AppThemeSettings(), ThemePreferences(context).settings)
    }
}

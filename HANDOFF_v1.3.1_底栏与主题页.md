# HANDOFF v1.3.1 —— 液态玻璃底栏 + 主题设置页

本版在 v1.3.0 的稳定基准上只改界面外壳，切图 / 超分 / 抠图 / 拼接 / 取色五套引擎和导出逻辑一行未动。

## 1. 界面结构变化

| 项目 | v1.3.0 | v1.3.1 |
| --- | --- | --- |
| 页签切换 | 顶部 `MochiTabRow(scrollable = true)` | 底部 `MochiTabBar`（材质为液态玻璃，`ui.feice.mochi.basic.MochiTabBar`） |
| 页签表现形式 | 文字胶囊 | 图标 + 文字（scissors / sparkles / wand-sparkles / layers / pipette） |
| 主题入口 | 无 | 右上角 `palette` 按钮 → 独立「主题设置」页 |
| 根主题 | 固定 `MochiIosTheme(pureBlackDark = false)` | `AppTheme(settings)`：iOS 原生色 / 壁纸取色 / 自定义色三分支，可切明暗、纯黑、玻璃、模糊 |

`SplitterScreen.kt` 现在的层级：

```
Box(fillMaxSize)
├── CompositionLocalProvider(LocalMochiBackdrop provides backdrop)
│   └── MochiLargeTitleScaffold(modifier = Modifier.mochiBackdropSource(backdrop)) { 五个页签 + Spacer(88dp) }
├── MochiTabBar(selectedIndex, onSelect, items = TAB_ITEMS, backdrop = backdrop, align = BottomCenter)
└── MochiToastHost
```

- 底栏浮在内容之上，`Spacer(88.dp)` 保证最后一组卡片能滚出玻璃栏外（底栏自身处理导航栏 inset）。
- 玻璃要「看到」背后的内容，必须同时给三件东西：`rememberMochiBackdrop(colorScheme.background)`、`Modifier.mochiBackdropSource(backdrop)`、`LocalMochiBackdrop` / `backdrop` 参数。缺任一项底栏就退回纯色 fallback。
- 主题设置页打开时整屏替换（`showThemeSettings` + `BackHandler`），不再显示底栏。

## 2. 主题模型（`ui/ThemeSettings.kt`）

```kotlin
data class AppThemeSettings(
    val appearance: AppearanceMode,      // 跟随系统 / 浅色 / 深色
    val paletteMode: PaletteMode,        // IOS / DYNAMIC / CUSTOM
    val seedColorArgb: Long,             // 8 个预设种子色
    val paletteStyle: PaletteStyleOption,// 淡雅 / 活泼 / 鲜艳 / 中性（PaletteStyle 四档）
    val contrast: Float,                 // 0..1，强度条无吸附
    val pureBlackDark: Boolean,
    val glass: Boolean,
    val blur: Boolean,
    val glassStyle: GlassStyleOption,    // 标准 / 厚实 / 磨砂（MochiGlass Regular/Thick/Frosted）
)
```

`ThemePreferences` 用 SharedPreferences（`mochi_theme`）逐项存盘，改一个开关立即写盘并触发重组。

`AppTheme(settings)` 的分支：

- `PaletteMode.IOS` → `MochiIosTheme(isDark, highContrast = contrast >= 0.5f, pureBlackDark, glass, blur, glassMaterial, materials)`。**`MochiIosTheme` 不接受 `ThemeController`**，所以 iOS 原生色下种子色与配色风格灰置（UI 里 `enabled = false`）。
- `PaletteMode.DYNAMIC` → `MochiTheme(ThemeController(colorSchemeMode = MonetSystem/MonetLight/MonetDark, ...))`，壁纸取色，Android 12+ 生效。
- `PaletteMode.CUSTOM` → `MochiTheme(ThemeController(colorSchemeMode = System/Light/Dark, keyColor = seedColor, paletteStyle, contrastLevel = contrast, pureBlackDark))`。
- 玻璃开关两种分支都生效：开 = `mochiGlassMaterials(glassStyle.material, scrollEdge = blur ? Default : null)`；关 = `MochiMaterials(scrollEdge = ...)`（`bar` 为 null 即纯色材质，`MochiTabBar` 会自动走纯色标签栏分支）。

功能页的布局代码只读 `MochiTheme.colorScheme` / `MochiTheme.textStyles`，因此三分支下都不用改。

## 3. 主题设置页（`ui/ThemeSettingsScreen.kt`）

`MochiLargeTitleScaffold(title = "主题设置", navigationIcon = 返回)`，四组 `MochiListSection`：

1. **外观**：`MochiSegmentedControl` 三档 + 「深色纯黑」`MochiSwitch` 行。
2. **配色**：`MochiSegmentedControl` 三档（iOS 原生色 / 壁纸取色 / 自定义色）+ 8 个种子色圆点（非自定义时降透明度且不可点）+ 「配色风格」四档 + 「对比度」`MochiIntensitySlider(detent = null)`。
3. **液态玻璃**：玻璃开关行 + 三档玻璃样式 + 顶栏模糊开关。
4. **恢复**：一键重置为默认（iOS 原生色 · 跟随系统 · 标准玻璃）。

页脚文案随当前配色来源变化，说明各自的生效范围（例如 iOS 原生色不接受种子色）。

## 4. 版本与构建

- `versionCode = 8`，`versionName = "1.3.1"`（区别于已交付的 v1.3.0 包，安装会直接覆盖升级）。
- 构建命令不变：`./gradlew testDebugUnitTest assembleDebug`。
- 单元测试未新增也未删除，仍是 6 个 suite / 40 个用例（切分矩形规划、颜色 HEX 与主色、抠图蒙版数学、目标体积二分、超分数学、EXIF）。

## 5. 已知限制

- 壁纸取色依赖 Android 12+ 的动态配色，低版本由组件库回退。
- 磨砂（Frosted）与厚实（Thick）玻璃在 Android 10–12L 走 GLES 路径，观感与 13+ 的 AGSL 略有差异。
- 底栏内容留白写死 88dp（`behavior` 默认高度 64dp + 24dp 余量），若后续把 `MochiTabBarDefaults.behavior(height = ...)` 调高需同步改这个 `Spacer`。

# HANDOFF v1.3.2 —— 风格切换 / 底栏尺寸 / 手拖对比 / 高清抠图模型

在 v1.3.1（液态玻璃底栏 + 主题设置页）上继续增量改，切图、超分、拼接、取色的引擎未动。

## 1. M3 / iOS 风格切换

- `AppThemeSettings` 新增 `family: ThemeFamily`（`IOS` / `M3`），存 SharedPreferences 的 `family` 键。
- `AppTheme` 分支从「配色来源」改为「风格」：
  - `ThemeFamily.IOS` → `MochiIosTheme(isDark, highContrast, pureBlackDark, glass, blur, glassMaterial, materials)`，色板是 iOS 系统语义色。
  - `ThemeFamily.M3` → `MochiTheme(controller = ThemeController(...), materials)`，壁纸取色走 `MonetSystem/MonetLight/MonetDark`，自定义色走 `System/Light/Dark` + `keyColor`。
- 主题设置页新增第一组「风格」分段控件；「配色」组只在 M3 下出现（壁纸取色 / 自定义色 二选一），iOS 下显示一行系统色板说明。
- 兼容旧配置：若存在 `paletteMode = IOS` 而风格被切成 M3，M3 分支把它当成自定义种子色处理，不会崩也不会显示错误色。

## 2. 底栏尺寸

`SplitterScreen` 里固定 `TAB_BAR_BEHAVIOR = MochiTabBarDefaults.behavior(height = 56.dp, itemWidth = 64.dp)`：

- 高度 64dp → 56dp；
- 每格 92dp → 64dp，5 格约 320dp + 内边距，窄屏下仍会被库钳到屏宽，宽屏下两侧留出更大边距，整体更像胶囊而不是贴满全宽的横条。
- 内容末尾留白同步 88dp → 80dp。要再调就改这两个数字（`TAB_BAR_BEHAVIOR` 与那条 `Spacer`）。

## 3. 超分前后对比：改用手拖分割线

`SuperResTab.BeforeAfterCompare`：

- 删掉下面那条 `MochiIntensitySlider`；
- 手势从 `detectDragGestures`（必须先拖出一段才响应）换成 `awaitEachGesture` + `awaitFirstDown`，**按下就跟手**，松手位置即最终分割线，点一下也能直接跳过去；
- 分割线中点加了一个白色圆形抓手（半径 13dp，带描边和两侧短横线），明确提示「这根线可以拖」。

切图页的切线仍然保留「预览图上直接拖 + 强度条精调 + 像素输入」三件套，两者互不影响。

## 4. 更好的抠图模型

- 新增 `MattingModel` 枚举：
  - `LIGHT`：`models/u2netp.onnx`，320×320，`normalizeByMax = true`（rembg 的 U2netpSession 口径，先除以本图最大亮度）。
  - `HIGH`（默认）：`models/isnet-general-use.onnx`，1024×1024，`normalizeByMax = false`（标准 /255）。模型从 rembg 官方 release 取，178,648,008 字节，producer `pytorch 1.13.1`，输入名 `input_image`。
- `CutoutEngine.cutout(..., model: MattingModel)`：输入尺寸、资产路径、归一化方式全部按模型走；蒙版仍用 `minMaxNormalize` + 双线性升采样 + `applyEdgeContrast` 写进透明 PNG，流式写行逻辑没变。
- `CutoutMath.toNormalizedTensor(pixels, out, size = INPUT_SIZE, normalizeByMax = true)` 向后兼容旧签名，原有 `CutoutMaskMathTest` 不用改。
- VM 增加 `cutoutModel`（默认 HIGH）与 `setCutoutModel`（换模型会清掉旧结果，避免拿旧模型的图对比新模型）；抠图页加「轻量 320 / 高清 1024」分段控件与模型说明。
- 新增 `MattingMathTest`（5 个用例）：模型元信息、两种归一化在亮图/暗图上的差异、NCHW-RGB 平面顺序。

## 5. 版本

`versionCode = 9`，`versionName = "1.3.2"`。因加入 170MB 的 isnet 模型，APK 体积从约 151MB 涨到约 320MB。

## 6. 待定：AI 生图

离线文生图需要主体模型（文本编码器 + UNet + VAE），最小可用的 SD-Turbo 级 ONNX 也要 700MB 上下，且手机 CPU 单张 512×512 约 1–3 分钟；这一步涉及体积/速度取舍，尚未实现。

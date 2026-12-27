# 图片分割 v1.8.0 —— UI 布局精修交接

> 目标：不换骨架（仍是 v1.4.2 的「大标题 + 卡片流 + 液态玻璃底栏」），只把这张壳打磨到「修图软件」的完成度。
> 本轮只动 UI 层，功能与引擎（无损切图、3 个 ONNX 超分、u2netp/isnet 抠图、拼接、取色体检、输出规格、批量队列）全部原样。

## 一、这轮到底改了什么

### 1. 统一标尺（新文件 `ui/UiKit.kt`）
之前"不精致"的根因是卡内手写值：`padding(16/12/10/18)`、按钮 36/34/40/48 混用、同一句说明既在卡内标签又在 footer 里重复。
现在全部走一套常量：

| 项 | 值 |
| --- | --- |
| 卡内左右 / 上下内边距 | 18dp / 16dp |
| 分组内间距 / 紧凑间距 | 14dp / 8dp |
| 卡片圆角 / 区块圆角 / 缩略图圆角 | 20 / 14 / 12 |
| 缩略图边长 | 54dp |
| 发丝线 | 1dp |

组件：`Modifier.cardContent()`、`ParamRow(label,value)`、`ValueText`（等宽数字）、`AccentValue`（主色胶囊）、`MiniLabel`、`Hint`、`PrimaryCta`、`SecondaryCta`、`ParamColumn`、`percent()`、`primarySwitchColors()`。

### 2. 预览台面
- 从"白底 + 竖图两侧一片惨白"改成**中性渐变台面**（`surfaceContainerHigh 30%` → `surfaceContainerHighest 18%`），图像圆角 16 + 1dp 描边居中。
- 台面下方固定一行元信息：左 `MiniLabel`（原图 / 超分输入 / 抠图输入），右 `1200 × 1600 px`。
- 切图页最大预览高度 220 → 300dp，抠图页 200 → 300dp，竖图明显变大。

### 3. 切图页
- 「当前图片」卡：54dp 缩略图 + 文件名 + 尺寸 + 紧凑「换一张」。
- 「切法预设」升级为标准分组（原来是一块裸控件），空态一句话 + 「存为预设」。
- 预览卡原来 `撤销 / 重做` 是压在图片上的浮钮（disabled 时像残影），**已移到图片下方一行**，右侧 `N 块` 胶囊。
- 「精确到像素」后面那个撑满全宽的「回到正中间」48dp 大块，改成右对齐 chip。
- 「本次计划」卡把两行裸文本（共 2 块… / 输出：PNG 无损）换成 `ParamRow`，块数用主色胶囊。
- 「输出规格」卡：三个开关的步进器从裸 `Box` 改成 `MiniLabel + 数值 + 步进器` 的一行；开关统一主色（原来用的是 Mochi 默认 iOS 绿，和整套蓝强调打架）；副标题去掉与数值重复的内容。
- 页脚说明、批量队列说明全部压到 1–2 行，不再被 `MochiListRow` 默认行数截成「…」。

### 4. 超分页
- 「模型说明」从卡内（夹在分段控件与倍率之间）移到 section footer，卡内只留：模型分段 → 倍率分段 → 「输出尺寸 2400 × 3200 px · 7.6 MP」参数行 → 主按钮。
- 去掉重复的「23 层重模型」红字，改成 footer 里一句。

### 5. 抠图页
- 同样把模型长说明移进 footer，并修掉 footer 拼接出的「。。」双句号。
- 「主体判反」提示改成一行 `Hint`。
- 「抠图说明」两条说明各压到两行内（原来 3 行会被省略号吃掉）。

### 6. 拼接 / 取色页
- 拼接页统一卡内边距与间距，网格列数用 `MochiStepper` 行内右对齐。
- 取色页去掉卡内「点图片任意位置取色」与 footer 的重复说明；主色空态从「一行字 + 一个 48dp 大按钮」改成 **一行字 + 「重新提取」chip**，有主色时才出现大按钮。

### 7. 顶栏与底栏
- 顶栏两钮分主次：选图 = 42dp 实心主色（圆角 14），主题 = 42dp 浅底 + 1dp 描边，不再是一颗"凭空浮着的图标"。
- 底栏仍是 Mochi 液态玻璃 `MochiTabBar`，`height = 62dp / itemWidth = 68dp`（411dp 屏左右各留 ~26dp）。
- 内容末尾空出 `tabBarHeight + 48dp`，最后一组卡片能完整滚出玻璃栏。

## 二、真实渲染（不是效果图）
`app/src/test/java/.../ui/RealScreensRenderTest.kt` 用 Robolectric + `GraphicsMode.NATIVE` 把真页面离屏画成 PNG，输出在 `app/build/previews/`：

`S1_cut.png`、`S1b_cut_lower.png`、`S1c_cut_bottom.png`、`S2_superres.png`、`S3_cutout.png`、`S4_stitch.png`、`S5_inspect.png`、`S6_cut_dark.png`、`S7_theme.png`。

要点：
- 必须 `AppTheme(AppThemeSettings(glass = false, blur = false))`（液态玻璃 RuntimeShader 在 CPU 离屏必崩）。
- 页签里可能存在常驻动画，`rule.mainClock.autoAdvance = false` 必须在 `setContent` **之前**设置，否则 `setContent` 内部等 idle 会 60s 超时（`AppNotIdleException`）。
- 加 `scroll` 参数（`ScrollState(1600/2500)`）可直接截到页面下半段。

## 三、构建
```bash
export JAVA_HOME=/home/user/build/env/jdk21
export ANDROID_HOME=/home/user/build/env/android-sdk
export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=/tmp/trust.jks -Djavax.net.ssl.trustStorePassword=changeit"
./gradlew testDebugUnitTest assembleDebug
```
- 本轮结果：**77 条测试全通过，0 失败**；`assembleDebug` 成功。
- 版本：versionCode **25** / versionName **1.8.0**；APK ≈ 302MB。

## 四、还没做的
1. 用户历史反馈里提到过、但本轮没排期的：抠图引擎重做（分块推理 + 羽化去色溢 + 人像/动漫专用模型，用来解决截图里那个 `Failed to allocate 178648024 byte` 的高清 1024 大图 OOM）、超分大图分块、结果管理与历史、批处理扩到超分/抠图、长按图标快捷方式、边框水印。
2. 文件名在「当前图片」卡里仍会按屏宽省略（`IMG_20261227_海边日落….jpg`），如果在意可改成两行或缩小字号。

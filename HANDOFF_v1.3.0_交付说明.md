# 图片分割 v1.3.0 交付说明（给下一个 AI / 维护者）

本文件记录 v1.3.0 相对 v1.2.0 稳定基准的增量改动。切图与无损导出的核心链路
（`ImageSplitter` / `ImageIo` / `PngStreamWriter`）没有推翻重写，只在必要处扩展。

## 版本与构建环境

| 项 | 值 |
| --- | --- |
| applicationId | `com.doubao.imagesplitter` |
| versionName / versionCode | `1.3.0` / `7` |
| compileSdk / targetSdk / minSdk | 36 / 36 / 29 |
| Kotlin / AGP | 2.3.21 / 8.13.2 |
| Compose BOM | 2026.02.00 |
| UI 组件库 | `io.github.feice11:mochi-compose:0.7.0`、`mochi-icons:0.7.0`、**新增 `mochi-ios:0.7.0`** |
| 推理 | `com.microsoft.onnxruntime:onnxruntime-android:1.30.0`（纯本地，无联网） |

本地构建（JDK 17）：

```bash
./gradlew testDebugUnitTest assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

## 源码结构（app/src/main/java/com/doubao/imagesplitter）

| 文件 | 职责 | 来源 |
| --- | --- | --- |
| `ImageSplitter.kt` | 尺寸/预览/方向矩阵、v1.2.0 对半切与 PNG 落盘 | v1.2.0 基准，未重写 |
| `ImageIo.kt` | 编码/保存/EXIF 摆正/`PngStreamWriter` 调用、`CompressionPlanner`、**`saveBitmapWithExactName`（本次补齐）** | v1.2.0 基准 + 草稿补完 |
| `SuperResolutionEngine.kt` | 分块 ONNX 超分、`PngStreamWriter`（`internal`，显式 `finish()`）、模型切换 | v1.2.0 基准 + v1.3.0 增补 |
| `MultiSplitEngine.kt` | `CutPlanner`（对半/多刀/宫格/定高）+ 区域解码导出与像素校验 | 草稿并入并修正 |
| `ImageInspector.kt` | 文件体检、EXIF/GPS、DPI、1×1 精确取色、精确区域裁切、`ColorMath` 主色 | 草稿并入并修正 |
| `CutoutEngine.kt` | U-2-Net 抠图、`CutoutMath`（归一化/插值/边缘硬度/Alpha 合成） | 草稿并入 |
| `ImageToolboxEngine.kt` | 多图无损拼接、格式转换（PNG/JPG/WebP 无损/有损 + 目标体积） | 草稿并入 |
| `SrModel.kt` | 三个 ONNX 模型的标题、描述、耗时标签 | 草稿并入 |
| `SplitterViewModel.kt` | 全部 UI 状态与任务编排（切图/超分/抠图/拼接/转换/取色） | 重写（旧 VM 字段已全部覆盖） |
| `ui/SplitterScreen.kt` | iOS 大标题骨架 + `MochiTabRow` 五页签 + 相册选择器 | 重写 |
| `ui/CutTab.kt` | 切图页：模式切换、可视切线拖动/增删、精确像素输入、计划摘要、结果分享 | 新增 |
| `ui/SuperResTab.kt` | 超分页：三模型、2×/4×、前后分割线对比、100% 原像素细节对照 | 新增 |
| `ui/CutoutTab.kt` | 抠图页：边缘硬度、棋盘格透明预览、透明 PNG 导出 | 新增 |
| `ui/StitchFormatTab.kt` | 拼接与格式页：横/竖拼接、间距、白/黑/透明底、四格式转换、按体积压缩 | 新增 |
| `ui/InspectTab.kt` | 取色与信息页：精选取色、HEX/RGB 复制、5 主色、体检与 GPS 提示 | 新增 |
| `ui/UiSupport.kt` | 分享/打开（按扩展名给 MIME）、剪贴板、棋盘格、进度行、空态卡片 | 新增 |
| `MainActivity.kt` | `MochiIosTheme(pureBlackDark = false)` + 边到边 + 选择器 | 重写 |

## 关键实现点

1. **原像素切分**：所有模式统一走 `CutPlanner` → `MultiSplitEngine`，
   `BitmapRegionDecoder` 只解码每块区域（`inScaled = false`、`inDensity/inTargetDensity = DENSITY_NONE`），
   失败才回退整图原像素解码；`saveOne` 校验 `bitmap.width/height` 严格等于目标矩形，不一致直接报错。
   对半切也走这条链路，`halfPosition` 失效时兜底到 `total/2`。
2. **奇数尺寸**：宫格用 `(i * total) / count` 取边界，块与块首尾相接、面积总和恒等于原图；
   多刀对切线做去重、排序、越界过滤；定高切按 `size - overlap` 步进，最后一段裁短。
3. **超分**：三模型共用同一分块流程（`TILE_INPUT=256`、`PAD_INPUT=32`），2× 由 4× 结果 2×2 均值合成；
   重模型（`real_esrgan_x4plus.onnx`）在 UI 上提示建议先试 2×。`PngStreamWriter` 保持 `internal`，
   每次写完都显式 `finish()`（内部校验行数完整）。
4. **100% 细节对照**：右侧按「设备像素 1:1」绘制超分裁切（`Canvas.drawImage(filterQuality = FilterQuality.None)`），
   因此右图是真 1:1；左侧取同区域 `1/scale` 的边长画到同一尺寸，天然是最近邻放大。
   Compose 的 `Image` 没有 `filterQuality` 参数，全部改用 `Canvas`。
5. **抠图**：`u2netp.onnx`，固定 320×320；`toNormalizedTensor` 先除以本图最大通道值再 mean/std 标准化，
   `minMaxNormalize` 归一化后 `applyEdgeContrast` 调边缘硬度（0 保留软蒙版），逐行写透明 PNG。
6. **体积压缩**：`CompressionPlanner.findBestQuality` 在 `[minQuality, maxQuality]` 内二分（上限 9 步），
   先测最低质量，不达标直接返回 `reachedTarget = false`。
7. **MIME**：分享/打开统一用 `ImageIo.mimeTypeFor(fileName)`，jpg/jpeg/webp/png 各归其位。
8. **离线**：Manifest 继续用 `tools:node="remove"` 移除 `INTERNET` 与 `ACCESS_NETWORK_STATE`，无上传逻辑。

## UI 约定

- 根主题 `ui.feice.mochi.ios.MochiIosTheme(pureBlackDark = false)`；
- 五个页签：切图 / 超分 / 抠图 / 拼接 / 取色，`MochiTabRow(scrollable = true)`，切页签时重置滚动位置；
- 所有连续可拖动控件都是 `ui.feice.mochi.basic.MochiIntensitySlider`（`detent = null`，值域固定 0f..1f，
  映射逻辑写在各页签内）；整数加减一律 `MochiStepper`。代码里已无 `Slider` / `MochiSlider`。

## 单元测试

`app/src/test/java/com/doubao/imagesplitter` 下全部使用 `@RunWith(RobolectricTestRunner::class)` +
`@Config(sdk = [34])`：

- `ImageSplitterTest`（v1.2.0 基准）
- `SuperResolutionTest`（v1.2.0 基准：NCHW 打包、PNG 流）
- `CutPlannerTest`：对半（奇宽/奇高/位置兜底）、多刀（重复/越界/乱序仍全覆盖）、
  3×3 与 7 列 5 行宫格（无重叠、无漏像素、面积总和 = 原图）、定高切（重叠步进、末段裁短）、摘要文案
- `ColorPaletteTest`：HEX 忽略 Alpha、主色按占比排序、透明像素跳过、纯色图、数量上限
- `CutoutMaskMathTest`：`minMaxNormalize`、双线性插值与越界钳制、边缘硬度端点、
  `toNormalizedTensor` 的 NCHW 通道布局、`withAlpha`
- `CompressionPlannerTest`：二分找最高质量、目标不可达、全段达标、平台型编码器、MIME 按扩展名、体积文案

## 已知限制

- `real_esrgan_x4plus.onnx`（约 67 MB、23 层）在手机上很慢，192–256px 一块可能数秒到十几秒；
  4× 输出上限最长边 12000、总量 6400 万像素。
- 抠图会先把原图限制在 3200 万像素内再出蒙版，超大图按比例缩小后逐行放回原尺寸。
- 拼接单次最多 20 张、输出上限 4800 万像素 / 边长 24000。
- 定高切最小段高 16px、重叠上限 `size - 16`。

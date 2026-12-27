# 项目交接说明（给接手的 AI / 开发者）

## 一、当前源码状态（重要，先读这里）
- `app/src/main/` 下的代码是**当前已实测稳定、可正常编译的 v1.2.0**（`versionCode = 6`），并已通过 8 个 Robolectric 单元测试（`ImageSplitterTest` 4 个 + `SuperResolutionTest` 4 个）。
- `app/src/main/assets/models/` 里**已经额外放好 4 个模型和许可证**（增加 assets 不影响 v1.2.0 编译）。
- `handoff_v1.3/` 里的 Kotlin 文件是**开始写但未编译完的 v1.3.0 草稿**，为了不影响基准工程编译，特意放在 `app/src` 外面。草稿已知问题：
  - `MultiSplitEngine.kt` 调用了 `ImageIo.saveBitmapWithExactName(...)`，这个方法还没在 `ImageIo.kt` 里实现。
  - 草稿用到了 `PngStreamWriter`（目前在 `SuperResolutionEngine.kt` 里为 `private` 内部类，且 `close()` 不会自动 `finish()`，需改为 `internal` 并显式调用 `finish()`）。
  - `ImageSplitter.orientationMatrix` 已是 `internal`，`savePng` 是 `private`（`ImageSplitter.kt` 内 public 方法有 `readDimensions`、`decodePreview`、`decodeWithBitmapFactory`、`applyOrientation`）。`SavedImagePart` 定义在 `ImageSplitter.kt`。
  - 请把 `handoff_v1.3/kotlin-draft/` 里的文件移回 `app/src/main/java/com/doubao/imagesplitter/` 并修好上述引用后再接入 ViewModel/UI。

## 二、绝对不能回退的历史修复（用户验收踩过的 3 个大坑）
1. **预解码失败**：`BitmapFactory.decodeStream` 在 `inJustDecodeBounds=true` 时本来就返回 `null`，原代码误判 `== null` 为预解码失败并提示“换一张图”。正确做法是检查 `options.outWidth > 0`（见现有 `ImageSplitter.readDimensions`）。
2. **切出来两块一粗一细/第二块只有 1px**：`BitmapFactory.Options` 的 `outHeight` 或 `Rect(left, top, right, bottom)` 参数写错（第二块误写 `width - splitAt` 当 bottom）。切分必须 `Bitmap.createBitmap(src, x, y, width, height)` 传宽高。
3. **高清图放进去变马赛克/糊**：
   - 必须设 `inScaled=false`、`inDensity=Bitmap.DENSITY_NONE`、`inTargetDensity=Bitmap.DENSITY_NONE`（防止 ImageDecoder 按 DPI 把 1600 DPI 图缩小到 0.6%）。
   - 切分导出必须用 `BitmapRegionDecoder` 按原像素区域解码并校验输出宽高严格等于目标像素（失败回退整图原像素解码），**不要用预览图去切**。
   - 预览显示必须 `.fillMaxSize()` / 正确 ContentScale 适配卡片，不要把 10000px 大图硬压进固定小像素容器再显示。

## 三、用户本轮要的完整功能清单（用户选 12345 全部 + 追加）
1. **超分前后拖动对比 + 100% 原像素细节放大查看**
2. **多刀自由切 + 宫格切（九宫格 / N×M）+ 长截图定高切**，保留现有无损对半切（位置可调）
3. **图上取色（复制 HEX/RGB）+ 提取主色色板 + 图片体检信息**（尺寸、DPI、文件大小、EXIF、是否含 GPS 隐私标记）
4. **本地离线 AI 抠图**（去背景、棋盘格透明预览、导出透明 PNG）
5. **横/竖无损多图拼接 + 格式转换（PNG / JPG / 无损 WebP / 有损 WebP）+ 按目标体积压缩**（有损格式二分找最高可用质量）
6. **超分模型 3 个可切换**（原轻量通用 + Anime6B 动漫专用 + x4plus 高清通用）
7. **UI 换 iOS 风格**：`MochiIosTheme`（来自 `mochi-ios:0.7.0`，见 `MOCHI_API_NOTES.md`）
8. **所有可拖动的滑块全部换成 `MochiIntensitySlider` 强度条**（不允许残留 `Slider` / `MochiSlider`；加减档位可用 `MochiStepper`）。

## 四、模型资产说明（全部已 Python onnxruntime 实测通过）
目录：`app/src/main/assets/models/`
1. `real_esrgan_general_x4v3.onnx`（约 4.8MB）：现有轻量模型，已在 `SuperResolutionEngine.kt` 跑通。
2. `real_esrgan_x4plus.onnx`（约 64MB）：官方 `RealESRGAN_x4plus.pth` 自导出（23 个 RRDB 块，PyTorch→ONNX 最大误差 ~1e-6，动态输入 H/W，原生 4×）。**重模型**：VM 4 线程 CPU 192×192 输入耗时约 10 秒，手机更慢，UI 必须提示“较慢/建议先试 2×”。
3. `realesrgan_x4plus_anime_6b.onnx`（约 18MB）：动漫专用 6 个 RRDB 块，原生 4×，动态输入，192×192 输入约 3 秒。权重来源 AMD HF 镜像（BSD-3 许可证已附）。
4. `u2netp.onnx`（4.4MB，MD5 `8e83ca70e441ab06c318d82300c84806`）：U-2-Net P 抠图模型，输入固定 `1×3×320×320`，输出取 `output[0][:,0,:,:]` 做 min-max 归一化再双线性放大回原尺寸。预处理：RGB 缩放 320×320，除以本图最大像素亮度后按 mean `(0.485,0.456,0.406)` / std `(0.229,0.224,0.225)` 标准化（NCHW）。许可证 Apache-2.0。
- 超分统一要点：3 个超分模型都是 RGB float32 `0..1`、NCHW、原生 4×。2× 可用模型 4× 输出做 2×2 区域均值（现有 `SuperResolutionEngine` 已实现）。输入名取 `session.inputNames.first()`，输出真实宽高读 `TensorInfo.shape`，**不要写死 512**。session 建议优先 XNNPACK + 4 线程并做预热，失败回退纯 CPU 4 线程；不要默认开 NNAPI（部分手机驱动 native 崩溃）。`PngStreamWriter` 流式逐行写 PNG 避免 OOM（用户原图可达上亿像素，现有保护：最长边 ≤12000、总像素 ≤6400 万）。

## 五、约束与签名
- 包名 `com.doubao.imagesplitter`，`compileSdk/targetSdk = 36`，`minSdk = 29`；保持签名证书 SHA-256 不变才能覆盖安装：`1a266984c8e4f282f51b7f0dc7000f749e69967a326dc399735f645d9040e2fb`（debug 签名文件在 `app/` 或 `~/.android/debug.keystore`，以工程 `build.gradle.kts` 实际 signingConfig 为准）。
- **保持纯离线，不加 `INTERNET` 权限**（`AndroidManifest.xml` 已用 `tools:node="remove"` 移除合并进来的网络权限）。
- 保存统一存到相册 `Pictures/图片分割`；分享 JPG/WebP 时 MIME 要按扩展名给 `image/jpeg` / `image/webp` / `image/png`，不能写死 `image/png`。
- 单元测试：`@RunWith(RobolectricTestRunner::class)` + `@Config(sdk = [34])`；测试内涉及 `android.graphics.Color.rgb` 必须加 Runner；`BitmapRegionDecoder.newInstance` 在 Robolectric 会抛异常，代码必须保留整图回退分支才能测过。

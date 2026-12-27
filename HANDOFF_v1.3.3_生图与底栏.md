# 图片分割 v1.3.3 改版说明（本地 AI 生图 + 底栏尺寸）

版本：versionCode 10 / versionName 1.3.3
基线：v1.3.2（301MB APK，49 个单测全过）

## 0. 这一版按用户「A 路线」实现：纯本地 ONNX 文生图

三条备选路线里用户选了 A（本地 ONNX SD）。没有选 B（云端 API）是因为那会破坏「纯离线、Manifest 移除 INTERNET」的硬约束。
SD 权重合计 1GB 级，不能塞进 APK，所以形态是 **APK 内置完整管线 + 用户自行导入一次权重**。

## 1. 新增：AI 生图页签（第 6 页）

### 1.1 分词（`ClipTokenizer.kt`，新增）
- `fromAssets(context)` 读 `assets/clip/vocab.json`（961KB）+ `assets/clip/merges.txt`（524KB），
  与 HF `openai/clip-vit-large-patch14` 同源；`tokenizer.json`（2.2MB）只用于离线核对，运行时不需要，已从 assets 删除。
- 流程与 HF `CLIPTokenizerFast` 一致：NFC 归一 → 空白折叠 → 小写 → CLIP 正则切词 → GPT-2 byte-level BPE。
- **踩坑记录**：末位符号一律补 `</w>`（含单字符词）。不补的话 `a`→64、`,`→11，正确值是 `a`→320、`,`→267。
- 输出固定 77 长：`BOS(49406)` + tokens（截断到 75） + `EOS(49407)` + 余位 `EOS` 填充。
- `ClipTokenizerTest` 7 条，期望值由 python `tokenizers` 直读 `tokenizer.json` 生成，逐 id 比对（含标点、大小写、空串）。

### 1.2 扩散引擎（`DiffusionEngine.kt`，新增）
- `DiffusionStore`：`filesDir/diffusion/sd/` 下的 `text_encoder.onnx` / `unet.onnx` / `vae_decoder.onnx`；
  `classify(fileName)` 按文件名里的 `text`/`unet`/`vae` 猜角色，`importFile(uri)` 复制并归类，`clear()` 清空。
- `DiffusionBundle`：三个 `OrtSession`，从**已解压的 filesDir 路径**加载（不走 assets，避免每次进内存都解压）。
- `DiffusionMath`：scaled_linear betas(0.00085→0.012，平方插值) / alphasCumprod / `timesteps(n)`（999→0 等间隔）/
  `sigma(alpha)` / `eulerStep` / `noise(seed,n)`（自写 xorshift+Box-Muller，保证同种子可复现）/ `toArgbChw` / `resolveInput`（输入名模糊匹配，兼容 diffusers 与 adieyal 两种导出）。
- `DiffusionEngine.generate()`：分词 → 文本塔出 cond / uncond（77×768）→ latent 随机初始化 × sigmaMax →
  UNet 循环 CFG（`eps = uncond + guidance × (cond - uncond)`）Euler 降噪 → VAE `/0.18215` 解码 → PNG。
- `DiffusionEngine.inspect()`：读三个会话的真实输入名/形状，把结论写进 `genModelNotes`，对不上会直接说明。
- `DiffusionMathTest` 8 条：beta 表首尾与中点、alpha 单调下降、timesteps 端点、sigma 单调性、Euler 确定性、噪声同种子可复现且均值≈0方差≈1、CHW→ARGB、输入名解析。

### 1.3 ViewModel（`SplitterViewModel` 内新增 gen* 状态）
`genModelReady/Checking/Notes`、`genPrompt`（默认 "a photo of a mountain lake at sunrise, highly detailed, cinematic lighting"）、
`genNegative`（默认排除 blurry/watermark）、`genSteps=20`、`genSize=512`、`genGuidance=7`、`genSeed=1986`、
`genRunning/Progress/ProgressText`、`genResult/genPreview/genNotes`；
方法 `refreshGenModel` / `importGenModel(uris)` / `setGen*` / `rerollGenSeed` / `startGenerate` / `cancelGenerate`。
生图在 `Dispatchers.Default` 上跑，进度按「步数」与「阶段」两段回报，取消走 `ensureActive()`。

### 1.4 UI（`ui/GenerateTab.kt`，新增）
- 模型未就绪：`MochiListSection` 列出三个预期文件名 + 「选择三个 onnx 模型文件」（`OpenMultipleDocuments`，`*/*`）+「重新检查」，
  并解释「权重 1GB 级不能进安装包」「必须英文提示词」「SD-Turbo 步数降到 1–4」。
- 就绪后：提示词 / 负向提示词 `MochiTextField`（多行）；尺寸 `MochiSegmentedControl` 256/384/512；
  步数 `MochiStepper`（1..40）；引导强度 `MochiIntensitySlider(detent = null)`（映射 1f + v×11 → 1..12）；
  种子行 + 「换一个」；「开始生图」按钮 → 运行中换成 `ProgressRow`（可取消）。
- 结果：320dp 预览（Canvas `drawImage`）+ 打开 / 分享（MIME 按扩展名，沿用 `ImageIo.mimeTypeFor`）。

### 1.5 页签接线（`ui/SplitterScreen.kt`）
- 常量顺延：`TAB_CUT=0 / TAB_SUPER_RES=1 / TAB_CUTOUT=2 / TAB_GENERATE=3 / TAB_STITCH=4 / TAB_INSPECT=5`。
- `TAB_HEADLINES` / `TAB_SUBTITLES` / `TAB_ITEMS`（新图标 `paintbrush`，已在校验过的 2171 个图标名里）同步为 6 项。

## 2. 底栏尺寸（用户反馈「又有点太窄了」）

| 版本 | height | itemWidth | 底部留白 |
| --- | --- | --- | --- |
| 库默认 | 64dp | 92dp | — |
| v1.3.1 初版 | 56dp | 64dp（5 项，约 320dp） | 88dp |
| v1.3.2 | 56dp | 64dp | 80dp |
| **v1.3.3** | **60dp** | **66dp（6 项，约 396dp）** | 80dp |

判断依据：玻璃底栏宽度 = `min(可用宽, itemWidth × n + BarInset × 2)`。v1.3.2 的 5×64dp 在 360–400dp 窄屏上两侧各空 20dp 以上，
肉眼偏「短窄」；现在 6 项、66dp 一格，窄屏正好铺满，宽屏保留屏边距，同时高度回到 60dp 让图标+文字不拥挤。
**没有继续放大**，因为再大就会在 360dp 屏上挤掉两侧圆角、失去胶囊感。

## 3. 测试与构建

- `./gradlew testDebugUnitTest`：**64 个测试全过**（原 49 + ClipTokenizerTest 7 + DiffusionMathTest 8）。
- `./gradlew assembleDebug`：成功。
- 仍须遵守的约束：Manifest 保留 `<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />`；
  全流程纯离线；导出仍走 `Pictures/图片分割`，仍按 EXIF 摆正。

## 4. 已知限制（务必如实告知用户）

1. **SD 权重无法随包交付**：text_encoder + unet + vae_decoder 约 0.7–1.5GB，只能用户自己下载后经「导入模型」写入 `filesDir/diffusion/sd`。
2. **提示词只认英文**：CLIP 文本塔对中文是字节级拆分，出图质量不可用；UI 已写明。
3. **CPU 推理很慢**：Android 侧没有可用的 NNAPI/QNN 加速（QNN 只对骁龙），512×512 / 20 步预计数分钟，建议先 256。
4. **真机数值未验证**：构建机是 4GB 内存的 Linux VM，无模拟器也无设备；`onnxruntime-android` 的 native 库在 Robolectric JVM 里加载不了，
   所以只能测分词与调度数学，真实推理正确性需要用户在设备上跑一张确认。
5. `MochiIosTheme` 不吃 `ThemeController`（v1.3.1 已记录），iOS 原生色下种子色/风格灰置。

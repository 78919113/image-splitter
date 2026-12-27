# 图片分割 v1.3.5：isnet 归一化修正 + 底栏重调 + 移除 AI 生图

版本：versionCode 12 / versionName 1.3.5（基线 v1.3.4）

## 1. 高清抠图"扣的全是边边"：根因是预处理用错了一套 mean/std

| 模型 | rembg 的预处理（正确） | v1.3.4 实际用的 |
| --- | --- | --- |
| u2netp 320 | x/255 → 减 (0.485,0.456,0.406) → 除 (0.229,0.224,0.225) | x/本图最大亮度 → 减 ImageNet → 除 ImageNet |
| isnet-general-use 1024 | x/255 → 减 0.5 → 除 1.0 | x/255 → 减 ImageNet → 除 ImageNet |

isnet 训练时只见过 −0.5…0.5 的输入。用 ImageNet 口径后，白像素被推到 2.25、暗部压到 −2.1，
模型输出直接退化：整体接近常数，min-max 拉伸后只剩一圈边缘噪声 —— 就是你看到的"全是边边、还不如轻量"。
u2netp 的"按本图最大亮度归一"也不是 rembg 的口径（虽然勉强能出图）。

改法（`CutoutEngine.kt`）：

1. `MattingModel` 增加 `mean` / `std` 字段，删掉 `normalizeByMax`：
   - `LIGHT` → ImageNet 均值/标准差；
   - `HIGH` → mean (0.5,0.5,0.5)、std (1,1,1)。
2. `CutoutMath.toNormalizedTensor(pixels, out, size, mean, std)` 统一按"除以 255 → 减 mean → 除 std"算，
   用哪个模型就传哪套参数。
3. 顺手加一个**蒙版反相**开关（`CutoutMath.invertMaskInPlace` + VM `cutoutInvert` + 抠图页 `MochiSwitch`）：
   isnet 对个别图会判反（主体抠掉、背景留下），打开反相重抠即可，不用等下一版。反相只影响下一次抠图，会先清掉旧结果。

`MattingMathTest` 相应重写为 6 条：两个模型的 mean/std 锁死、半灰像素在 isnet 口径下必须落在 ±0.5、
白像素换 ImageNet 口径会 >2（证明确实超范围）、u2netp 走 ImageNet、NCHW 通道顺序、反相两次可还原。

## 2. 底栏"还是不协调"：这次按几何算，不再靠手感

玻璃底栏的宽度公式是 `min(可用宽, itemWidth × 项数 + 8dp)`（8dp 是库的 `BarPadding` 4dp×2），**没有别的左右留白**。
上一版 6 项 × 66dp = 404dp，在约 420dp 宽的屏上左右只剩 ~7dp —— 玻璃阴影贴住屏幕边，看起来就是"硬塞满、不协调"。

| 版本 | 项数 | itemWidth | height | 实际条宽 | 420dp 屏左右留白 |
| --- | --- | --- | --- | --- | --- |
| v1.3.2 | 5 | 64dp | 56dp | 328dp | ~46dp（偏窄） |
| v1.3.3/1.3.4 | 6 | 66dp | 60dp | 404dp | ~7dp（贴边） |
| **v1.3.5** | **5** | **68dp** | **60dp** | **348dp** | **~26dp** |

这次生图页被删掉，回到 5 项，正好落在"留白 20–30dp"这个 iOS 胶囊区间：既不贴边（贴边最显不协调），
也不至于细得像条线。每项 68dp 对 2 字中文标签（切图/超分/抠图/拼接/取色）宽度富余。

> 说明：云端构建机没有模拟器，只能按公式推算，不能截图核对。若你觉得还是偏窄/偏宽，只要给一个 `itemWidth`（比如 64/72）我直接改。

## 3. AI 生图：整块移除

删除 `ui/GenerateTab.kt`、`ClipTokenizer.kt`、`DiffusionEngine.kt`、`assets/clip/`（vocab.json、merges.txt）、
`ClipTokenizerTest`、`DiffusionMathTest`，以及 `SplitterViewModel` 的全部 `gen*` 状态与方法、`SplitterScreen` 的第 6 个页签。
页签回到 5 个：切图 / 超分 / 抠图 / 拼接与格式 / 取色与信息。

保留 `OrtModelLoader`（抠图与超分共用，v1.3.4 的内存修复不能丢）。

## 4. 测试与构建

- 删除生图 15 条测试后剩 54 条，**全部通过**（含新增的 6 条抠图口径测试 + 4 条模型落地测试）。
- `assembleDebug` 成功；Manifest 仍 `tools:node="remove"` 掉 INTERNET，权限只剩 DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION。
- 真实 ONNX 数值仍无法在构建机验证（无设备、无模拟器，`onnxruntime-android` 的 native 库在 Robolectric 里加载不了），
  所以这次只锁住了"输入张量数值"，出图效果需要你装上去实测一次高清抠图。

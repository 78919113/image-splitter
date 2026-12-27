# 图片分割 v1.6.0 交接说明（功能批次：分享接收 / 切法预设 + 撤销重做 / EXIF 与体检增强）

生成日期：2026-12-27
基线：v1.5.2（UI 骨架完全保持，不再改布局）
versionCode 23 · versionName 1.6.0

## 一、本版做了什么

### 功能 1：系统「分享」直接进 App
- `AndroidManifest.xml`：`launchMode="singleTop"`；新增 `ACTION_SEND`、`ACTION_SEND_MULTIPLE`（`image/*`）两个 intent-filter。
- `MainActivity`：`private var incoming: Intent? by mutableStateOf(null)`；`onCreate` 取 `intent`；
  **`onNewIntent` 已补上**（`setIntent(intent)` + `incoming = intent`），singleTop 复用时第二次分享也能接住。
- Compose 侧 `LaunchedEffect(incoming)`：解析 `ClipData` 优先、`EXTRA_STREAM` 兼容；
  取 `takePersistableUriPermission`；单张 → `selectImage` + `requestTab(0)`（切图页），
  多张 → `addStitchUris` + `requestTab(3)`（拼接页）。
- VM 新增 `requestTab(Int)` / `consumeRequestedTab()` / `val requestedTab: StateFlow<Int?>`；
  `SplitterScreen` 里用 `LaunchedEffect` 消费并 `animateToPage`。

用法：相册/微信/浏览器里「分享 → 图片分割」，一张图直接进切图，多张整批进拼接。

### 功能 3：切法预设 + 撤销/重做
- 新文件 `CutPresets.kt`：`CutPreset(label, mode, direction, halfRatio, cutRatios, gridRows, gridCols, sliceSize, overlap)`
  + `CutPresetStore`（SharedPreferences `"cut_presets"` / key `"list"`，上限 12 条）。
  **位置按比例（0–1）存**，所以换成不同尺寸的图套用也不会跑到画面外。
- VM：`beginCutGesture(tag)` / `endCutGesture()` / `undoCut()` / `redoCut()` + `canUndo` / `canRedo`；
  栈深 20，一次手势（拖动开始→松手）算一步，不会每帧压一条。
- `CutTab`：
  - 新增「切法预设」条（水平滚动 chip，点 chip 套用，点 × 删除，右侧「存为预设」）。
  - `CutPositionSlider` / `HalfSettings` / `MultiSettings` / `FixedSettings` 全部接 `onValueChangeFinished` → `endCutGesture`，
    所以滑杆拖完才入栈。
  - 预览图左下角新增「撤销 / 重做」两个胶囊浮钮（`HistoryChip`），不可用时置灰。

### 功能 7：EXIF 清除 + 体检增强
- **事实**：本 App 所有导出（切图 / 超分 / 抠图 / 拼接 / 格式转换）都是「解码成 Bitmap → 重新编码写文件」，
  编码器不会搬运源文件元数据，所以**导出结果天然不含 EXIF / GPS**。本版把这件事从"没写"变成"写明 + 有测试守"。
- 新增单测 `ExifStripTest`：真实 `Bitmap.compress` 出 PNG/JPG，再用 `ExifInterface` 读回，
  断言 `TAG_GPS_LATITUDE` / `TAG_GPS_LONGITUDE` / `TAG_MODEL` 全为 null。
- `InspectTab` 新增「体检建议」卡（`InspectAdviceSection`）：
  含 GPS 隐私提示、>3200 万像素提示、长边 >6000 提示、PNG 转 JPG 体积提示，无问题时给"正常"结论。
- 体检区 footer、GPS 行文案、`StitchFormatTab` 转换区 footer 均明确写出"导出不带 EXIF / GPS"。

## 二、构建与验证
```
export JAVA_HOME=/home/user/build/env/jdk21        # 含 Mochi 必须 JDK21
export ANDROID_HOME=/home/user/build/env/android-sdk
export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=/tmp/trust.jks -Djavax.net.ssl.trustStorePassword=changeit"
./gradlew testDebugUnitTest assembleDebug
```
结果：**62 条单测全过（54 → 62，新增 EXIF 8 条相关断言），assembleDebug 成功，APK 302MB**。

## 三、产物
- `图片分割-v1.6.0-debug.apk`（versionCode 23）
- `图片分割-v1.6.0-源码.zip`

## 四、还没做的（可选下一批）
- 功能 2（批量队列）、4（输出规格约束）、5（九宫格发布向导）、6（长图网格模板）、8（长任务前台服务）未动。
- 抠图高清 1024 的 OOM 与"边缘全是毛边不如轻量版"仍未解决，属于模型/预处理问题，需单独一批处理。
- 底栏宽度/协调度仍在用户"看着还不协调"的反馈里，本版未动 UI。

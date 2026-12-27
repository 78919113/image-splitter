# 图片分割 v1.7.0 交接说明（功能批次 2 / 4 / 5 / 6 / 8）

生成日期：2026-12-27
基线：v1.6.0（UI 骨架继续沿用 v1.4.2 大标题 + 卡片流 + 液态玻璃底栏，没有改布局）
versionCode 24 · versionName 1.7.0

## 一、本版新增能力

### 功能 2：批量队列（切图页）
- 新文件 `BatchCut.kt`：`BatchStatus{PENDING,RUNNING,DONE,SAVED,FAILED}` + `BatchItem(uri,fileName,width,height,status,note,parts)`。
- VM：`addBatchUris` / `removeBatchAt` / `clearBatchQueue` / `cancelBatch` / `startBatch` / `saveBatchResults`。
  `startBatch` 逐张按**当前切法 + 当前输出规格**切图，成果先进待保存目录，`saveBatchResults` 才逐张发布进相册。
  单次上限 30 张，单张失败不影响后续（失败原因写在条目 note）。
- UI：切图页底部「批量队列」卡：添加图片（系统多选）/ 清空 / 逐条状态（排队中·正在切·已生成·已进相册·失败）/ 开始批量切图 / 取消 / 保存全部到相册。

### 功能 4：输出规格约束（切图页）
- 新文件 `OutputSpec.kt`：`OutputSpec(maxEdge, maxBytes, format, padFraction)` + `OutputComposer.stage/encode/writePending`。
  处理顺序固定为「先补白边 → 再按长边等比缩小 → 再按格式编码（有损时二分压体积）」。
  有损格式才可能压进目标体积；无损格式在最低质量仍超限时**直接报错**，不静默输出超限文件。
- `MultiSplitEngine.splitAndSave` 新增 `spec: OutputSpec? = null`：null 保持原像素无损 PNG（v1.6.0 行为不变），非 null 走规格落地。
- UI「输出规格」卡（放在切法区之后、生成按钮之前）：限制长边（256–12000，步进 128）、限制体积（1–50MB）、
  输出格式（PNG / JPG / WebP 无损 / WebP 有损）、四周留白（1–12% 白边，宫格发布用）。
  生成按钮上方直接显示「输出：PNG · 长边 ≤ 4096px · 留白 4%」，改规格会清掉未保存的旧结果。
- 保存时 MIME 改为按扩展名推导（`ImageIo.mimeTypeFor`），JPG/WebP 切图进相册不会再写成 image/png。

### 功能 5：九宫格发布向导（宫格模式）
- 切图页在「切分结果」之后，`CutMode.GRID` 时追加「宫格发布向导」卡：
  按 rows×cols 画序号格（有图的格子亮色，缺图显示 `-`），提示「从左到右、从上到下」；
  已保存 → 一键 `ACTION_SEND_MULTIPLE` 按顺序分享全部；未保存 → 引导先保存全部。
- 新增 `shareImages(context, parts)`（UiSupport）：多图分享，单张自动退化成普通分享。

### 功能 6：长图网格模板（拼接页）
- `ImageToolboxEngine.gridStitch(...)`：列数 1–6、行数自动、每格统一尺寸（取全体最大宽高），
  每张图等比缩放居中填入，不裁边；4800 万像素 / 20000 边长上限保护。
- 拼接页分段控件由两档变三档：上下竖拼 / 左右横拼 / **网格模板**；选中网格时出现「网格列数」步进器
  和「N 张 ÷ M 列 = 行数」实时说明。网格模式 1 张图也能拼（做单图分栏/封面）。

### 功能 8：长任务前台服务
- 新文件 `LongTaskService.kt`：`dataSync` 类型前台服务 + 通知渠道「长任务进度」+ 进度条通知（可点回 App）。
- `LongTasks` 单例：start / update / stop，内部只维持一条通知。
- VM `init` 里用一个 `uiState.collect` 监守：只要 `saving / srRunning / cutoutRunning / stitchRunning /
  convertRunning / batchRunning` 任一为真就挂前台通知（标题按任务类型、正文取各自进度文案），全部结束自动撤掉。
- Manifest 新增 `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`POST_NOTIFICATIONS` 权限与
  `<service android:name=".LongTaskService" android:foregroundServiceType="dataSync" android:exported="false"/>`。
  仍保留 INTERNET / ACCESS_NETWORK_STATE 的 `tools:node="remove"`，纯离线不变。

## 二、构建与验证
```
export JAVA_HOME=/home/user/build/env/jdk21        # 含 Mochi，必须 JDK21
export ANDROID_HOME=/home/user/build/env/android-sdk
export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=/tmp/trust.jks -Djavax.net.ssl.trustStorePassword=changeit"
./gradlew testDebugUnitTest assembleDebug
```
结果：**68 条单测全过**（v1.6.0 的 62 条 + 新增 `OutputSpecTest` 6 条：默认不动、长边等比、留白等宽、
留白+长边叠加、编码不误报超限、摘要字段），APK 302MB。

## 三、产物
- `图片分割-v1.7.0-debug.apk`（versionCode 24）
- `图片分割-v1.7.0-源码.zip`

## 四、未做 / 已知限制
- 抠图高清 1024 的 OOM 与毛边问题仍未解决（模型预处理问题，需单独一批）。
- 底栏宽度/协调度未再动（用户此前"看着还不协调"的反馈仍挂着）。
- 批量队列不支持跨切法混排（整批用当前切法），需要逐张按不同切法时仍走单张流程。
- 前台服务未做「任务被系统杀掉后的断点续跑」，只保证系统优先级与进度可见。

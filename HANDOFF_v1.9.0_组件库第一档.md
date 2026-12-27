# 图片分割 v1.9.0 交接 · mochi-compose 第一档四项

versionCode 26 / versionName 1.9.0。`./gradlew testDebugUnitTest assembleDebug` 全绿（77 条测试，0 失败）。

## 一、这一版做了什么

从 `io.github.feice11:mochi-compose:0.7.0` 搬来"对图片工具最有价值"的第一档四项，全部落在已冻结的
「大标题 + 卡片流 + 液态玻璃底栏」骨架上，不新增页面、不改导航结构。

### 1) 结果图全屏查看（MochiLightbox）
- 新文件 `ui/PartImages.kt`：
  - `rememberPartBitmap(uri, maxEdge)`：异步 `ImageSplitter.decodePreview` + `PartBitmapCache`
    （LinkedHashMap accessOrder，48 条上限，key = `uri@maxEdge`），列表滚出滚回不重复解码。
  - `PartThumb(part, modifier, maxEdge=480)`：圆角裁切 + 解码期 `MochiSkeleton` 骨架屏。
  - `PartsLightbox(state, parts)`：按 `state.activeKey`（用 `fileName` 当 key）找 part，
    自动算 `targetAspectRatio`，caption 显示「label · W × H px」+ 文件名，内容用 maxEdge=2048 解码。
  - `SingleImageLightbox(state, bitmap, aspect, caption)`：一次只有一张的成果（超分 / 抠图）。
- 切图页「切分结果」整块重做：原来是 `MochiListRow` 纯文字行（label + 尺寸 + 保存这张），
  现在是**两列缩略图网格**（4:3 裁切、右上角 maximize 图标提示可点开），每块下方 label + 尺寸，
  未保存时给 `MochiChip("保存这张")`，已保存时给「打开 / 分享」两个 `MochiIconButton`。
  点缩略图 → `mochiLightboxSource` + `lightbox.open(fileName)` 从原位放大到全屏。
- 超分结果：「全屏看」`MochiChip` → `SingleImageLightbox`，`mochiLightboxSource` 登记在对比图上，
  从对比图位置放大（对比图本身不加 clickable，否则轻点跳分割线会误开全屏）。
- 抠图结果：透明棋盘预览直接可点开全屏（同 `mochiLightboxSource`），另给「全屏看」chip，
  方便看发丝与半透明边缘。

### 2) 放大镜（MochiFocusLens）
- 切图页 stage：把手势层外面的容器换成 `MochiFocusLens(enabled = false, lensSize = 94dp, magnification = 2.2f)`，
  **手势仍归自家 pointerInput**（这是上一版反复修的地方，不能交给 FocusLens 的 `enabled=true`，它会 consume 掉 down），
  只在 `grabbed = true` 之后每帧 `lens.focusAt(change.position)`，`drag` 结束 `lens.dismiss()`。
  这样拖切线时 2.2 倍放大镜跟着走，3px 偏差能对得准；竖直滑动仍然交给页面滚动。
- 取色页 stage：同样 `enabled = false, magnification = 3f, fingerOffset = 46dp`（镜头抬高避开手指）。
  手势改成"按住 → 出放大镜并跟手 → 松手才取色"，替代原来的 `detectTapGestures` 单点取色。

### 3) 拼接顺序可调
- `SplitterViewModel.moveStitch(from, to)`：同步交换 `stitchUris` 与 `stitchThumbs`，顺带把 `stitchResult` 清空。
  （库自带的 `MochiReorder` 只支持竖向列表，横向缩略条用不了，所以走"点两张互换"的等价交互。）
- 拼接页缩略条：每张加序号角标，点第一张高亮 2dp 主色描边，再点第二张即互换；
  下方一行提示随状态变化（「已选中第 N 张，再点一张换过去」）。

### 4) 宫格发布向导可换位
- `GridPublishSection` 从"只显示数字 1/2/3 的 34dp 灰块"改成**真缩略图宫格**（1:1、圆角 10dp、
  左上角序号角标），同样用"点两张互换"的交互，`order` 用 `mutableStateListOf`，
  `remember(parts.size, cols)` 在重新切图时重建。
- 分享顺序 = 用户排好的格子顺序（`order.mapNotNull { parts.getOrNull(it) }` → `shareImages`），
  按钮文案改成「按此顺序分享 N 张」。
- 未保存时宫格不可点（避免白排），底部仍是「保存全部 N 张，再做向导分享」。

## 二、刻意没做的事（避免踩上一版的坑）
- 没有把 `MochiFocusLens` 的 `enabled` 打开：它会 `down.consume()`，切图与取色的自定义手势全废。
- 没有用 `MochiReorder`：源码 `RowGeom` 基于 top/height，只支持竖向列表，横向缩略条拖不动。
- 没有用 `MochiEditableGrid`：`minColumnWidth` 默认 136dp，411dp 宽的屏只能排 2 列，
  九宫格要的是 3 列，所以宫格换位自己实现。
- 离屏渲染仍然 `AppTheme(AppThemeSettings(glass = false, blur = false))`：液态玻璃 RuntimeShader 在 CPU 离屏必崩。

## 三、渲染测试同步改动
- `RealScreensRenderTest.parts()` 改成**真落盘 PNG**（写 `context.cacheDir`，`Uri.fromFile`），
  否则假 `content://` uri 解不出来，结果区只会是骨架屏，截图看不出真实布局。
- 拼接用例补 `stitchThumbs = listOf(thumbBitmap(0), thumbBitmap(1))`，让序号角标与"点两张互换"提示可见。
- 截图 9 张：`app/build/previews/{S1_cut,S1b_cut_lower,S1c_cut_bottom,S2_superres,S3_cutout,S4_stitch,S5_inspect,S6_cut_dark,S7_theme}.png`。

## 四、下一档待选（用户已看过清单）
- 第二档：直方图 / 仪表盘 / DownloadButton / HoldButton（长按确认，危险操作）/ IntField / WheelPicker / ListStatusChip。
- 第三档：空态 / 骨架 / 引导 / ColorWell + SeedPalette / squircle 圆角 / ContextMenu。
- 未决：宫格换位后"保存全部"是否也要按新顺序落地（现在只有分享按新顺序，保存仍按 parts 原顺序）。

## 五、v1.9.1 补丁：重画切线

旧切线是「黑底描边 + 高饱和黄线」，像贴在图上的标记条，跟修图软件的分割线完全不是一个语言。现在改成：

- 双层线：底层 5–7dp 的 `0x26000000` 柔影 + 上层 1.6dp（未选中）/ 2.4dp（选中）细线，圆头、两端各内缩 9dp → 线有厚度但不脏。
- 配色：未选中纯白 92%（在亮图暗图都读得出），选中用主色，不再出现那条刺眼的 `#FFD60A`。
- 选中反馈：线两侧铺一条 30dp 宽的渐变柔光带（主色 18% → 透明），像"正在拖的那一刀"。
- 抓手指柄 `drawCutGrip()`：线中央 30×9dp 白色胶囊 + 1.5dp 偏移投影 + 三道短线，方向跟线走；只在可拖且选中时出现。
- 宫格/定高的固定边界不加手柄，改在两端压 1.8dp、55% 白的圆点，表明"切在这里"而不是"可以拖"。

`versionCode 27 / 1.9.1`，77 条测试全绿，渲染图 S1 / S6 已复核。

## 六、v1.9.2 补丁：切线拖动卡顿（性能）

现象：v1.9.1 拖动切线几乎拉不动。两个根因，都不是手势写法问题：

1. **MochiFocusLens 每帧录整图**。它内部把 `content` 每帧 `record` 进一个 GraphicsLayer 再 `drawLayer`，
   我们把它整个包在切图舞台上，等于每帧把 1920×2560 的预览重录一遍，单帧几十毫秒。
   → 已从切图舞台与取色舞台彻底移除，改用 `ui/Magnifier.kt` 的 `DrawScope.drawMagnifier()`：
   只是 `drawImage` 截一小块 src 区域放大，一次采样的开销约等于画一条线。
2. **每帧写 ViewModel**。原来 `drag` 每一帧都调 `onDragHalf/onDragCut` → VM `_uiState.update`
   → 整页五张卡片重组 + 撤销栈变动。
   → 改为拖动期间只写本地 `mutableFloatStateOf` / `mutableIntStateOf` / `mutableStateOf<Offset?>`，
   Canvas 在**绘制阶段**读它们（只重绘、不重组、不碰 VM），松手时才 `onDragHalf/onDragCut` 落库一次。

配套：`marks` 里被拖的那条线用本地 fraction 覆盖，所以拖动时线是跟手的，但 spec 不动；
`drawCutGrip()` / 柔光带逻辑不变，视觉与 v1.9.1 一致。

参考的开源实现：Compose Multiplatform 的图片裁切库 **Crayfish**（crayfish-announcement）就是同一个思路——
拖动路径不进重组、只走绘制层，它公布的"拖动时 P90 帧超时 23.0ms → 5.6ms"正是靠这种分离做到的。
没有整库引入：本 App 的切图是 BitmapRegionDecoder 原像素区域解码，换成裁切库会破坏无损契约，
所以只取它的手势/绘制分工做法。

新增测试 `RealScreensRenderTest.magnifier_probe`：不依赖触摸，直接画一次 `drawMagnifier` 出图，
防止这个新绘制路径在真机上崩。全量 **78 条测试 0 失败**。

`versionCode 28 / 1.9.2`。

## 七、v1.9.4 关于页（versionCode 30）

- 顶栏新增「关于」按钮（`info` 图标，位于 palette 与 image-plus 之间，任何页签都有），整页覆盖式 `AboutScreen`，`BackHandler` 返回。
- 作者区：左侧 4:3 演示画布（Canvas 程序化四段演出，不依赖视频/GIF），右侧头像（`tt_avatar.png` 640×640 圆形裁切 + primary 描边）与 `TT`（largeTitle 34）。
- 演示四段：①切图——白线沿扫到哪切到哪，扫到中线才向两侧让开；②超分——同一取样框左马赛克（48px 缩略 + FilterQuality.None）右清晰（High 采样），中线扫过；③抠图——棋盘格上圆形擦出主体；④拼接——四块按三次曲线从画外归位。
- 动画不用 animation-core：`withFrameNanos` 手写帧循环，`progress` 0f..4f（整数=段号，小数=段内进度），首屏 7.6s 连播一遍，点画布/点四个 MochiChip 重播单段（1.9s）。
- 图片解码：`BitmapFactory.decodeResource` 同步 `remember`（合计约 2MB），避免首帧空白；`rememberStageBitmap` 再降到 900/420。
- 彩蛋两个：连点头像 7 次解锁「彩蛋 01」列表卡；长按 `TT` 爆星火（`drawSparks`，900ms 帧循环）；底部「TT 出品 · 纯离线 · 无广告」点 5 次出「彩蛋 02」文字。
- 版本号运行时读 `PackageManager`（工程未开 buildConfig，`BuildConfig` 不可用）。

## 八、v1.9.5 顶栏分组 + 关于页二次精修（versionCode 31）

- 顶栏：`HeaderIconButton` 全部改走 `MochiBarIconButton`（44dp，按压发光 + 形变，主操作用 `MochiButtonDefaults.colors(Filled)`）；主题与关于合并成 `MochiBarGroup` 一颗胶囊（组内 `MochiBarGroupItem`，按下整块从手指发光），选图单独一颗主色圆钮。主题设置页与关于页的返回按钮同步变成 44dp 圆钮，和它并列时高度对齐。
- 关于页升级：
  - 顶部 `MochiTipCard`（TipKit 样式）当新手教程入口，可关闭，关掉时模糊淡出、高度收起。
  - 头像换成 `MochiAvatarButton`（框式按钮 + 按压发光形变），底色取 `barColors().copy(container = surfaceContainerHigh)`，浅色卡片上也有托底；连点 7 次解锁彩蛋 01。
  - 演示图下加 `MochiPageControl`（4 点、可点、可拖），和自动播放的进度联动；图右下角换成半透明小圆 play 钮。
  - 四段切换由 `MochiChip` 改 `MochiSegmentedControl`（选中块自己滑过去，带果冻回弹）。
  - 每个分区用 `SpringIn`（`withFrameNanos` 之外的 `Animatable` + `MochiSprings.bouncy`）做错开 50ms 的落位入场。
  - 长按 TT：`animateFloatAsState` + `MochiSprings.bouncy` 让名字弹一下，同时撒星火；两个彩蛋用 `AnimatedVisibility(fadeIn + expandVertically)` 展开。

## 九、v1.9.6 放大镜重新摆位 + 手势取消复位（versionCode 32）

- 放大镜不再压在手指上：`drawMagnifier` 重写摆位。默认缝隙 34dp（镜头下沿到手指中心），镜头悬在正上方；
  上方空间不够（矮舞台/手指贴顶）时改成"斜上方"让位（`r + gap*1.1` 的 45° 位移），手指偏左就往右前方让，保证拇指肉压不到镜面。
- 加"取样落点"提示：从镜面朝手指那一点拉一条虚线连到手指，手指落点画一圈空心圈 + 内点（tint），
  这样镜头抬高之后也不会出现"镜里那块料和手指下面那块对不上"的错觉。取色页（InspectTab）与切图页（CutTab）共用。
- 取色页原来 lift=22dp（镜头几乎贴手指）改为自动摆位（40dp 半径 + 34dp 缝隙）。
- 切图手势加 `try/finally`：被列表滚动/翻页手势抢走时，镜头、`dragFraction`、`dragCut` 全部复位——
  之前"长按/滑一下之后放大镜一直挂在屏幕上、切线停在半路"就是取消路径没有复位。正常松手仍是先落库再清临时态，避免闪一帧旧位置。
- 测试：`magnifier_probe` 加两个场景（正常高度悬上方 / 矮舞台斜上方让位），截图尺寸改 660×800。

## 十、v1.9.7 互动试玩 + 主题圆圈揭开（versionCode 33）

- 关于页「四个动作长什么样」后面新增 `MochiListSection(header="自己试一下")`：
  `MochiSegmentedControl("切图","超分对比")` + 4:3 互动舞台。手势用 `awaitEachGesture/awaitFirstDown/drag`，
  只在"横向位移 > 纵向位移 + 8dp"时接管，所以竖着划仍是页面滚动；`change.consume()` 之后 `tryFraction/tryDivider` 只写本地态。
  切图模式松手把两块之间留出 6dp 缝（`surface` 垫底），说明导出时边缘真不重叠；超分模式是取样框内左马赛克右清晰的可拖对比线。
  抓手复用 `CutTab` 的 `drawCutGrip`（已从 private 改为 internal，保证和切图页同一个手感）。
- 主题切换接入组件库 `effect/content/MochiThemeReveal.kt`：`MainActivity.setContent` 里
  `rememberMochiThemeRevealState()` → `MochiThemeRevealHost(state, Modifier.fillMaxSize()) { AppTheme(...) { ... } }`，
  `onThemeChange/onResetTheme` 包成 `themeReveal.reveal { themePreferences.apply(next) }`。
  默认 origin 取最近一次按下点，所以圆从点击的控件位置散开；库内部有 `supportsShaders` 兜底（`FallbackRevealPainter`），
  无 shader 设备或 reduce-motion 时直接改主题、不卡。离屏渲染仍用 `AppTheme` 直开，不进 host，避免 Robolectric 无 shader 干扰。
- 渲染用例新增 `about_try_section` / `about_try_section_dark`（scroll 940），产出 `S9e_about_try.png`、`S9f_about_try_dark.png`。

## 十一、v1.9.9 裁纯色边 + 倒序编号 + 重叠高度（versionCode 35）

用户先前的「1/2/3 都做」对应三件事，本轮落地其中两件半，第三件（重叠）其实早就埋在引擎里，只是这一版把它作为"正式可用功能"重新确认：

### 1. 每块自动裁掉纯色边（新增 `EdgeTrim.kt`）
- 分镜稿 / 条漫 / 扫描件四周自带黑边白边，切完每块都带一圈，拼回去或发社媒就是一条条脏边。
- 做法：取四角平均色当底色（四角色差 > 120 视为没有统一底色，直接不裁），从四条边往里扫"整行 / 整列是否都在 `TOLERANCE=26` 内"，扫到不是底色就停；`Bitmap.createBitmap` 裁掉，不重采样，剩下仍是原像素。
- 两道安全阀：① 每边至少留 `MIN_KEEP=16px`；② 裁完剩余面积不到原块 25% 就整块放行（整块本来就是纯色的空白末块不能被裁成一个小角）。
- 接在 `MultiSplitEngine.saveOne` 最前面，裁过的那块尺寸本来就变小，所以"像素尺寸异常"校验只在未裁时生效。
- 开关 `SplitterUiState.specTrimEdges` 放在「输出规格」卡最后一行（`setSpecTrimEdges` 会 `invalidateCutResult`，改了要重切才生效）。

### 2. 结果倒序编号
- `partFileName(base, index, start, digits, total, reverse)`：`reverse=true` 时 `slot = total - 1 - index`，最后一块拿起始号、第一块拿最大号；相册保存与 ZIP 打包共用同一套（`saveCutResults(..., reverse)`、`buildPartsZip(..., reverse)`）。
- 界面在结果命名卡里加了一行「倒序编号」开关 + 实时"预览："，跟起始序号/位数同一段排版（不用 `MochiListRow`，否则在 `cardContent()` 里会双份内边距、开关贴到卡片边缘）。

### 3. 长图定高切的重叠高度
- `CutSpec.overlap` 与 `MultiSplitEngine` 的 `ov = spec.overlap.coerceIn(0, size - 16)` 早已生效，`FixedSettings` 里的「重叠高度」滑杆也早就在（上限 `sliceSize / 2`）。
- 这一版不改逻辑，只确认口径：重叠只在「定高切」出现，对半/多刀/宫格仍是"不重叠、不丢边"；重叠让相邻两张保留公共画面，适合长图连读。

### 顺带修掉的排版 bug（`ParamRow`）
- 原先 `ParamRow` 把 `weight(1f)` 给了标签、数值跟随：数值一长（如 "3 块（3 列 × 1 行），列宽 400 px，行高 1600 px"）标签就被挤成一字一行竖排。
- 现在标签 `maxLines=1 / softWrap=false` 只占自己宽度，数值 `weight(1f)` 吃剩余宽度、`textAlign=End` 右对齐、最多两行。
- 注意库里的 `ui.feice.mochi.basic.Text` 不收 `textAlign` 参数，只能塞进 `style.copy(textAlign = ...)`。

### 测试与截图
- `EdgeTrimTest`（`@RunWith(RobolectricTestRunner)` + `@Config(sdk=[34])` + `@GraphicsMode(NATIVE)`，否则 `Bitmap.createBitmap` 未 mock / 去下载 Android 16 的 android-all）：白边、黑边、满出血不裁、整块纯色不裁、宽边仍裁。
- `ExportNamingTest`：正序 / 倒序 / 自定义起始号 / 去扩展名。
- 渲染用例新增 `cut_spec_trim_switch`（S1d，scroll 1750）与 `cut_result_reverse_numbering`（S1e，scroll 2600）。
- 全量 `./gradlew --no-daemon testDebugUnitTest assembleDebug` 96 个测试全绿，APK 306MB。

## 十二、v1.9.10 抖音图文无缝（versionCode 36）

### 场景
用户把图超分成 7728×4880 后对半切、发抖音图文，滑到接缝时中间露出一条黑带；另一张（1446×1087）不发黑。原因不是切歪——抖音图文没有拼接概念，两张图各自等比缩放进固定展示框，框比图宽的地方补黑底，只有 9:16 能铺满<operimage>，单图高宽比还必须在 1/3~3 之间<抖音开放平台>。
两张源图比例不同 → 半图比例 0.792 vs 0.665 → 补黑量不同，所以一张露黑边、一张不露。

### 做法（`DouyinSeamless.kt`）
- `DouyinTarget`：`RATIO_3_4`（每半 1080×1440，整图 3:2）、`RATIO_9_16`（每半 1080×1920，整图 9:8：2160×1920）。
- `cropRect(w,h,target)`：整图居中裁到画布比例（宽了裁左右、窄了裁上下，只裁不补，不动构图中心）。
- `build()`：按裁切区解码（BitmapRegionDecoder + EXIF 朝向映射，与 `MultiSplitEngine` 同一套；失败回退整图解码）→ `createScaledBitmap` 到画布尺寸（2160×1440 / 2160×1920）→ 从正中 `createBitmap` 切两半 → `ImageIo.writePendingBitmap` 两张待保存 PNG。
- 两张尺寸严格一致，且每半比例正好等于平台展示框，平台没地方补黑。
- 代价：为了凑比例会裁掉一部分画面，且会缩放到固定输出尺寸，这一路**不走"原像素无损"**，界面上写明了。

### UI（只在「对半切 + 左右切」出现）
- `HalfSettings` 新增「抖音图文无缝」开关 + `MochiSegmentedControl("每半 3:4 · 1080×1440","每半 9:16 · 1080×1920")` + 裁多少的实时说明（`cropSummary`）。
- 打开后收掉切线位置滑块 / 精确到像素 / 回到正中间（无缝固定按画布正中切），预览里的切线也跟着画在正中，避免"滑块在 600、实际在中心"的错觉。
- 预览加裁切遮罩：`CutPreviewSection(keepFraction: RectF?)` 把要裁掉的四边压暗 45%，裁切框描主色 1.6dp，一眼看清会切掉哪里。
- 计划卡（`CutActionSection(seamlessText: String?)`）在无缝模式下固定显示 2 张、摘要写"两半各自等于平台展示框"。

### 测试
- `DouyinSeamlessTest`（Robolectric + `@Config(sdk=[34])`，否则 `Rect.height()` 未 mock）：宽图裁左右、竖图裁上下、3:2 刚好不裁、3:4/9:16 半图比例、9:16 画布 2160×1920、裁多少文案。
- 渲染用例 `cut_douyin_seamless`（S1f，scroll 520），产出 `previews/v1.9.10_抖音图文无缝.png`。
- 全量 106 个测试全绿，APK 305MB。

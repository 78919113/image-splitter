# v1.5.0 左侧工具条布局（D 方案）

## 本次改动
1. 主界面结构替换：`MochiLargeTitleScaffold + 底部液态玻璃 MochiTabBar` → `Row{ 左侧竖排工具条(72dp) + 右侧满宽画布 }`。
   - 工具条：MochiSurface 圆角 24dp，5 个条目（切图/超分/抠图/拼接/取色），图标 20dp 居中于 34dp 圆底，选中项主色圆底 + 主色图标 + 主色文字，未选中 onSurfaceVariant。
   - 顶栏 `TopBar`：左侧「image-plus 换图」、中间 标题(navTitle)+副标题(footnote 单行省略)、右侧「palette 主题设置」。标题/副标题随页签切换。
2. 每个页签内容宽度改为 画布宽 - 72dp，左右内边距 10dp；滚动用独立 `ScrollState(0)`，切页签重置到顶部。
3. 各页预览舞台限高上调以贴合「大画布」：切图 360→420dp、超分 340→430dp、抠图 320→410dp、取色+信息 330→400dp。
4. 长任务浮标位置改 `BottomEnd`（无底栏，padding bottom 20dp），逻辑不变（不在该页签才显示，点击跳转）。
5. `TAB_ITEMS`(MochiTabItem) 移除，改为轻量 `RailItem(label, icon)`，不再依赖 MochiTabBar/TabBarDefaults。

## 未改动（保持 v1.4.2 行为）
- 像素无损切图（BitmapRegionDecoder 区域解码 + 回读校验）、3 个 ONNX 超分模型、u2netp/isnet 抠图（isnet 0.5/1.0 归一化、文件路径加载避免 OOM）、拼接/格式转换、取色/主色/EXIF。
- 成果两段式手动保存：先写 `cacheDir/待保存/`（file:// uri），点保存才复制进 MediaStore；单张保存 `saveCutPart`、批量 `saveCutResults`。
- 切分设置仍是合并后的一张卡（模式分段 + 内联控件），切线位置用 MochiSlider 进度条。
- 主题设置页独立（`ThemeSettingsScreen`，palette 入口进入，BackHandler 返回）；ThemeFamily IOS/M3 切换、液态玻璃开关保留（但底栏本身已取消，玻璃开关现在只影响其他玻璃组件）。
- 纯离线：Manifest 仍 `tools:node="remove"` 去掉 INTERNET。

## 构建与产物
- `./gradlew testDebugUnitTest assembleDebug`，单测 54 条全过。
- 本版 versionCode 20 / versionName 1.5.0，debug APK 约 315MB（含 3 个 ONNX 模型）。

## 下一步可能被要求
- 左条宽度/图标与文字间距微调；选中态是否改用竖向胶囊；
- 各页主操作按钮（生成/开始超分/导出/复制色值）是否从卡片抽到底部常驻；
- 底栏取消后是否需要「换图」快捷入口常驻在顶栏之外。

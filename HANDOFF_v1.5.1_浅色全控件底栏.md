# v1.5.1 浅色全控件版布局（方案 2 落地）

## 布局
顶栏：左 chevron-left（退出 App，ContextWrapper 逐层找 Activity）｜中 页名+副标｜右 换图(image-plus)/主题(palette)/更多(more-horizontal)。
缩略胶片条：52dp 方形，第一格恒为原图（点=换图），后接 srPreview（角标"超分/超分 已存"）、cutoutPreview（"抠图"），点角标跳对应页签。
画布：内容区竖直滚动，右上浮动 maximize 圆钮 → 全屏预览 Dialog（黑底、双指 1–6 倍缩放、点任意处关闭；用预览级位图）。
底栏：`BottomToolBar` 5 等分（切图/超分/抠图/拼接/取色），选中项主色 32dp 圆角方块+白图标+主色标签。
更多菜单 `MoreSheet`：Dialog 右上浮层 210dp，四项均接真实动作 —— 换一张图 / 主题设置 / 重置本页·清空结果（切图重置切线、超分取消、抠图取消、拼清清列表、取色重算主色）/ 关于与版本（toast 报版本与"全离线"）。

## 未做（诚实交代）
- 撤销/重做：无参数快照栈，未放按钮，避免点了没反应。
- 锁定比例 / 旋转 90° / 精确像素胶囊 / 对比 / 放大（真正的原像素局部放大）：未放，理由同上；精确像素在切图卡内已有"精确到像素"输入。
- 保存到相册、生成为页内按钮（切图页 CutActionSection/ResultSection、超分/抠图页各自按钮），不在底栏重复放置，避免按钮职责重复。

## 版本
versionCode 21 / versionName 1.5.1；testDebugUnitTest 54 条全过；debug APK 约 302MB。

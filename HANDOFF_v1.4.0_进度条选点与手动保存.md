# v1.4.0 · 细节位置改成进度条 + 成果改为"点了才保存"

## 1) 放弃拖图，改进度条（用户明确要求）
上一版"整块图本地平移"在真机上被判定"根本划不动"，本版整套换掉：
- 删除 `DetailTile` / `ensureDetailTile` / `panDetailView` / `jumpDetailView` 与画布手势。
- 现在结构：**预览图（带白框）在上 → 水平位置 / 垂直位置两条 `MochiSlider`（细轨道+胶囊拇指）直接在图下面 → 两张 1:1 小图（原图 / 超分同区域）**。
- 拖动滑块只更新 `detailViewX/Y`（白框跟手，不解码，绝对不卡）；`onValueChangeFinished` 才调 `loadDetailCrop()` 裁一块。
- `loadDetailCrop(scale, viewW, viewH)`：按视窗像素/scale 换算原图像素，`cropExactRegion` 分别从原图与超分结果裁同一区域。

## 2) 切图页的"切线位置"也改成进度条并搬到图下面
- `CutTab` 新增 `CutPositionBar`，紧跟在 `CutPreviewSection` 之后，用 `MochiSlider`（进度条样式，不再是 `MochiIntensitySlider` 的强度条）。
- HALF 模式控制对半切线；MULTI 模式控制当前选中那条线（`activeCut`）；GRID/FIXED 不显示。
- 同时删掉 `HalfSettings`、`MultiSettings` 里重复的强度条（保留数字输入框与"回到正中间"），避免两个控件抢同一件事。

## 3) 成果不自动进相册，点按钮才保存
- `SuperResolutionEngine.upscale(..., publish: Boolean = true)`：false 时只写 MediaStore **pending 行（IS_PENDING=1）**，相册不可见；新增 `publish(context, uri)` 手动发布。
- `CutoutEngine.cutout(..., publish: Boolean = true)`：false 时跳过 `finishPending`。
- VM：`srSaved` / `cutoutSaved`，`saveSrResult()` / `saveCutout()`，`discardUnsavedResults()`（换模型、换倍率、重跑、换图时删除未发布的 pending 行，不留垃圾）。
- UI：结果卡先出「保存到相册」大按钮（保存后变"已保存到相册"并禁用），**只有保存后**才出现「打开 / 分享」（未发布文件别的应用读不到，所以不提前暴露）。
- 文案：完成后提示"还没进相册，满意再点保存，不满意换参数重跑"。

## 验证
`./gradlew testDebugUnitTest assembleDebug`：54 单测全过，APK 302MB，versionCode 17 / 1.4.0。

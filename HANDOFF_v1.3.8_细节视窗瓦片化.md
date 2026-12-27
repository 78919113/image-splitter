# v1.3.8 · 100% 细节改成"整块图直接滑"（瓦片预取，跟手不闪）

## 为什么推翻 v1.3.7
v1.3.7 是"小取景框 + 两张 148dp 跟随图"：手指拖动只是框在动，两张小图每次都重新裁切解码（120ms 节流），
观感是"框过去了、图还在追，还闪"。用户评价"体验很狗屎"，问题就在**解码跟不上手指**。

## v1.3.8 的做法（Wink 式：在图上滑，不是拖框）
1. **一块大画布**（整宽 × 268dp）显示 100% 原像素，不再是两个小面板。
2. **瓦片预取**：`DetailTile(bitmap, superBitmap, rect, scale)` 一次性裁出一块覆盖视窗 2.4 倍的原图区域
   + 同区域超分位图（约 3.8MP/15MB，scale 2 与 scale 4 内存基本恒定）。
   拖动时只是在这块位图里挪 `srcOffset`（GPU 平移，0 解码），所以**完全跟手、不闪**。
3. **边缘才补图**：视窗接近瓦片边缘（内缩 25%）才异步裁新瓦片；旧画面留着继续平移，新瓦片到货才替换。
   解码在跑时不 cancel（反复 cancel 会让快滑永远等不到新图），并在边缘不足时按真实偏移绘制，画面不会被"挪走"。
4. **超分后 / 原图 切换**：`MochiSegmentedControl` 切换同一区域。超分侧 1 超分像素 = 1 设备像素；
   原图侧 1 原图像素 = scale 设备像素（最近邻放大），所见即原像素。
5. **手势**：横向为主的拖动 = 平移视窗（每帧 `positionChange` 增量，必须在 `consume()` 之前取，否则恒为 0）；
   轻点 = 跳到该点；竖直为主仍交给页面滚动（避免又出现"图上竖滑翻不了页"）。
6. 画布角标：左上 `超分后 1:1 / 原图 · 放大 Nx`，左下视窗覆盖尺寸，底部显示当前取样点原图坐标。

## 改动文件
- `SplitterViewModel.kt`：删 `detailOriginal/detailSuper/detailLabel/detailFrameX/Y`、`loadDetailCompare/dragDetailFrame/settleDetailFrame`；
  新增 `detailViewX/Y、detailShowSuper、detailTile、detailTileLoading` 与 `setDetailShowSuper/panDetailView/jumpDetailView/ensureDetailTile`，
  文件尾新增 `data class DetailTile`。`selectImage` 里 `detailJob` → `tileJob`。
- `ui/SuperResTab.kt`：`DetailCompareSection` 整段重写，删 `DetailPane`；新增 `background/asImageBitmap/IntOffset/LaunchedEffect/positionChange` 导入。
- `app/build.gradle.kts`：versionCode 15 / 1.3.8。

## 验证
`./gradlew testDebugUnitTest assembleDebug`：54 单测全过，APK 302MB（versionCode 15 / 1.3.8）。

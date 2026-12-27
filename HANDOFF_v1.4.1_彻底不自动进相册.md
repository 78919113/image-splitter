# v1.4.1 · 成果一律先落应用私有目录；切线位置并入切分方式卡

## 1) 为什么上一版"还是会自动保存"
两处漏洞：
- **切图**（`MultiSplitEngine.splitAndSave` → `ImageIo.saveBitmapWithExactName`）走的是 `beginPending` + **立即 `finishPending`**，
  也就是生成那一刻就直接发布了，跟有没有按钮无关。
- 超分/抠图虽然只置了 `IS_PENDING=1`，但部分 ROM 相册会按文件系统直接扫描 `Pictures/图片分割` 目录，仍能看到文件。

本版改成彻底的"私有目录两段式"，不依赖 IS_PENDING：
- `ImageIo.newPendingFile()` → 写 `cacheDir/待保存/xxx.png`
- `ImageIo.writePendingBitmap()` → 位图直接写进私有目录，`part.uri` 是 `file://`
- `ImageIo.publishPendingPart()` → 用户点保存时才 `beginPending` + 复制 + `finishPending`，返回指向相册的新 part
- `ImageIo.discardPendingPart()` → 未保存的成果在换图/换参数/重跑时删掉
- SR：`pngWriter(file, w, h)` 写私有文件；`publish=false` 时直接返回 file:// part
- 抠图：`FileOutputStream(pendingFile)`；`publish=false` 时不发布
- 切图：`splitAndSave(..., publish = false)` 全部写私有目录

## 2) 三个页签都要点按钮才进相册
- 超分："保存到相册"（保存前不给"打开/分享"，因为 file:// 对外不可读）
- 抠图：同上
- 切图：先"生成 N 块（先不保存）"→ 结果卡顶部"保存全部 N 张到相册"→ 保存后才出现每行的打开/分享

## 3) 切线位置并入"切分方式"卡
用户指出"切线位置/切分方式本来就是一件事"。现在：
- 删掉独立的 `CutPositionBar` 卡片
- `CutModeSection` 内、模式说明下面直接跟位置进度条（`MochiSlider`），HALF 控制对半线，MULTI 控制当前选中线
- `HalfSettings` 里那行重复标题改成"精确位置（也可用上面进度条）"

## 验证
`testDebugUnitTest assembleDebug`：54 单测全过，versionCode 18 / 1.4.1。

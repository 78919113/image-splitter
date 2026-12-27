# v1.4.2 · 「切分设置」一张卡 + 每张切图可单独保存

## 1) 切分相关控件合并成一张卡（用户："谁的手那么长"）
之前是四张卡：切分方式 → 对半切线/多刀切线 → 计划 → 结果，拇指要跨越多屏。
现在只保留一张 **「切分设置」** 卡，内容自上而下：
1. 模式分段控件（对半切 / 多刀切 / 宫格切 / 定高切）
2. 该模式的全部控件（`when(mode)` 内联渲染，不再各自 MochiListSection）：
   - HALF：左右切/上下切 → **切线位置进度条** → 精确像素输入 → 回到正中间 → 说明
   - MULTI：方向 → 切线 chips → **当前线位置进度条** → 精确像素 → 添加/删除 → 说明
   - GRID：行/列 stepper + 九宫格按钮 + 说明
   - FIXED：方向 → 每段高度 → 重叠高度 → 说明
3. 所有 `HalfSettings/MultiSettings/GridSettings/FixedSettings` 改成返回纯 Column（不再自带卡头卡尾）。
4. 主流程里删掉重复的 `when(state.cutMode)` 调用；`CutModeSection(image, state, viewModel, total)` 一次渲染全部。

## 2) 切分结果可以单张保存
- VM 新增 `saveCutPart(part)`：只把这一张 `publishPendingPart` 复制进相册，更新列表里那一项；
  `cutSaved` 改为"列表里所有 part 的 uri 都是 content://"的判定（批量保存同理）。
- 结果区每行未保存时右侧有 **「保存这张」** 按钮（点了真会保存这一张），已保存后右侧变成打开/分享图标。
- 顶部「保存全部 N 张到相册」保留。

## 验证
`testDebugUnitTest assembleDebug`：54 单测全过，versionCode 19 / 1.4.2。

# 图片分割 v1.3.4：修掉 170MB 模型把 Java 堆打爆的问题

版本：versionCode 11 / versionName 1.3.4（基线 v1.3.3）

## 1. 用户报的现象

高清抠图点下去弹 `抠图失败：Failed to allocate a 178648024 byte allocation`。
178648024 = isnet-general-use.onnx 的 178648008 字节 + 16，说明失败的那一次分配就是「把整整 170MB 模型读进一个 Java byte[]」。
这是 ART 的堆分配 OOM，不是设备内存不够：Java 堆上限就那么点，一个 170MB 的连续数组几乎必然失败（尤其前面刚解码过大图、切图也占着堆）。

## 2. 根因

`CutoutEngine` / `SuperResolutionEngine` 原来的加载方式是：

```kotlin
context.assets.open(model.assetName).use { it.readBytes() }   // ← 一次 170MB Java 堆分配
env.createSession(modelBytes, options)
```

`readBytes()` 内部走 `ByteArrayOutputStream`，扩容时会做 `Arrays.copyOf`，峰值需要 2 份数据同时在场，所以就算堆够 170MB 也会失败。

## 3. 改法（新增 `OrtModelLoader.kt`）

1. **不再读 byte[]**：assets 里的 onnx 用 64KB 缓冲流拷到 `filesDir/onnx/`，由
   `env.createSession(file.absolutePath, options)` 在 native 侧加载。Java 堆不再承担模型体积。
2. **会话复用 + LRU**：`OrtModelLoader.session(context, assetPath, tag){ configure }` 缓存最近使用的 2 个会话，
   同一个模型第二次跑不用重新解析 170MB（切模型时自动 close 旧的），需要腾内存可调 `release()`。
3. **完整性侧车 `.len`**：APK 里 assets 是压缩存储，`openFd()` 拿不到长度，所以拷贝完成后把真实字节数写进
   `<model>.len`；下次启动按 `.len` + 文件实际长度 + （能拿到时）asset 长度三重校验，**残缺文件必定重拷**。
   （这条是写单测时发现的真问题：原来截断的模型会被一直复用。）
4. **降峰值**：抠图会话加 `setMemoryPatternOptimization(false)`，避免 ORT 预分配大块内存池；
   超分会话沿用「先试 XNNPACK、预热失败退回纯 CPU」的逻辑，只是改成走文件路径，失败时 `release()` 再重建。
5. **`android:largeHeap="true"`**：抠图仍要整图解码（3200 万像素上限）、逐行写透明 PNG，给堆多留余量。

## 4. 测试

新增 `OrtModelLoaderTest`（4 条，Robolectric 真跑 assets→filesDir）：拷贝字节数一致、第二次不重写（mtime 不变）、
截断文件会被重拷且不留 `.part`、不同资产不重名。
合计 **68 个测试全过**（v1.3.3 的 64 + 4）。

## 5. 需要告知用户的两点

- 首次点「高清 1024」会先把 170MB 模型从 APK 解到应用私有目录，**要留出约 200MB 可用空间**，这一步只做一次（之后直接读文件）。
- 4GB 内存的设备上 1024 推理仍然慢（CPU，无 NNAPI 加速），大图建议先用「轻量 320」确认效果再换高清。

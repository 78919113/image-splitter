# handoff_v1.3/kotlin-draft 状态

这 6 个文件是 v1.3.0 开发中的**草稿**，已在 v1.3.0 交付中全部并入
`app/src/main/java/com/doubao/imagesplitter/`，并在并入时修掉了交接文档列出的已知问题：

| 草稿文件 | 并入目标 | 并入时修的问题 |
| --- | --- | --- |
| `ImageIo.kt` | `ImageIo.kt` | 补齐 `saveBitmapWithExactName`（原来只调用未实现） |
| `MultiSplitEngine.kt` | `MultiSplitEngine.kt` | 依赖的 `saveBitmapWithExactName` 已实现；错误信息与进度回调保留 |
| `ImageInspector.kt` | `ImageInspector.kt` | 去掉 `InputStream.readNBytes`（Android 33+ 才有），改为自写有界读取 |
| `CutoutEngine.kt` | `CutoutEngine.kt` | 直接复用已 `internal` 的 `PngStreamWriter` 并显式 `finish()` |
| `ImageToolboxEngine.kt` | `ImageToolboxEngine.kt` | 直接复用 `CompressionPlanner`（内部已实现二分搜索） |
| `SrModel.kt` | `SrModel.kt` | 三个模型共用分块推理，`SuperResolutionEngine` 改成吃 `model` 参数 |

**不要再从这里直接编译**，也不要以为放在 `app/src` 外就算功能完成；
上面的 `app/src/main/java/...` 才是唯一生效的源码。保留本目录只为追溯草稿原貌。

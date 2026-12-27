package com.doubao.imagesplitter

import com.doubao.imagesplitter.ui.partFileName

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class LoadedImage(
    val uri: Uri,
    val fileName: String,
    val width: Int,
    val height: Int,
    val preview: ImageBitmap,
)

data class SplitterUiState(
    val image: LoadedImage? = null,
    val loadingImage: Boolean = false,
    val message: String? = null,
    val error: String? = null,

    // 切图
    val cutMode: CutMode = CutMode.HALF,
    val cutDirection: SplitDirection = SplitDirection.VERTICAL,
    val halfPosition: Int = 0,
    val cutLines: List<Int> = emptyList(),
    val activeCut: Int = -1,
    val gridRows: Int = 3,
    val gridCols: Int = 3,
    val sliceSize: Int = 1000,
    val overlap: Int = 0,
    /** 抖音图文无缝：整图先按两倍目标比例居中裁好，再一切两半，平台不会补黑边 */
    val douyinSeamless: Boolean = false,
    val douyinTarget: DouyinTarget = DouyinTarget.RATIO_3_4,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val presets: List<CutPreset> = emptyList(),
    val saving: Boolean = false,
    val cutProgressText: String = "",
    val savedParts: List<SavedImagePart> = emptyList(),
    /** false = 切图只在应用私有目录里，点「保存全部」才进相册 */
    val cutSaved: Boolean = false,
    /** 宫格发布向导：是否按 3×3 顺序展示 + 分享顺序 */
    val gridGuided: Boolean = false,

    // 输出规格（切图 / 批量共用）
    val specMaxEdgeEnabled: Boolean = false,
    val specMaxEdge: Int = 4096,
    val specMaxBytesEnabled: Boolean = false,
    val specMaxMb: Int = 5,
    val specFormat: ExportFormat = ExportFormat.PNG,
    val specPadEnabled: Boolean = false,
    val specPadPercent: Int = 4,
    /** 每块切完自动裁掉四周纯色边（黑边/白边） */
    val specTrimEdges: Boolean = false,

    // 批量队列
    val batchItems: List<BatchItem> = emptyList(),
    val batchRunning: Boolean = false,
    val batchProgressText: String = "",
    val batchSavedAll: Boolean = false,

    // 超分
    val srModel: SrModel = SrModel.GENERAL_LIGHT,
    val srScale: Int = 2,
    val srRunning: Boolean = false,
    val srProgress: Float = 0f,
    val srProgressText: String = "",
    val srResult: SavedImagePart? = null,
    /** false = 已生成但还没进相册，可以放心改参数重跑 */
    val srSaved: Boolean = false,
    val srPreview: ImageBitmap? = null,
    val compareFraction: Float = 0.5f,
    /** 100% 细节视窗的中心（归一化 0..1，相对原图） */
    val detailViewX: Float = 0.5f,
    val detailViewY: Float = 0.5f,
    /** true = 看超分后，false = 看原图放大；两者共用同一区域 */
    val detailShowSuper: Boolean = true,
    /** 1:1 取样块（只由滑块松手触发解码，拖滑块时只移动预览框） */
    val detailOriginal: ImageBitmap? = null,
    val detailSuper: ImageBitmap? = null,
    val detailCropLabel: String = "",
    val detailCropLoading: Boolean = false,

    // 抠图
    val cutoutModel: MattingModel = MattingModel.HIGH,
    val cutoutInvert: Boolean = false,
    val cutoutEdge: Float = 0.3f,
    val cutoutRunning: Boolean = false,
    val cutoutProgress: Float = 0f,
    val cutoutProgressText: String = "",
    val cutoutResult: SavedImagePart? = null,
    val cutoutSaved: Boolean = false,
    val cutoutPreview: ImageBitmap? = null,
    val cutoutNote: String? = null,

    // 拼接与格式
    val stitchUris: List<Uri> = emptyList(),
    val stitchThumbs: List<ImageBitmap> = emptyList(),
    val stitchDirection: StitchDirection = StitchDirection.VERTICAL,
    val stitchGap: Int = 0,
    val stitchBackgroundIndex: Int = 0,
    val stitchRunning: Boolean = false,
    val stitchProgressText: String = "",
    val stitchResult: SavedImagePart? = null,
    /** 网格模板：启用后按 cols 列自动排行，与「上下/左右拼接」互斥 */
    val stitchGridMode: Boolean = false,
    val stitchCols: Int = 2,

    val exportFormat: ExportFormat = ExportFormat.JPG,
    val exportQuality: Int = 90,
    val targetSizeEnabled: Boolean = false,
    val targetSizeMb: Int = 2,
    val convertRunning: Boolean = false,
    val convertProgressText: String = "",
    val convertResult: ConvertResult? = null,

    // 取色与信息
    val info: ImageInfoDetails? = null,
    val palette: List<Int> = emptyList(),
    val pickedColor: Int? = null,
    val pickedPoint: Pair<Int, Int>? = null,
    val picking: Boolean = false,
)

class SplitterViewModel(application: Application) : AndroidViewModel(application) {

    private val presetStore = CutPresetStore(application)
    private val _uiState = MutableStateFlow(
        SplitterUiState(presets = presetStore.load()),
    )
    val uiState: StateFlow<SplitterUiState> = _uiState.asStateFlow()

    private var srJob: Job? = null
    private var cutoutJob: Job? = null
    private var stitchJob: Job? = null
    private var convertJob: Job? = null
    private var cropJob: Job? = null
    private var batchJob: Job? = null

    // 分享进来后要跳去哪个页签（0 切图 / 3 拼接），UI 消费后清空
    private val _requestedTab = MutableStateFlow<Int?>(null)
    val requestedTab: StateFlow<Int?> = _requestedTab.asStateFlow()

    init {
        // 长任务前台服务：只要有任务在跑就挂住前台通知，全部结束后自动撤掉
        viewModelScope.launch {
            uiState.collect { st ->
                val title: String? = when {
                    st.saving -> "正在切图导出"
                    st.srRunning -> "正在 AI 超分"
                    st.cutoutRunning -> "正在 AI 抠图"
                    st.stitchRunning -> "正在拼接图片"
                    st.convertRunning -> "正在格式转换"
                    st.batchRunning -> "正在批量切图"
                    else -> null
                }
                val text = listOf(
                    st.cutProgressText,
                    st.srProgressText,
                    st.cutoutProgressText,
                    st.stitchProgressText,
                    st.convertProgressText,
                    st.batchProgressText,
                ).firstOrNull { it.isNotBlank() } ?: "正在处理…"
                val app = getApplication<Application>()
                if (title != null) {
                    LongTasks.start(app, title, text)
                } else {
                    LongTasks.stop(app)
                }
            }
        }
    }

    fun requestTab(tab: Int) {
        _requestedTab.value = tab
    }

    fun consumeRequestedTab() {
        _requestedTab.value = null
    }

    // ------------------------------------------------------- 撤销 / 重做

    private data class CutSnapshot(
        val mode: CutMode,
        val direction: SplitDirection,
        val halfPosition: Int,
        val cutLines: List<Int>,
        val gridRows: Int,
        val gridCols: Int,
        val sliceSize: Int,
        val overlap: Int,
    )

    private val undoStack = ArrayDeque<CutSnapshot>()
    private val redoStack = ArrayDeque<CutSnapshot>()
    /** 同一次拖动（滑杆/拖切线）只压一次快照，松手时由 UI 调 endCutGesture 解锁。 */
    private var gestureTag: String? = null

    private fun snapshotOf(state: SplitterUiState) = CutSnapshot(
        mode = state.cutMode,
        direction = state.cutDirection,
        halfPosition = state.halfPosition,
        cutLines = state.cutLines,
        gridRows = state.gridRows,
        gridCols = state.gridCols,
        sliceSize = state.sliceSize,
        overlap = state.overlap,
    )

    private fun pushCutUndo() {
        undoStack.addLast(snapshotOf(_uiState.value))
        while (undoStack.size > 20) undoStack.removeFirst()
        redoStack.clear()
        syncHistoryFlags()
    }

    private fun syncHistoryFlags() {
        _uiState.update {
            it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty())
        }
    }

    /** 拖动开始时调一次（内部按 tag 去重），保证一次拖动只留一格历史。 */
    fun beginCutGesture(tag: String) {
        if (gestureTag == tag) return
        gestureTag = tag
        pushCutUndo()
    }

    fun endCutGesture() {
        gestureTag = null
    }

    private fun restore(snapshot: CutSnapshot) {
        _uiState.update {
            it.copy(
                cutMode = snapshot.mode,
                cutDirection = snapshot.direction,
                halfPosition = snapshot.halfPosition,
                cutLines = snapshot.cutLines,
                gridRows = snapshot.gridRows,
                gridCols = snapshot.gridCols,
                sliceSize = snapshot.sliceSize,
                overlap = snapshot.overlap,
                savedParts = emptyList(),
                cutSaved = false,
            )
        }
    }

    fun undoCut() {
        val previous = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(snapshotOf(_uiState.value))
        restore(previous)
        syncHistoryFlags()
    }

    fun redoCut() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(snapshotOf(_uiState.value))
        restore(next)
        syncHistoryFlags()
    }

    // ------------------------------------------------------- 切法预设

    fun saveCurrentAsPreset() {
        val state = _uiState.value
        val image = state.image ?: return
        val total = if (state.cutDirection == SplitDirection.VERTICAL) image.width else image.height
        val preset = CutPreset(
            label = presetLabel(state),
            mode = state.cutMode,
            direction = state.cutDirection,
            halfRatio = state.halfPosition.toFloat() / total.coerceAtLeast(1),
            cutRatios = state.cutLines.map { it.toFloat() / total.coerceAtLeast(1) },
            gridRows = state.gridRows,
            gridCols = state.gridCols,
            sliceSize = state.sliceSize,
            overlap = state.overlap,
        )
        val existing = state.presets.filterNot { it.label == preset.label }
        val next = (listOf(preset) + existing).take(12)
        presetStore.save(next)
        _uiState.update { it.copy(presets = next, message = "已存为预设：${preset.label}") }
    }

    fun applyPreset(preset: CutPreset) {
        val image = _uiState.value.image ?: return
        pushCutUndo()
        val total = if (preset.direction == SplitDirection.VERTICAL) image.width else image.height
        val half = (preset.halfRatio * total).roundToInt().coerceIn(1, (total - 1).coerceAtLeast(1))
        val lines = preset.cutRatios
            .map { (it * total).roundToInt().coerceIn(1, (total - 1).coerceAtLeast(1)) }
            .distinct()
            .sorted()
        _uiState.update {
            it.copy(
                cutMode = preset.mode,
                cutDirection = preset.direction,
                halfPosition = half,
                cutLines = lines,
                activeCut = if (preset.mode == CutMode.MULTI && lines.isNotEmpty()) 0 else -1,
                gridRows = preset.gridRows,
                gridCols = preset.gridCols,
                sliceSize = preset.sliceSize.coerceIn(64, maxOf(64, total)),
                overlap = preset.overlap,
                savedParts = emptyList(),
                cutSaved = false,
                message = "已套用预设：${preset.label}",
            )
        }
    }

    fun deletePreset(label: String) {
        val next = _uiState.value.presets.filterNot { it.label == label }
        presetStore.save(next)
        _uiState.update { it.copy(presets = next, message = "已删除预设：$label") }
    }

    private fun presetLabel(state: SplitterUiState): String = when (state.cutMode) {
        CutMode.HALF -> if (state.cutDirection == SplitDirection.VERTICAL) "对半 · 竖切" else "对半 · 横切"
        CutMode.MULTI -> "多刀 ${state.cutLines.size + 1} 块"
        CutMode.GRID -> "宫格 ${state.gridRows}×${state.gridCols}"
        CutMode.FIXED -> "定高 ${state.sliceSize}" + if (state.overlap > 0) " · 重叠 ${state.overlap}" else ""
        else -> "切法"
    }


    /** 参数一改/重跑/换图，就把还没发布（没点保存）的成果删掉，避免相册里堆一堆没确认的文件。 */
    private fun discardUnsavedResults() {
        val state = _uiState.value
        state.srResult?.takeIf { !state.srSaved }?.let { ImageIo.discardPendingPart(getApplication(), it) }
        state.cutoutResult?.takeIf { !state.cutoutSaved }?.let { ImageIo.discardPendingPart(getApplication(), it) }
        if (!state.cutSaved) state.savedParts.forEach { ImageIo.discardPendingPart(getApplication(), it) }
    }

    // ------------------------------------------------------------------ 选图

    fun selectImage(uri: Uri) {
        discardUnsavedResults()
        srJob?.cancel()
        cutoutJob?.cancel()
        cropJob?.cancel()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    loadingImage = true,
                    error = null,
                    message = null,
                    savedParts = emptyList(),
                    srResult = null,
                    srPreview = null,
                    srRunning = false,
                    srProgress = 0f,
                    srProgressText = "",
                    cutoutResult = null,
                    cutoutPreview = null,
                    cutoutRunning = false,
                    cutoutProgress = 0f,
                    cutoutProgressText = "",
                    convertResult = null,
                    pickedColor = null,
                    pickedPoint = null,
                    detailOriginal = null,
                    detailSuper = null,
                    gridGuided = false,
                )
            }

            try {
                val fileName = queryFileName(uri)
                val dimensions = withContext(Dispatchers.IO) {
                    ImageSplitter.readDimensions(getApplication(), uri)
                } ?: throw IllegalStateException("无法读取图片尺寸或图片流不可访问")

                val preview = withContext(Dispatchers.IO) {
                    ImageSplitter.decodePreview(getApplication(), uri).asImageBitmap()
                }

                val info = withContext(Dispatchers.IO) {
                    runCatching { ImageInspector.inspect(getApplication(), uri) }.getOrNull()
                }

                val palette = withContext(Dispatchers.IO) {
                    runCatching { extractPalette(uri) }.getOrDefault(emptyList())
                }

                _uiState.update { current ->
                    val direction = current.cutDirection
                    current.copy(
                        image = LoadedImage(
                            uri = uri,
                            fileName = fileName,
                            width = dimensions.width,
                            height = dimensions.height,
                            preview = preview,
                        ),
                        halfPosition = halfPositionOf(dimensions.width, dimensions.height, direction),
                        cutLines = defaultCutLines(dimensions.width, dimensions.height, direction),
                        activeCut = -1,
                        sliceSize = defaultSliceSize(dimensions.height),
                        overlap = 0,
                        loadingImage = false,
                        savedParts = emptyList(),
                        info = info,
                        palette = palette,
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        loadingImage = false,
                        error = "预览失败：${error.message ?: error.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    private fun extractPalette(uri: Uri): List<Int> {
        val app = getApplication<Application>()
        val bitmap = runCatching { ImageSplitter.decodePreview(app, uri, maxEdge = 720) }.getOrNull()
            ?: return emptyList()
        return try {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            ColorMath.dominantColors(pixels, count = 5)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    // ------------------------------------------------------------------ 切图

    fun setCutMode(mode: CutMode) {
        if (_uiState.value.cutMode == mode) return
        val image = _uiState.value.image ?: return
        pushCutUndo()
        _uiState.update { current ->
            current.copy(
                cutMode = mode,
                savedParts = emptyList(),
                cutProgressText = "",
                cutLines = if (mode == CutMode.MULTI && current.cutLines.isEmpty()) {
                    defaultCutLines(image.width, image.height, current.cutDirection)
                } else {
                    current.cutLines
                },
                activeCut = if (mode == CutMode.MULTI) 0.coerceAtMost((current.cutLines.size - 1).coerceAtLeast(-1)) else -1,
            )
        }
    }

    fun setCutDirection(direction: SplitDirection) {
        val image = _uiState.value.image ?: return
        if (_uiState.value.cutDirection == direction) return
        pushCutUndo()
        _uiState.update {
            it.copy(
                cutDirection = direction,
                halfPosition = halfPositionOf(image.width, image.height, direction),
                cutLines = defaultCutLines(image.width, image.height, direction),
                activeCut = -1,
                savedParts = emptyList(),
            )
        }
    }

    fun setHalfPosition(position: Int) {
        val image = _uiState.value.image ?: return
        beginCutGesture("half")
        val total = if (_uiState.value.cutDirection == SplitDirection.VERTICAL) image.width else image.height
        val safe = position.coerceIn(1, (total - 1).coerceAtLeast(1))
        _uiState.update { it.copy(halfPosition = safe, savedParts = emptyList()) }
    }

    fun resetHalfToCenter() {
        val image = _uiState.value.image ?: return
        pushCutUndo()
        _uiState.update {
            it.copy(
                halfPosition = halfPositionOf(image.width, image.height, it.cutDirection),
                savedParts = emptyList(),
            )
        }
    }

    fun moveCutLine(index: Int, position: Int) {
        val image = _uiState.value.image ?: return
        beginCutGesture("line-$index")
        val total = if (_uiState.value.cutDirection == SplitDirection.VERTICAL) image.width else image.height
        val safe = position.coerceIn(1, (total - 1).coerceAtLeast(1))
        _uiState.update { current ->
            if (index !in current.cutLines.indices) {
                current
            } else {
                val next = current.cutLines.toMutableList().also { it[index] = safe }.sorted()
                current.copy(cutLines = next, activeCut = next.indexOf(safe), savedParts = emptyList())
            }
        }
    }

    fun selectCutLine(index: Int) {
        _uiState.update { it.copy(activeCut = index) }
    }

    /** 在最宽的一段中间插入一条新切线；已有切线最多 8 条。 */
    fun addCutLine(atPosition: Int? = null) {
        pushCutUndo()
        val image = _uiState.value.image ?: return
        val direction = _uiState.value.cutDirection
        val total = if (direction == SplitDirection.VERTICAL) image.width else image.height
        val existing = _uiState.value.cutLines
        if (existing.size >= 8) {
            _uiState.update { it.copy(error = "最多 8 条切线（可切成 9 块）") }
            return
        }
        val bounds = listOf(0) + existing + total
        val widest = bounds.zipWithNext().maxByOrNull { (a, b) -> b - a }
        val fallback = widest?.let { (a, b) -> a + (b - a) / 2 } ?: (total / 2)
        val position = (atPosition ?: fallback).coerceIn(1, (total - 1).coerceAtLeast(1))
        if (existing.contains(position)) return
        val next = (existing + position).sorted()
        _uiState.update {
            it.copy(
                cutLines = next,
                activeCut = next.indexOf(position),
                savedParts = emptyList(),
            )
        }
    }

    fun removeActiveCutLine() {
        pushCutUndo()
        val current = _uiState.value
        val index = current.activeCut
        if (index !in current.cutLines.indices) return
        val next = current.cutLines.filterIndexed { i, _ -> i != index }
        _uiState.update {
            it.copy(
                cutLines = next,
                activeCut = if (next.isEmpty()) -1 else index.coerceAtMost(next.size - 1),
                savedParts = emptyList(),
            )
        }
    }

    fun setGridRows(rows: Int) {
        pushCutUndo()
        val image = _uiState.value.image
        val maxRows = maxOf(1, minOf(9, image?.height ?: 9))
        _uiState.update { it.copy(gridRows = rows.coerceIn(1, maxRows), savedParts = emptyList()) }
    }

    fun setGridCols(cols: Int) {
        pushCutUndo()
        val image = _uiState.value.image
        val maxCols = maxOf(1, minOf(9, image?.width ?: 9))
        _uiState.update { it.copy(gridCols = cols.coerceIn(1, maxCols), savedParts = emptyList()) }
    }

    fun applyNineGrid() {
        pushCutUndo()
        _uiState.update { it.copy(gridRows = 3, gridCols = 3, savedParts = emptyList()) }
    }

    fun setSliceSize(size: Int) {
        val image = _uiState.value.image ?: return
        beginCutGesture("slice")
        val total = if (_uiState.value.cutDirection == SplitDirection.VERTICAL) image.width else image.height
        _uiState.update {
            it.copy(
                sliceSize = size.coerceIn(64, maxOf(64, total)),
                overlap = it.overlap.coerceAtMost(maxOverlap(it.sliceSize)),
                savedParts = emptyList(),
            )
        }
    }

    fun setDouyinSeamless(enabled: Boolean) {
        _uiState.update { it.copy(douyinSeamless = enabled) }
        invalidateCutResult()
    }

    fun setDouyinTarget(target: DouyinTarget) {
        _uiState.update { it.copy(douyinTarget = target) }
        invalidateCutResult()
    }

    fun setOverlap(overlap: Int) {
        beginCutGesture("overlap")
        _uiState.update {
            it.copy(overlap = overlap.coerceIn(0, maxOverlap(it.sliceSize)), savedParts = emptyList())
        }
    }

    // ------------------------------------------------------------------ 输出规格

    fun outputSpec(): OutputSpec {
        val s = _uiState.value
        return OutputSpec(
            maxEdge = if (s.specMaxEdgeEnabled) s.specMaxEdge.coerceIn(64, 20000) else null,
            maxBytes = if (s.specMaxBytesEnabled) s.specMaxMb.coerceIn(1, 200) * 1024L * 1024L else null,
            format = s.specFormat,
            padFraction = if (s.specPadEnabled) s.specPadPercent.coerceIn(0, 12) / 100f else 0f,
        )
    }

    private fun invalidateCutResult() {
        discardUnsavedResults()
        _uiState.update { it.copy(savedParts = emptyList(), cutSaved = false) }
    }

    fun setSpecMaxEdgeEnabled(enabled: Boolean) {
        _uiState.update { it.copy(specMaxEdgeEnabled = enabled) }
        invalidateCutResult()
    }

    fun setSpecMaxEdge(edge: Int) {
        beginCutGesture("specEdge")
        _uiState.update { it.copy(specMaxEdge = edge.coerceIn(64, 20000)) }
        invalidateCutResult()
    }

    fun setSpecMaxBytesEnabled(enabled: Boolean) {
        _uiState.update { it.copy(specMaxBytesEnabled = enabled) }
        invalidateCutResult()
    }

    fun setSpecMaxMb(mb: Int) {
        beginCutGesture("specMb")
        _uiState.update { it.copy(specMaxMb = mb.coerceIn(1, 200)) }
        invalidateCutResult()
    }

    fun setSpecFormat(format: ExportFormat) {
        _uiState.update { it.copy(specFormat = format) }
        invalidateCutResult()
    }

    fun setSpecPadEnabled(enabled: Boolean) {
        _uiState.update { it.copy(specPadEnabled = enabled) }
        invalidateCutResult()
    }

    fun setSpecTrimEdges(enabled: Boolean) {
        _uiState.update { it.copy(specTrimEdges = enabled) }
        invalidateCutResult()
    }

    fun setSpecPadPercent(percent: Int) {
        beginCutGesture("specPad")
        _uiState.update { it.copy(specPadPercent = percent.coerceIn(0, 12)) }
        invalidateCutResult()
    }

    // ------------------------------------------------------------------ 批量队列

    fun addBatchUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val dims = runCatching { ImageSplitter.readDimensions(app, uri) }.getOrNull()
                    val name = uri.lastPathSegment?.substringAfterLast('/') ?: "image_${System.currentTimeMillis() % 10000}"
                    BatchItem(
                        uri = uri,
                        fileName = name,
                        width = dims?.width ?: 0,
                        height = dims?.height ?: 0,
                        status = if (dims == null) BatchStatus.FAILED else BatchStatus.PENDING,
                        note = if (dims == null) "读不到尺寸，可能不是图片" else "",
                    )
                }
            }
            _uiState.update { st ->
                val merged = st.batchItems + added.filter { item -> st.batchItems.none { it.uri == item.uri } }
                st.copy(
                    batchItems = merged.take(30),
                    batchSavedAll = false,
                    message = "已加入 ${added.size} 张到批量队列，共 ${merged.take(30).size} 张",
                )
            }
        }
    }

    fun removeBatchAt(index: Int) {
        if (_uiState.value.batchRunning) return
        val state = _uiState.value
        val item = state.batchItems.getOrNull(index) ?: return
        item.parts.forEach { ImageIo.discardPendingPart(getApplication(), it) }
        _uiState.update { st ->
            st.copy(batchItems = st.batchItems.filterIndexed { i, _ -> i != index }, batchSavedAll = false)
        }
    }

    fun clearBatchQueue() {
        if (_uiState.value.batchRunning) return
        val state = _uiState.value
        state.batchItems.forEach { item -> item.parts.forEach { ImageIo.discardPendingPart(getApplication(), it) } }
        _uiState.update { it.copy(batchItems = emptyList(), batchSavedAll = false, batchProgressText = "") }
    }

    fun cancelBatch() {
        batchJob?.cancel()
        batchJob = null
        _uiState.update { it.copy(batchRunning = false, batchProgressText = "已取消批量切图") }
    }

    /** 按当前切法 + 输出规格，把队列里的每张图依次切出来，全部先留在待保存目录。 */
    fun startBatch() {
        val state = _uiState.value
        if (state.batchRunning) return
        if (state.batchItems.none { it.status == BatchStatus.PENDING || it.status == BatchStatus.FAILED }) return
        val spec = outputSpec()

        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(batchRunning = true, batchSavedAll = false, batchProgressText = "准备批量切图…", error = null)
            }
            var failures = 0
            var done = 0
            try {
                state.batchItems.forEachIndexed { index, item ->
                    val current = _uiState.value.batchItems.getOrNull(index) ?: item
                    if (current.status == BatchStatus.SAVED || current.status == BatchStatus.DONE) return@forEachIndexed
                    _uiState.update { st ->
                        st.copy(
                            batchItems = st.batchItems.mapIndexed { i, it2 ->
                                if (i == index) it2.copy(status = BatchStatus.RUNNING, note = "正在规划切分…") else it2
                            },
                        )
                    }
                    try {
                        if (item.width <= 0 || item.height <= 0) throw IllegalStateException("读不到图片尺寸")
                        val plan = CutPlanner.planRects(
                            width = item.width,
                            height = item.height,
                            spec = CutSpec(
                                mode = state.cutMode,
                                direction = state.cutDirection,
                                halfPosition = state.halfPosition,
                                cutLines = state.cutLines,
                                gridRows = state.gridRows,
                                gridCols = state.gridCols,
                                sliceSize = state.sliceSize,
                                overlap = state.overlap,
                            ),
                        )
                        val parts = MultiSplitEngine.splitAndSave(
                            context = getApplication(),
                            uri = item.uri,
                            rects = plan.map { it.first },
                            labels = plan.map { it.second },
                            baseFileName = item.fileName,
                            publish = false,
                            spec = spec,
                            trimEdges = state.specTrimEdges,
                        ) { partDone, total ->
                            _uiState.update { st ->
                                st.copy(batchProgressText = "${index + 1}/${state.batchItems.size} 张 · 第 $partDone/$total 块")
                            }
                        }
                        done++
                        _uiState.update { st ->
                            st.copy(
                                batchItems = st.batchItems.mapIndexed { i, it2 ->
                                    if (i == index) {
                                        it2.copy(status = BatchStatus.DONE, parts = parts, note = "${parts.size} 块 · ${spec.summary}")
                                    } else {
                                        it2
                                    }
                                },
                                batchProgressText = "已完成 $done 张",
                            )
                        }
                    } catch (error: Throwable) {
                        if (error is CancellationException) throw error
                        failures++
                        _uiState.update { st ->
                            st.copy(
                                batchItems = st.batchItems.mapIndexed { i, it2 ->
                                    if (i == index) {
                                        it2.copy(
                                            status = BatchStatus.FAILED,
                                            note = error.message ?: error.javaClass.simpleName,
                                        )
                                    } else {
                                        it2
                                    }
                                },
                            )
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        batchRunning = false,
                        batchProgressText = "",
                        message = if (failures == 0) {
                            "批量切图完成，共 $done 张（还在待保存里），确认后点「保存全部到相册」"
                        } else {
                            "完成 $done 张，失败 $failures 张，失败原因已标在对应条目上"
                        },
                    )
                }
            } finally {
                batchJob = null
            }
        }
    }

    /** 把批量队列里所有已生成的块发布进相册。 */
    fun saveBatchResults() {
        val state = _uiState.value
        if (state.batchRunning || state.batchSavedAll) return
        val targets = state.batchItems.filter { it.status == BatchStatus.DONE && it.parts.isNotEmpty() }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(batchProgressText = "正在保存批量成果到相册…") }
            var savedCount = 0
            var failed = 0
            withContext(Dispatchers.IO) {
                state.batchItems.forEachIndexed { index, item ->
                    if (item.status != BatchStatus.DONE || item.parts.isEmpty()) return@forEachIndexed
                    val published = item.parts.mapNotNull { part ->
                        runCatching {
                            ImageIo.publishPendingPart(getApplication(), part, ImageIo.mimeTypeFor(part.fileName))
                        }.getOrNull()
                    }
                    if (published.size == item.parts.size) {
                        savedCount += published.size
                        _uiState.update { st ->
                            st.copy(
                                batchItems = st.batchItems.mapIndexed { i, it2 ->
                                    if (i == index) {
                                        it2.copy(status = BatchStatus.SAVED, parts = published, note = "已进相册")
                                    } else {
                                        it2
                                    }
                                },
                            )
                        }
                    } else {
                        failed += item.parts.size - published.size
                    }
                }
            }
            _uiState.update {
                it.copy(
                    batchProgressText = "",
                    batchSavedAll = failed == 0,
                    message = if (failed == 0) {
                        "已把 $savedCount 张批量切图存到 相册/Pictures/图片分割"
                    } else {
                        "已保存 $savedCount 张，$failed 张失败，可再点一次重试"
                    },
                )
            }
        }
    }

    fun saveCutResult() {
        val state = _uiState.value
        val image = state.image ?: return
        if (state.saving) return
        discardUnsavedResults()
        _uiState.update { it.copy(cutSaved = false) }

        if (state.douyinSeamless && state.cutMode == CutMode.HALF && state.cutDirection == SplitDirection.VERTICAL) {
            viewModelScope.launch {
                _uiState.update {
                    it.copy(saving = true, error = null, message = null, cutProgressText = "正在按抖音图文比例裁整图…")
                }
                try {
                    val parts = withContext(Dispatchers.IO) {
                        DouyinSeamless.build(
                            context = getApplication(),
                            image = image,
                            target = state.douyinTarget,
                            baseFileName = image.fileName,
                        ) { done, total ->
                            _uiState.update { it.copy(cutProgressText = "正在导出第 $done / $total 张") }
                        }
                    }
                    _uiState.update {
                        it.copy(
                            saving = false,
                            savedParts = parts,
                            cutSaved = false,
                            cutProgressText = "",
                            message = "已生成 2 张（${state.douyinTarget.summary}，还没进相册）。确认没问题再点「保存全部到相册」。",
                        )
                    }
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    _uiState.update {
                        it.copy(
                            saving = false,
                            cutProgressText = "",
                            error = "抖音图文导出失败：${error.message ?: error.javaClass.simpleName}",
                        )
                    }
                }
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(saving = true, error = null, message = null, cutProgressText = "正在规划切分区域…") }
            try {
                val plan = CutPlanner.planRects(
                    width = image.width,
                    height = image.height,
                    spec = CutSpec(
                        mode = state.cutMode,
                        direction = state.cutDirection,
                        halfPosition = state.halfPosition,
                        cutLines = state.cutLines,
                        gridRows = state.gridRows,
                        gridCols = state.gridCols,
                        sliceSize = state.sliceSize,
                        overlap = state.overlap,
                    ),
                )
                val parts = withContext(Dispatchers.IO) {
                    MultiSplitEngine.splitAndSave(
                        context = getApplication(),
                        uri = image.uri,
                        rects = plan.map { it.first },
                        labels = plan.map { it.second },
                        baseFileName = image.fileName,
                        publish = false,
                        spec = outputSpec(),
                        trimEdges = state.specTrimEdges,
                    ) { done, total ->
                        _uiState.update {
                            it.copy(cutProgressText = "正在导出第 $done / $total 块（原像素无损 PNG）")
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        saving = false,
                        savedParts = parts,
                        cutSaved = false,
                        cutProgressText = "",
                        message = "已生成 ${parts.size} 张切图（还没进相册）。确认没问题再点「保存全部到相册」。",
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        saving = false,
                        cutProgressText = "",
                        error = "切分失败：${error.message ?: error.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    /** 只保存某一张（用户只想留其中一两块时用）。 */
    fun saveCutPart(part: SavedImagePart) {
        if (part.uri.scheme == "content") return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    ImageIo.publishPendingPart(getApplication(), part, ImageIo.mimeTypeFor(part.fileName))
                }.getOrNull()
            }
            if (saved == null) {
                _uiState.update { it.copy(message = "这一张保存失败，请重试") }
                return@launch
            }
            _uiState.update { st ->
                val list = st.savedParts.map { if (it.uri == part.uri) saved else it }
                st.copy(
                    savedParts = list,
                    cutSaved = list.all { it.uri.scheme == "content" },
                    message = "已保存 1 张到 相册/Pictures/图片分割",
                )
            }
        }
    }

    /** 把这一批切图复制进相册（逐张发布），完成后列表里的 uri 换成相册地址。 */
    /**
     * 把这一批切图复制进相册。
     * 传了 [prefix] 就按「前缀_01、前缀_02…」顺序命名，不传沿用切分时自动起的名字。
     */
    fun saveCutResults(prefix: String? = null, start: Int = 1, digits: Int = 2, reverse: Boolean = false) {
        val state = _uiState.value
        if (state.cutSaved || state.savedParts.isEmpty() || state.saving) return
        viewModelScope.launch {
            _uiState.update { it.copy(saving = true, cutProgressText = "正在保存到相册…") }
            val saved = withContext(Dispatchers.IO) {
                val results = mutableListOf<SavedImagePart>()
                var failed = 0
                state.savedParts.forEachIndexed { index, part ->
                    val target = if (prefix == null) {
                        part
                    } else {
                        part.copy(
                            fileName = partFileName(prefix, index, start, digits, state.savedParts.size, reverse),
                            label = partFileName(prefix, index, start, digits, state.savedParts.size, reverse).removeSuffix(".png"),
                        )
                    }
                    val published = runCatching {
                        ImageIo.publishPendingPart(getApplication(), target, ImageIo.mimeTypeFor(target.fileName))
                    }.getOrNull()
                    if (published != null) results.add(published) else failed++
                }
                results to failed
            }
            _uiState.update {
                it.copy(
                    saving = false,
                    cutProgressText = "",
                    savedParts = saved.first,
                    cutSaved = saved.first.isNotEmpty() && saved.first.all { it.uri.scheme == "content" } &&
                        saved.first.size == state.savedParts.size,
                    message = if (saved.second == 0) {
                        "已保存 ${saved.first.size} 张到 相册/Pictures/图片分割"
                    } else {
                        "有 ${saved.second} 张保存失败，可再点一次重试"
                    },
                )
            }
        }
    }

    // ------------------------------------------------------------------ 超分

    fun setSrModel(model: SrModel) {
        if (_uiState.value.srRunning) return
        discardUnsavedResults()
        _uiState.update {
            it.copy(
                srModel = model,
                srResult = null,
                srPreview = null,
                detailOriginal = null,
                detailSuper = null,
                detailViewX = 0.5f,
                detailViewY = 0.5f,
            )
        }
    }

    fun setSrScale(scale: Int) {
        if (scale != 2 && scale != 4) return
        if (_uiState.value.srRunning) return
        discardUnsavedResults()
        _uiState.update { it.copy(srScale = scale, srResult = null, srPreview = null) }
    }

    fun startSuperResolution() {
        discardUnsavedResults()
        _uiState.update { it.copy(srSaved = false) }
        val state = _uiState.value
        val image = state.image ?: return
        if (state.srRunning) return

        val planError = SuperResolutionMath.validatePlan(image.width, image.height, state.srScale)
        if (planError != null) {
            _uiState.update { it.copy(error = planError) }
            return
        }

        srJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    srRunning = true,
                    srProgress = 0f,
                    srProgressText = "正在加载 ${state.srModel.title} 模型…",
                    srResult = null,
                    srPreview = null,
                    detailOriginal = null,
                    detailSuper = null,
                    error = null,
                    message = null,
                )
            }

            var lastPercent = -1
            try {
                val result = SuperResolutionEngine.upscale(
                    context = getApplication(),
                    uri = image.uri,
                    baseFileName = image.fileName,
                    model = state.srModel,
                    scale = state.srScale,
                    publish = false,
                ) { done, total ->
                    val percent = if (total > 0) (done * 100L / total).toInt() else 100
                    if (percent != lastPercent) {
                        lastPercent = percent
                        _uiState.update {
                            it.copy(
                                srProgress = if (total > 0) done.toFloat() / total else 0f,
                                srProgressText = "分块重建 $done / $total · $percent%",
                            )
                        }
                    }
                }

                val previewBitmap = withContext(Dispatchers.IO) {
                    runCatching { ImageSplitter.decodePreview(getApplication(), result.uri, maxEdge = 1600) }.getOrNull()
                }

                _uiState.update {
                    it.copy(
                        srRunning = false,
                        srProgress = 1f,
                        srProgressText = "完成",
                        srResult = result,
                        srSaved = false,
                        srPreview = previewBitmap?.asImageBitmap(),
                        compareFraction = 0.5f,
                        detailOriginal = null,
                        detailSuper = null,
                        message = "超分已完成（还没进相册）。满意就点「保存到相册」，不满意直接换模型/倍率重跑。",
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) {
                    _uiState.update {
                        it.copy(srRunning = false, srProgress = 0f, srProgressText = "已取消")
                    }
                    throw error
                }
                _uiState.update {
                    it.copy(
                        srRunning = false,
                        srProgress = 0f,
                        srProgressText = "",
                        error = "超分失败：${error.message ?: error.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    /** 手动保存：把已生成但还处于 pending（相册不可见）的成果真正发布。 */
    fun saveSrResult() {
        val state = _uiState.value
        val part = state.srResult ?: return
        if (state.srSaved) return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    ImageIo.publishPendingPart(getApplication(), part, ImageIo.mimeTypeFor(part.fileName))
                }.getOrNull()
            }
            _uiState.update {
                if (saved != null) {
                    it.copy(srResult = saved, srSaved = true, message = "已保存到 相册/Pictures/图片分割")
                } else {
                    it.copy(message = "保存失败，请重试")
                }
            }
        }
    }

    fun cancelSuperResolution() {
        srJob?.cancel()
    }

    fun setCompareFraction(fraction: Float) {
        _uiState.update { it.copy(compareFraction = fraction.coerceIn(0f, 1f)) }
    }

    fun setDetailShowSuper(showSuper: Boolean) {
        if (_uiState.value.detailShowSuper == showSuper) return
        _uiState.update { it.copy(detailShowSuper = showSuper) }
    }

    /** 滑块拖动时只挪预览框：不解码，所以绝对不卡。 */
    fun setDetailPosition(fx: Float, fy: Float) {
        val image = _uiState.value.image ?: return
        _uiState.update {
            it.copy(
                detailViewX = fx.coerceIn(0f, 1f),
                detailViewY = fy.coerceIn(0f, 1f),
            )
        }
    }

    /** 松手后才真正裁这块 1:1（原图 + 超分同区域），尺寸由 UI 的视窗像素换算成原图像素传进来。 */
    fun loadDetailCrop(scale: Int, viewW: Float, viewH: Float) {
        val state = _uiState.value
        val image = state.image ?: return
        val sr = state.srResult ?: return
        if (viewW <= 0f || viewH <= 0f) return
        val s = scale.coerceAtLeast(1)
        val origW = (viewW / s).coerceAtLeast(8f)
        val origH = (viewH / s).coerceAtLeast(8f)
        val left = (state.detailViewX * image.width - origW / 2f)
            .coerceIn(0f, (image.width - origW).coerceAtLeast(0f)).roundToInt()
        val top = (state.detailViewY * image.height - origH / 2f)
            .coerceIn(0f, (image.height - origH).coerceAtLeast(0f)).roundToInt()
        val rect = Rect(left, top, (left + origW.roundToInt()).coerceAtMost(image.width), (top + origH.roundToInt()).coerceAtMost(image.height))
        if (rect.width() <= 0 || rect.height() <= 0) return

        cropJob?.cancel()
        cropJob = viewModelScope.launch {
            _uiState.update { it.copy(detailCropLoading = true) }
            try {
                val srRect = Rect(
                    (rect.left * s).coerceIn(0, (sr.width - 1).coerceAtLeast(0)),
                    (rect.top * s).coerceIn(0, (sr.height - 1).coerceAtLeast(0)),
                    (rect.right * s).coerceIn(1, sr.width),
                    (rect.bottom * s).coerceIn(1, sr.height),
                )
                val pair = withContext(Dispatchers.IO) {
                    val original = runCatching {
                        ImageInspector.cropExactRegion(getApplication(), image.uri, rect)
                    }.getOrNull()
                    val superBitmap = runCatching {
                        ImageInspector.cropExactRegion(getApplication(), sr.uri, srRect)
                    }.getOrNull()
                    original to superBitmap
                }
                _uiState.update {
                    it.copy(
                        detailCropLoading = false,
                        detailOriginal = pair.first?.asImageBitmap(),
                        detailSuper = pair.second?.asImageBitmap(),
                        detailCropLabel = "原图 ${rect.width()} × ${rect.height()} px",
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(detailCropLoading = false, error = "细节加载失败：${error.message ?: error.javaClass.simpleName}")
                }
            }
        }
    }

    // ------------------------------------------------------------------ 抠图

    /** 换模型就清掉上一张结果，避免拿旧模型的抠图去对比新模型。 */
    fun setCutoutModel(model: MattingModel) {
        if (_uiState.value.cutoutModel == model) return
        discardUnsavedResults()
        _uiState.update {
            it.copy(
                cutoutModel = model,
                cutoutResult = null,
                cutoutPreview = null,
                cutoutNote = null,
            )
        }
    }

    /** 反相只影响下一次抠图，所以顺手清掉旧结果，避免拿反相前后的图互相误导。 */
    fun setCutoutInvert(invert: Boolean) {
        if (_uiState.value.cutoutInvert == invert) return
        discardUnsavedResults()
        _uiState.update {
            it.copy(cutoutInvert = invert, cutoutResult = null, cutoutPreview = null, cutoutNote = null)
        }
    }

    fun setCutoutEdge(edge: Float) {
        _uiState.update { it.copy(cutoutEdge = edge.coerceIn(0f, 1f)) }
    }

    fun startCutout() {
        discardUnsavedResults()
        val state = _uiState.value
        val image = state.image ?: return
        if (state.cutoutRunning) return

        cutoutJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    cutoutRunning = true,
                    cutoutProgress = 0f,
                    cutoutProgressText = "准备中…",
                    cutoutResult = null,
                    cutoutPreview = null,
                    cutoutNote = null,
                    error = null,
                    message = null,
                )
            }
            try {
                val result = CutoutEngine.cutout(
                    context = getApplication(),
                    uri = image.uri,
                    baseFileName = image.fileName,
                    edgeStrength = state.cutoutEdge,
                    model = state.cutoutModel,
                    invertMask = state.cutoutInvert,
                    publish = false,
                ) { progress, text ->
                    _uiState.update {
                        it.copy(cutoutProgress = progress.coerceIn(0f, 1f), cutoutProgressText = text)
                    }
                }
                _uiState.update {
                    it.copy(
                        cutoutRunning = false,
                        cutoutProgress = 1f,
                        cutoutProgressText = "完成",
                        cutoutResult = result.part,
                        cutoutSaved = false,
                        cutoutPreview = result.preview,
                        cutoutNote = result.sizeNote,
                        message = "抠图已完成（还没进相册）。满意就点「保存到相册」，不满意调完参数重跑。",
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) {
                    _uiState.update { it.copy(cutoutRunning = false, cutoutProgress = 0f, cutoutProgressText = "已取消") }
                    throw error
                }
                _uiState.update {
                    it.copy(
                        cutoutRunning = false,
                        cutoutProgress = 0f,
                        cutoutProgressText = "",
                        error = "抠图失败：${error.message ?: error.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    fun saveCutout() {
        val state = _uiState.value
        val part = state.cutoutResult ?: return
        if (state.cutoutSaved) return
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    ImageIo.publishPendingPart(getApplication(), part, ImageIo.mimeTypeFor(part.fileName))
                }.getOrNull()
            }
            _uiState.update {
                if (saved != null) {
                    it.copy(cutoutResult = saved, cutoutSaved = true, message = "已保存到 相册/Pictures/图片分割")
                } else {
                    it.copy(message = "保存失败，请重试")
                }
            }
        }
    }

    fun cancelCutout() {
        cutoutJob?.cancel()
    }

    // ------------------------------------------------------------------ 拼接

    fun addStitchUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val merged = (_uiState.value.stitchUris + uris).distinct().take(20)
        _uiState.update { it.copy(stitchUris = merged, stitchResult = null) }
        viewModelScope.launch {
            val thumbs = withContext(Dispatchers.IO) {
                merged.mapNotNull { uri ->
                    runCatching {
                        ImageSplitter.decodePreview(getApplication(), uri, maxEdge = 320).asImageBitmap()
                    }.getOrNull()
                }
            }
            _uiState.update { it.copy(stitchThumbs = thumbs) }
        }
    }

    /** 交换两张待拼接图片的顺序，缩略条同步跟着走。 */
    fun moveStitch(from: Int, to: Int) {
        val current = _uiState.value
        if (from !in current.stitchUris.indices || to !in current.stitchUris.indices || from == to) return
        val uris = current.stitchUris.toMutableList().apply {
            val a = this[from]
            this[from] = this[to]
            this[to] = a
        }
        val thumbs = current.stitchThumbs.toMutableList().apply {
            if (from in indices && to in indices) {
                val a = this[from]
                this[from] = this[to]
                this[to] = a
            }
        }
        _uiState.update {
            it.copy(stitchUris = uris, stitchThumbs = thumbs, stitchResult = null)
        }
    }

    fun removeStitchAt(index: Int) {
        val current = _uiState.value.stitchUris
        if (index !in current.indices) return
        val next = current.filterIndexed { i, _ -> i != index }
        _uiState.update {
            it.copy(
                stitchUris = next,
                stitchThumbs = it.stitchThumbs.filterIndexed { i, _ -> i != index },
                stitchResult = null,
            )
        }
    }

    fun clearStitchList() {
        _uiState.update { it.copy(stitchUris = emptyList(), stitchThumbs = emptyList(), stitchResult = null) }
    }

    fun setStitchDirection(direction: StitchDirection) {
        _uiState.update { it.copy(stitchDirection = direction, stitchResult = null) }
    }

    fun setStitchGap(gap: Int) {
        _uiState.update { it.copy(stitchGap = gap.coerceIn(0, 200), stitchResult = null) }
    }

    fun setStitchBackground(index: Int) {
        _uiState.update { it.copy(stitchBackgroundIndex = index.coerceIn(0, 2), stitchResult = null) }
    }

    fun setStitchGridMode(enabled: Boolean) {
        if (_uiState.value.stitchRunning) return
        _uiState.update { it.copy(stitchGridMode = enabled) }
    }

    fun setStitchCols(cols: Int) {
        if (_uiState.value.stitchRunning) return
        _uiState.update { it.copy(stitchCols = cols.coerceIn(1, 6)) }
    }

    fun stitchImages() {
        val state = _uiState.value
        if (state.stitchRunning) return
        val minimum = if (state.stitchGridMode) 1 else 2
        if (state.stitchUris.size < minimum) {
            _uiState.update { it.copy(error = "请至少选择 $minimum 张图片再拼接") }
            return
        }
        val background = when (state.stitchBackgroundIndex) {
            1 -> Color.BLACK
            2 -> Color.TRANSPARENT
            else -> Color.WHITE
        }

        stitchJob = viewModelScope.launch {
            _uiState.update { it.copy(stitchRunning = true, stitchProgressText = "准备中…", stitchResult = null, error = null) }
            try {
                val result = if (state.stitchGridMode) {
                    ImageToolboxEngine.gridStitch(
                        context = getApplication(),
                        uris = state.stitchUris,
                        cols = state.stitchCols,
                        gapPx = state.stitchGap,
                        backgroundColor = background,
                    ) { progress, text ->
                        _uiState.update { it.copy(stitchProgressText = "$text · ${(progress * 100).toInt()}%") }
                    }
                } else {
                    ImageToolboxEngine.stitch(
                        context = getApplication(),
                        uris = state.stitchUris,
                        direction = state.stitchDirection,
                        gapPx = state.stitchGap,
                        backgroundColor = background,
                    ) { progress, text ->
                        _uiState.update { it.copy(stitchProgressText = "$text · ${(progress * 100).toInt()}%") }
                    }
                }
                _uiState.update {
                    it.copy(
                        stitchRunning = false,
                        stitchProgressText = "",
                        stitchResult = result,
                        message = "拼接结果已保存到 相册/Pictures/图片分割",
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        stitchRunning = false,
                        stitchProgressText = "",
                        error = error.message ?: "拼接失败",
                    )
                }
            }
        }
    }

    fun cancelStitch() {
        stitchJob?.cancel()
    }

    // ------------------------------------------------------------------ 格式转换

    fun setExportFormat(format: ExportFormat) {
        _uiState.update {
            it.copy(
                exportFormat = format,
                targetSizeEnabled = if (format.lossless) false else it.targetSizeEnabled,
                convertResult = null,
            )
        }
    }

    fun setExportQuality(quality: Int) {
        _uiState.update { it.copy(exportQuality = quality.coerceIn(10, 95), convertResult = null) }
    }

    fun setTargetSizeEnabled(enabled: Boolean) {
        val format = _uiState.value.exportFormat
        if (enabled && format.lossless) {
            _uiState.update { it.copy(error = "无损格式不能靠调质量压进指定体积，请选 JPG 或 WebP 有损") }
            return
        }
        _uiState.update { it.copy(targetSizeEnabled = enabled, convertResult = null) }
    }

    fun setTargetSizeMb(mb: Int) {
        _uiState.update { it.copy(targetSizeMb = mb.coerceIn(1, 100), convertResult = null) }
    }

    fun convertCurrentImage() {
        val state = _uiState.value
        val image = state.image ?: return
        if (state.convertRunning) return

        convertJob = viewModelScope.launch {
            _uiState.update { it.copy(convertRunning = true, convertProgressText = "准备中…", convertResult = null, error = null) }
            try {
                val result = ImageToolboxEngine.convert(
                    context = getApplication(),
                    uri = image.uri,
                    baseFileName = image.fileName,
                    format = state.exportFormat,
                    quality = state.exportQuality,
                    targetMaxBytes = if (state.targetSizeEnabled) state.targetSizeMb.toLong() * 1024L * 1024L else null,
                ) { progress, text ->
                    _uiState.update { it.copy(convertProgressText = "$text · ${(progress * 100).toInt()}%") }
                }
                val reached = if (result.reachedTarget) "已达到目标体积" else "已用最低质量仍超过目标体积"
                _uiState.update {
                    it.copy(
                        convertRunning = false,
                        convertProgressText = "",
                        convertResult = result,
                        message = "${result.part.label}：${ImageIo.formatBytes(result.bytes)}，质量 ${result.qualityUsed}（$reached）",
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _uiState.update {
                    it.copy(
                        convertRunning = false,
                        convertProgressText = "",
                        error = "转换失败：${error.message ?: error.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    fun cancelConvert() {
        convertJob?.cancel()
    }

    // ------------------------------------------------------------------ 取色

    /** [previewX]/[previewY] 为预览图坐标，会换算到原图坐标后精确取色。 */
    fun pickColorAt(previewX: Int, previewY: Int) {
        val state = _uiState.value
        val image = state.image ?: return
        if (state.picking) return
        val previewBitmap = image.preview

        viewModelScope.launch {
            _uiState.update { it.copy(picking = true) }
            try {
                val originalX = (previewX.toLong() * image.width / maxOf(1, previewBitmap.width)).toInt()
                    .coerceIn(0, image.width - 1)
                val originalY = (previewY.toLong() * image.height / maxOf(1, previewBitmap.height)).toInt()
                    .coerceIn(0, image.height - 1)
                val color = withContext(Dispatchers.IO) {
                    ImageInspector.pixelColorAt(getApplication(), image.uri, originalX, originalY)
                }
                _uiState.update {
                    it.copy(
                        picking = false,
                        pickedColor = color,
                        pickedPoint = originalX to originalY,
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                _uiState.update { it.copy(picking = false, error = "取色失败：${error.message ?: error.javaClass.simpleName}") }
            }
        }
    }

    fun refreshPalette() {
        val image = _uiState.value.image ?: return
        viewModelScope.launch {
            val palette = withContext(Dispatchers.IO) {
                runCatching { extractPalette(image.uri) }.getOrDefault(emptyList())
            }
            _uiState.update { it.copy(palette = palette) }
        }
    }

    // ------------------------------------------------------------------ 通用

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    private fun maxOverlap(sliceSize: Int): Int = (sliceSize / 2).coerceAtLeast(0)

    private fun defaultSliceSize(total: Int): Int {
        val segments = 6
        return (total / segments).coerceIn(64, total.coerceAtLeast(64))
    }

    private fun halfPositionOf(width: Int, height: Int, direction: SplitDirection): Int {
        return when (direction) {
            SplitDirection.VERTICAL -> width / 2
            SplitDirection.HORIZONTAL -> height / 2
        }.coerceAtLeast(1)
    }

    private fun defaultCutLines(width: Int, height: Int, direction: SplitDirection): List<Int> {
        val total = if (direction == SplitDirection.VERTICAL) width else height
        return listOf(total / 3, (total * 2) / 3).map { it.coerceIn(1, (total - 1).coerceAtLeast(1)) }.distinct().sorted()
    }

    private fun queryFileName(uri: Uri): String {
        return runCatching {
            getApplication<Application>().contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: "image"
    }
}

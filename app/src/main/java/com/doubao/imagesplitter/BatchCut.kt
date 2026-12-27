package com.doubao.imagesplitter

enum class BatchStatus(val label: String) {
    PENDING("排队中"),
    RUNNING("正在切"),
    DONE("已生成"),
    SAVED("已进相册"),
    FAILED("失败"),
}

/** 批量队列里的一项：一张图 + 它按当前切法生成的全部块（先留在待保存目录）。 */
data class BatchItem(
    val uri: android.net.Uri,
    val fileName: String,
    val width: Int = 0,
    val height: Int = 0,
    val status: BatchStatus = BatchStatus.PENDING,
    val note: String = "",
    val parts: List<SavedImagePart> = emptyList(),
)

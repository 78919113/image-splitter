package com.doubao.imagesplitter

enum class SrModel(
    val assetPath: String,
    val title: String,
    val shortLabel: String,
    val outputTag: String,
    val heavy: Boolean,
    val description: String,
) {
    GENERAL_LIGHT(
        assetPath = "models/real_esrgan_general_x4v3.onnx",
        title = "轻量通用",
        shortLabel = "轻量",
        outputTag = "超分",
        heavy = false,
        description = "约 5MB，速度最快，适合日常快速放大。",
    ),
    GENERAL_FULL(
        assetPath = "models/real_esrgan_x4plus.onnx",
        title = "高清通用",
        shortLabel = "高清",
        outputTag = "高清超分",
        heavy = true,
        description = "Real-ESRGAN x4plus 完整 23 层模型，照片纹理更细腻，但计算量大、速度较慢。",
    ),
    ANIME(
        assetPath = "models/realesrgan_x4plus_anime_6b.onnx",
        title = "动漫插画",
        shortLabel = "动漫",
        outputTag = "动漫超分",
        heavy = false,
        description = "Anime6B 二次元插画专用模型，线稿和色块边缘更干净，不重绘角色五官。",
    ),
}

package com.doubao.imagesplitter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一套可复用的切图参数。像素值统一存成相对原图的比值（0..1），
 * 这样同一套预设换一张不同尺寸的图也能按比例落在对的位置。
 */
data class CutPreset(
    val label: String,
    val mode: CutMode,
    val direction: SplitDirection,
    val halfRatio: Float,
    val cutRatios: List<Float>,
    val gridRows: Int,
    val gridCols: Int,
    val sliceSize: Int,
    val overlap: Int,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("label", label)
        put("mode", mode.name)
        put("direction", direction.name)
        put("halfRatio", halfRatio.toDouble())
        put("cutRatios", JSONArray(cutRatios.map { it.toDouble() }))
        put("gridRows", gridRows)
        put("gridCols", gridCols)
        put("sliceSize", sliceSize)
        put("overlap", overlap)
    }

    companion object {
        fun fromJson(json: JSONObject): CutPreset? = runCatching {
            CutPreset(
                label = json.getString("label"),
                mode = CutMode.valueOf(json.getString("mode")),
                direction = SplitDirection.valueOf(json.getString("direction")),
                halfRatio = json.getDouble("halfRatio").toFloat(),
                cutRatios = json.getJSONArray("cutRatios").let { array ->
                    (0 until array.length()).map { array.getDouble(it).toFloat() }
                },
                gridRows = json.getInt("gridRows"),
                gridCols = json.getInt("gridCols"),
                sliceSize = json.getInt("sliceSize"),
                overlap = json.getInt("overlap"),
            )
        }.getOrNull()
    }
}

/** 预设落盘：一个 JSON 数组塞进 SharedPreferences，最多留 12 条。 */
class CutPresetStore(context: Context) {

    private val prefs = context.getSharedPreferences("cut_presets", Context.MODE_PRIVATE)

    fun load(): List<CutPreset> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { CutPreset.fromJson(array.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun save(presets: List<CutPreset>) {
        val array = JSONArray()
        presets.take(MAX).forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "list"
        const val MAX = 12
    }
}

package com.doubao.imagesplitter.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 给"显示用"的大图压一份小图。
 *
 * 原图预览可能长边 2560、超分结果可能是原图 4 倍（轻松过 8000px），
 * Compose 每帧都要采样这张纹理：纹理过大时 GPU 采不动，甚至超过 4096 上限被迫走软件绘制，
 * 整页就跟着卡。这里按"显示尺寸够用"降采样一次，之后每帧采样的都是小纹理。
 *
 * 降采样放在 Default 线程做，首帧仍用原图，不闪白。
 */
@Composable
fun rememberStageBitmap(source: ImageBitmap, maxEdge: Int = 1080): ImageBitmap {
    if (max(source.width, source.height) <= maxEdge) return source
    val state by produceState<ImageBitmap>(initialValue = source, source, maxEdge) {
        val scaled = withContext(Dispatchers.Default) {
            runCatching {
                val longest = max(source.width, source.height)
                val ratio = maxEdge.toFloat() / longest
                val w = (source.width * ratio).roundToInt().coerceAtLeast(1)
                val h = (source.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(source.asAndroidBitmap(), w, h, true).asImageBitmap()
            }.getOrNull()
        }
        if (scaled != null) value = scaled
    }
    return state
}

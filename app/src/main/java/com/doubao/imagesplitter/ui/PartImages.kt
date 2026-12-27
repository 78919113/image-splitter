package com.doubao.imagesplitter.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.ImageSplitter
import com.doubao.imagesplitter.SavedImagePart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiLightbox
import ui.feice.mochi.basic.MochiLightboxState
import ui.feice.mochi.basic.MochiSkeleton
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.theme.MochiTheme

/**
 * 结果图的缩略位图缓存：按「uri@maxEdge」缓存少量近期解码结果，
 * 列表滚出滚回时不必反复走 BitmapRegionDecoder。上限按条目数控制，条目本身都很小。
 */
private object PartBitmapCache {
    private const val MAX_ENTRIES = 48
    private val map = object : LinkedHashMap<String, ImageBitmap>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(key: String): ImageBitmap? = map[key]

    @Synchronized
    fun put(key: String, value: ImageBitmap) {
        map[key] = value
    }
}

/** 异步解码一张结果图的缩略位图；解码期间返回 `null`，调用方用骨架屏占位。 */
@Composable
fun rememberPartBitmap(
    uri: Uri,
    maxEdge: Int = 480,
): ImageBitmap? {
    val context = LocalContext.current
    val key = "${uri}@$maxEdge"
    val cached = PartBitmapCache.get(key)
    if (cached != null) return cached
    val state by produceState<ImageBitmap?>(initialValue = null, key) {
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                ImageSplitter.decodePreview(context, uri, maxEdge).asImageBitmap()
            }.getOrNull()
        }
        if (decoded != null) PartBitmapCache.put(key, decoded)
        value = decoded
    }
    return state
}

/** 结果缩略图：圆角裁切 + 解码期骨架屏，点按由外层处理（一般是打开全屏查看）。 */
@Composable
fun PartThumb(
    part: SavedImagePart,
    modifier: Modifier = Modifier,
    maxEdge: Int = 480,
    corner: Dp = Ui.RadiusThumb,
) {
    val bitmap = rememberPartBitmap(part.uri, maxEdge)
    Box(
        modifier = modifier.clip(RoundedCornerShape(corner)),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = part.fileName,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            // 静态占位：MochiSkeleton 是无限 shimmer 动画，缩略图一多就会一直请求帧
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MochiTheme.colorScheme.surfaceContainerHigh),
            )
        }
    }
}

/**
 * 一批结果图的全屏查看器：从缩略图位置放大到全屏，双指/双击放大细节，下拉缩回。
 * [keys] 与 [parts] 一一对应的稳定 key，用文件名即可。
 */
@Composable
fun PartsLightbox(
    state: MochiLightboxState,
    parts: List<SavedImagePart>,
) {
    if (parts.isEmpty()) return
    val activeKey = state.activeKey
    val activePart = parts.firstOrNull { it.fileName == activeKey }
    val aspect = activePart?.let { it.width.toFloat() / it.height.coerceAtLeast(1).toFloat() } ?: 1f
    MochiLightbox(
        state = state,
        targetAspectRatio = aspect.coerceAtLeast(0.2f),
        caption = { key ->
            parts.firstOrNull { it.fileName == key }?.let { part ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "${part.label} · ${part.width} × ${part.height} px",
                        style = MochiTheme.textStyles.subhead,
                    )
                    Text(
                        text = part.fileName,
                        style = MochiTheme.textStyles.footnote,
                    )
                }
            }
        },
    ) { key ->
        val part = parts.firstOrNull { it.fileName == key }
        if (part != null) {
            val bitmap = rememberPartBitmap(part.uri, maxEdge = 2048)
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = part.fileName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .background(MochiTheme.colorScheme.surfaceContainerHigh),
                    )
                }
            }
        }
    }
}

/** 单张结果图的全屏查看（超分 / 抠图这类一次只有一张的成果）。 */
@Composable
fun SingleImageLightbox(
    state: MochiLightboxState,
    bitmap: ImageBitmap?,
    aspect: Float,
    caption: String?,
) {
    MochiLightbox(
        state = state,
        targetAspectRatio = aspect.coerceAtLeast(0.2f),
        caption = caption?.let { text ->
            { _: Any ->
                Text(text = text, style = MochiTheme.textStyles.subhead)
            }
        },
    ) { _ ->
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "查看大图",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/** 结果区的空态：还没生成时给一句明确的下一步，而不是空白卡片。 */
@Composable
fun ResultHint(text: String) {
    MochiListSection {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Ui.CardPadH, vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = text, style = MochiTheme.textStyles.subhead, color = MochiTheme.colorScheme.onSurfaceVariant)
        }
    }
}

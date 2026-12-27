package com.doubao.imagesplitter

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.doubao.imagesplitter.ui.AppTheme
import com.doubao.imagesplitter.ui.SplitterScreen
import com.doubao.imagesplitter.ui.ThemePreferences
import com.doubao.imagesplitter.ui.rememberImagePickers
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import ui.feice.mochi.effect.content.MochiThemeRevealHost
import ui.feice.mochi.effect.content.rememberMochiThemeRevealState
import ui.feice.mochi.effect.overscroll.ProvideMochiOverscroll
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

class MainActivity : ComponentActivity() {

    /** 分享进来的 Intent（onCreate / onNewIntent 都走这里），由 Compose 侧消费一次。 */
    private var incoming: Intent? by mutableStateOf(null)

    /** singleTop 复用同一个实例时，新的分享也要接住，否则第二次分享进来界面没反应。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        incoming = intent

        setContent {
            // 根主题由「主题设置」页驱动：iOS 原生色走 MochiIosTheme，
            // 壁纸取色 / 自定义色走 MochiTheme + ThemeController，两套都带液态玻璃材质。
            val themePreferences = remember { ThemePreferences(applicationContext) }

            // 切主题走组件库的「从手指处揭开」：拍下当前画面 → 改主题 → 新主题从点下去的地方散开成一个圆，
            // 圆碰到屏幕边就贴边铺开、四角收成屏幕圆角，不会留弧形旧画面在圆角上。
            val themeReveal = rememberMochiThemeRevealState()
            MochiThemeRevealHost(themeReveal, modifier = Modifier.fillMaxSize()) {
            AppTheme(settings = themePreferences.settings) {
                ProvideMochiOverscroll {
                    val viewModel: SplitterViewModel = viewModel()
                    val pickers = rememberImagePickers(viewModel)

                    // 相册/微信「分享」进来的图：单张直接进切图，多张整批进拼接页
                    LaunchedEffect(incoming) {
                        val target = incoming ?: return@LaunchedEffect
                        incoming = null
                        val uris = sharedImageUris(target)
                        if (uris.isEmpty()) return@LaunchedEffect
                        uris.forEach { uri ->
                            runCatching {
                                contentResolver.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                )
                            }
                        }
                        if (uris.size == 1) {
                            viewModel.selectImage(uris.first())
                            viewModel.requestTab(0)
                        } else {
                            viewModel.addStitchUris(uris)
                            viewModel.requestTab(3)
                        }
                    }
                    SplitterScreen(
                        viewModel = viewModel,
                        onPickImage = pickers.pickSingle,
                        onPickMultiple = pickers.pickMultiple,
                        onPickBatch = pickers.pickBatch,
                        themeSettings = themePreferences.settings,
                        onThemeChange = { next -> themeReveal.reveal { themePreferences.apply(next) } },
                        onResetTheme = { themeReveal.reveal { themePreferences.reset() } },
                    )
                }
            }
            }
        }
    }
}

/** 解析 ACTION_SEND / SEND_MULTIPLE 里的图片 URI（ClipData 优先，兼容 EXTRA_STREAM）。 */
private fun MainActivity.sharedImageUris(intent: Intent): List<Uri> {
    val action = intent.action ?: return emptyList()
    if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return emptyList()
    val clip = intent.clipData
    val fromClip = clip?.let { data -> (0 until data.itemCount).mapNotNull { data.getItemAt(it).uri } }
        ?: emptyList()
    val fromExtra: List<Uri> = when (action) {
        Intent.ACTION_SEND -> listOfNotNull(
            @Suppress("DEPRECATION") (intent.extras?.get(Intent.EXTRA_STREAM) as? Uri),
        )
        else -> @Suppress("DEPRECATION") (intent.extras?.get(Intent.EXTRA_STREAM) as? List<*>)
            ?.mapNotNull { it as? Uri }
            ?: emptyList()
    }
    return (fromClip + fromExtra).distinct()
}


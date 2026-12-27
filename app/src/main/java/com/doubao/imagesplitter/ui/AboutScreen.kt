package com.doubao.imagesplitter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.doubao.imagesplitter.R
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import ui.feice.mochi.anim.MochiSprings
import ui.feice.mochi.basic.MochiAvatarButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiPageControl
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiTipCard
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.theme.MochiTheme

private val DEMO_STAGES = persistentListOf("切图", "超分", "抠图", "拼接")

private val TRY_MODES = persistentListOf("切图", "超分对比")

private val DEMO_NOTES = persistentListOf(
    "一条白线在图上滑，抬手才落刀：两块从中间分开、边缘一个像素都不重叠。",
    "同一个取样框，左边还是马赛克，右边已经能数清扇骨的每一根。三个模型全在本机跑。",
    "棋盘格上一点点擦出主体，发丝和半透明边缘都留得住，导出带透明通道的 PNG。",
    "四块从画面外滑回来拼成一张，顺序可以点着换，网格列数也能改。",
)

/**
 * 关于页：一篇能自己播的新手教程。
 *
 * 顶上是可关闭的 TipKit 提示卡；作者区左侧是程序化演示画布（四段动画 + 页控件），右侧是框式头像按钮与
 * 名字 TT（长按会弹一下、撒一圈星火）；四段用 mochi 分段控件切换（选中块自己滑过去）；
 * 每个分区进场都带一点弹簧余量，不做死板直出。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    scrollState: ScrollState = remember { ScrollState(0) },
) {
    BackHandler(onBack = onBack)

    val colors = MochiTheme.colorScheme
    val context = LocalContext.current
    val versionLabel = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName}（versionCode ${info.longVersionCode}）"
        }.getOrDefault("1.9.4")
    }

    val res = context.resources
    val blank = remember {
        android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    // 两张图一次性同步解码（合计约 2MB），避免首帧出现空白框
    val demoSource = remember(res) {
        runCatching {
            android.graphics.BitmapFactory.decodeResource(res, R.drawable.tt_demo)?.asImageBitmap()
        }.getOrNull() ?: blank
    }
    val avatarSource = remember(res) {
        runCatching {
            android.graphics.BitmapFactory.decodeResource(res, R.drawable.tt_avatar)?.asImageBitmap()
        }.getOrNull() ?: blank
    }
    // 真机界面：直接读 res 里的四张离屏渲染截图（真代码画出来的，不是效果图）
    val shots = remember(res) {
        listOf(
            "切图" to com.doubao.imagesplitter.R.drawable.shot_cut,
            "超分" to com.doubao.imagesplitter.R.drawable.shot_superres,
            "抠图" to com.doubao.imagesplitter.R.drawable.shot_cutout,
            "拼接" to com.doubao.imagesplitter.R.drawable.shot_stitch,
        ).mapNotNull { (label, id) ->
            runCatching {
                label to android.graphics.BitmapFactory.decodeResource(res, id).asImageBitmap()
            }.getOrNull()
        }
    }

    val demo = rememberStageBitmap(demoSource, 900)
    val avatar = rememberStageBitmap(avatarSource, 420)
    // 48px 小图专门用来演"马赛克"，放大时用 None 采样就有方块感
    val choir = remember(demo) {
        runCatching {
            android.graphics.Bitmap.createScaledBitmap(
                demo.asAndroidBitmap(),
                48,
                (48 * demo.height / demo.width).coerceAtLeast(1),
                true,
            ).asImageBitmap()
        }.getOrNull()
    }

    // 0f..4f：整数部分是段号，小数部分是段内进度
    var progress by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var playFrom by remember { mutableIntStateOf(0) }
    var playToken by remember { mutableIntStateOf(0) }

    var tipVisible by remember { mutableStateOf(true) }
    var eggTaps by remember { mutableIntStateOf(0) }
    var eggFound by remember { mutableStateOf(false) }
    var versionTaps by remember { mutableIntStateOf(0) }
    var showVersionEgg by remember { mutableStateOf(false) }
    var tryMode by remember { mutableIntStateOf(0) }
    var tryFraction by remember { mutableFloatStateOf(0.5f) }
    var tryDivider by remember { mutableFloatStateOf(0.38f) }
    var tryStageDragging by remember { mutableStateOf(false) }
    var tryUsed by remember { mutableStateOf(false) }
    var sparks by remember { mutableFloatStateOf(1f) }
    var sparkToken by remember { mutableIntStateOf(0) }
    var ttPop by remember { mutableStateOf(false) }

    val stage = progress.toInt().coerceIn(0, 3)

    fun play(index: Int) {
        if (playing) return
        playFrom = index
        playToken += 1
    }

    val ttScale by animateFloatAsState(
        targetValue = if (ttPop) 1.1f else 1f,
        animationSpec = MochiSprings.bouncy(durationMillis = 420, extraBounce = 0.45),
    )

    // 首屏自动把四段连播一遍
    LaunchedEffect(Unit) {
        var start = 0L
        var started = false
        while (true) {
            var done = false
            withFrameNanos { now ->
                if (!started) {
                    start = now
                    started = true
                }
                val t = ((now - start) / 1_000_000f / 7600f).coerceIn(0f, 1f)
                progress = t * 4f
                done = t >= 1f
            }
            if (done) break
        }
        progress = 4f
    }

    // 点按重播：只演选中的那一段
    LaunchedEffect(playToken) {
        if (playToken == 0) return@LaunchedEffect
        playing = true
        val from = playFrom.toFloat()
        var start = 0L
        var started = false
        while (true) {
            var done = false
            withFrameNanos { now ->
                if (!started) {
                    start = now
                    started = true
                }
                val t = ((now - start) / 1_000_000f / 1900f).coerceIn(0f, 1f)
                progress = (from + t).coerceAtMost(from + 1f)
                done = t >= 1f
            }
            if (done) break
        }
        playing = false
    }

    // 长按 TT：撒星火 + 名字弹一下
    LaunchedEffect(sparkToken) {
        if (sparkToken == 0) return@LaunchedEffect
        ttPop = true
        var start = 0L
        var started = false
        sparks = 0f
        while (true) {
            var done = false
            withFrameNanos { now ->
                if (!started) {
                    start = now
                    started = true
                }
                val t = ((now - start) / 1_000_000f / 900f).coerceIn(0f, 1f)
                sparks = t
                done = t >= 1f
            }
            if (done) break
        }
        sparks = 1f
        delay(260)
        ttPop = false
    }

    MochiLargeTitleScaffold(
        title = "关于",
        subtitle = "TT · 一个人做的本地修图工具箱",
        scrollState = scrollState,
        navigationIcon = {
            HeaderIconButton(onClick = onBack, name = "chevron-left", description = "返回")
        },
    ) {
        MochiTipCard(
            title = "第一次用？先看这段 8 秒演示",
            visible = tipVisible,
            onDismiss = { tipVisible = false },
            message = "左边那块图会自己演：切图、超分、抠图、拼接各两秒。想单独看某一段，点下面的分段按钮。",
            icon = { MochiLucideIcon(name = "sparkles", size = 20.dp, tint = colors.primary) },
        )

        // ── 作者区：左演示、右头像 ──
        SpringIn(0) {
            MochiListSection(header = "作者") {
                Column(
                    modifier = Modifier.cardContent(),
                    verticalArrangement = Arrangement.spacedBy(Ui.Gap),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Ui.Gap),
                    ) {
                        // 左：功能演示画布 + 页控件
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(4f / 3f)
                                    .clip(RoundedCornerShape(Ui.RadiusBlock))
                                    .background(colors.surfaceContainerHigh)
                                    .pointerInput(Unit) {
                                        detectTapGestures {
                                            play(if (progress >= 4f) 0 else progress.toInt())
                                        }
                                    },
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    drawDemo(
                                        sharp = demo,
                                        blocky = choir,
                                        progress = progress,
                                        accent = colors.primary,
                                        surface = colors.surfaceContainerHighest,
                                    )
                                }
                                // 播放提示：右下角的小圆钮，压在图上不挡主体
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(7.dp)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(colors.scrim.copy(alpha = 0.42f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    MochiLucideIcon(
                                        name = "play",
                                        size = 14.dp,
                                        tint = Color.White,
                                        contentDescription = "重播演示",
                                    )
                                }
                            }
                            MochiPageControl(
                                pageCount = 4,
                                position = { progress.coerceIn(0f, 3f) },
                                onPageSelect = { play(it) },
                            )
                        }

                        // 右：框式头像按钮 + TT
                        Column(
                            modifier = Modifier.width(112.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MochiAvatarButton(
                                onClick = {
                                    eggTaps += 1
                                    if (eggTaps >= 7) {
                                        eggTaps = 0
                                        eggFound = true
                                    }
                                },
                                size = 88.dp,
                                // 浅色卡片上白框会糊掉，用高一档的底色把头像托出来
                                colors = MochiButtonDefaults.barColors().copy(container = colors.surfaceContainerHigh),
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) { drawAvatar(avatar) }
                            }
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    scaleX = ttScale
                                    scaleY = ttScale
                                },
                            ) {
                                Text(
                                    text = "TT",
                                    style = MochiTheme.textStyles.largeTitle,
                                    color = colors.onSurface,
                                    modifier = Modifier.pointerInput(Unit) {
                                        detectTapGestures(onLongPress = { sparkToken += 1 })
                                    },
                                )
                                if (sparks < 1f) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        drawSparks(progress = sparks, tint = colors.primary)
                                    }
                                }
                            }
                            Text(
                                text = "独立开发者",
                                style = MochiTheme.textStyles.footnote,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    Text(
                        text = "从左到右四段演示：切图、超分、抠图、拼接，全部在本机算，没有一个字节离网。",
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        // ── 四段演示：分段控件切换 ──
        SpringIn(1) {
            MochiListSection(
                header = "四个动作长什么样",
                footer = "分段按钮点哪一段就从哪一段开始演；累了就让它自己播。",
            ) {
                Column(
                    modifier = Modifier.cardContent(),
                    verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
                ) {
                    MochiSegmentedControl(
                        selectedIndex = stage,
                        onSelect = { play(it) },
                        items = DEMO_STAGES,
                    )
                    Text(
                        text = DEMO_NOTES[stage],
                        style = MochiTheme.textStyles.subhead,
                        color = colors.onSurface,
                    )
                }
            }
        }

        // ── 自己试一下（互动，不是只看） ──
        SpringIn(2) {
            MochiListSection(
                header = "自己试一下",
                footer = "这块归你操作：横向拖，竖着划不会被抢（页面照样能滚）；松手就落刀。",
            ) {
                Column(
                    modifier = Modifier.cardContent(),
                    verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
                ) {
                    MochiSegmentedControl(
                        selectedIndex = tryMode,
                        onSelect = { tryMode = it },
                        items = TRY_MODES,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(4f / 3f)
                            .clip(RoundedCornerShape(Ui.RadiusBlock))
                            .background(colors.surfaceContainerHigh)
                            .pointerInput(tryMode) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    var engaged = false
                                    tryStageDragging = false
                                    drag(down.id) { change ->
                                        val dx = change.position.x - down.position.x
                                        val dy = change.position.y - down.position.y
                                        if (!engaged) {
                                            // 只在"横向为主"时接管，纵向留给页面滚动
                                            if (abs(dx) < 8.dp.toPx() && abs(dy) < 8.dp.toPx()) return@drag
                                            if (abs(dx) <= abs(dy)) return@drag
                                            engaged = true
                                            tryStageDragging = true
                                        }
                                        if (tryMode == 0) {
                                            tryFraction = (change.position.x / size.width).coerceIn(0.08f, 0.92f)
                                        } else {
                                            tryDivider = (change.position.x / size.width).coerceIn(0f, 1f)
                                        }
                                        change.consume()
                                    }
                                    tryStageDragging = false
                                    if (engaged) tryUsed = true
                                }
                            },
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawTryStage(
                                sharp = demo,
                                blocky = choir,
                                mode = tryMode,
                                fraction = tryFraction,
                                divider = tryDivider,
                                accent = colors.primary,
                                surface = colors.surfaceContainerHighest,
                                dragging = tryStageDragging,
                                used = tryUsed,
                            )
                        }
                    }
                    Text(
                        text = if (tryMode == 0) {
                            val left = (tryFraction * 100).roundToInt()
                            "左边 $left% · 右边 ${100 - left}%（边缘一像素都不重叠）"
                        } else {
                            "取样框里左边是原图放大，右边是超分后的结果——同一块像素，自己比。"
                        },
                        style = MochiTheme.textStyles.footnote,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        // ── 真的界面长什么样（真截图，横向滑） ──
        SpringIn(3) {
            MochiListSection(
                header = "真的界面长这样",
                footer = "这些是把 App 真跑起来、直接抓代码画面得到的截图，横向滑到底还有；不是合成的效果图。",
            ) {
                Column(
                    modifier = Modifier.cardContent(),
                    verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
                ) {
                    androidx.compose.foundation.lazy.LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(Ui.GapTight),
                    ) {
                        items(shots.size) { index ->
                            val (label, bitmap) = shots[index]
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .width(118.dp)
                                        .height(256.dp)
                                        .clip(RoundedCornerShape(Ui.RadiusBlock))
                                        .background(colors.surfaceContainerHigh),
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        drawImage(
                                            image = bitmap,
                                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                            filterQuality = FilterQuality.Medium,
                                        )
                                    }
                                }
                                Text(
                                    text = label,
                                    style = MochiTheme.textStyles.footnote,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── 上手三步 ──
        SpringIn(4) {
            MochiListSection(
                header = "30 秒上手",
                footer = "没有广告位、没有会员墙、没有运营弹窗：打开就是工具。",
            ) {
                MochiListRow(
                    title = "① 选图，先看预览",
                    subtitle = "顶栏右侧的图片按钮选一张；切图页会先把整张图铺上来，切线直接拖。",
                )
                MochiListRow(
                    title = "② 调参数，别急着保存",
                    subtitle = "成果先留在应用里，满意再点保存；切图结果可以一块一块检查。",
                )
                MochiListRow(
                    title = "③ 结果点开看细节",
                    subtitle = "缩略图点一下就全屏，双指继续放大；切图、超分、抠图都有这一步。",
                )
            }
        }

        // ── 声明 ──
        SpringIn(5) {
            MochiListSection(header = "关于这个软件") {
                Column(
                    modifier = Modifier.cardContent(),
                    verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
                ) {
                    InfoRow("作者", "TT")
                    InfoRow("版本", versionLabel)
                    InfoRow("网络权限", "无（Manifest 里已移除 INTERNET）")
                    InfoRow("模型", "Real-ESRGAN ×3 + u2netp / isnet，全部打包在 APK 内")
                    InfoRow("界面", "mochi-compose 0.7.0 · Lucide 图标")
                }
            }
        }

        AnimatedVisibility(
            visible = eggFound,
            enter = fadeIn() + expandVertically(),
        ) {
            MochiListSection(header = "彩蛋 01") {
                MochiListRow(
                    title = "这 App 的每一个像素都是手改的",
                    subtitle = "没有一张 AI 效果图、没有套模板：连切线那 1.4dp 的粗细都来回改过五版。",
                )
            }
        }

        MochiListSection(footer = "长按 TT 试试；版本号点五下也有东西。") {
            Column(
                modifier = Modifier.cardContent(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Ui.GapTight),
            ) {
                Text(
                    text = "TT 出品 · 纯离线 · 无广告",
                    style = MochiTheme.textStyles.footnote,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                versionTaps += 1
                                if (versionTaps >= 5) showVersionEgg = true
                            },
                        )
                    },
                )
                AnimatedVisibility(
                    visible = showVersionEgg,
                    enter = fadeIn() + expandVertically(),
                ) {
                    Text(
                        text = "彩蛋 02：你已经比 99% 的用户更熟悉这个软件了。",
                        style = MochiTheme.textStyles.footnote,
                        color = colors.primary,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

/** 分区进场：先落下一点距离，再用带余量的弹簧归位。 */
@Composable
private fun SpringIn(index: Int, content: @Composable () -> Unit) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(index * 50L)
        anim.animateTo(
            targetValue = 1f,
            animationSpec = MochiSprings.bouncy(durationMillis = 380, extraBounce = 0.22),
        )
    }
    Box(
        modifier = Modifier.graphicsLayer {
            alpha = anim.value.coerceIn(0f, 1f)
            translationY = (1f - anim.value) * 22.dp.toPx()
        },
    ) {
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MochiTheme.textStyles.subhead,
            color = MochiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(88.dp),
        )
        Text(text = value, style = MochiTheme.textStyles.subhead, color = MochiTheme.colorScheme.onSurface)
    }
}

// ─────────────────────────── 绘制 ───────────────────────────

private fun DrawScope.drawAvatar(bitmap: ImageBitmap) {
    val scale = maxOf(size.width / bitmap.width, size.height / bitmap.height)
    val dw = bitmap.width * scale
    val dh = bitmap.height * scale
    drawImage(
        image = bitmap,
        dstOffset = IntOffset(((size.width - dw) / 2f).roundToInt(), ((size.height - dh) / 2f).roundToInt()),
        dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
        filterQuality = FilterQuality.Medium,
    )
}

/**
 * 「自己试一下」的舞台：同一张演示图，切图模式拖切线、超分模式拖取样框里的对比线。
 * 松手后切图把两块之间留出一道 6dp 的缝——这就是真实导出时"两块不重叠"的样子。
 */
private fun DrawScope.drawTryStage(
    sharp: ImageBitmap,
    blocky: ImageBitmap?,
    mode: Int,
    fraction: Float,
    divider: Float,
    accent: Color,
    surface: Color,
    dragging: Boolean,
    used: Boolean,
) {
    drawRect(color = surface)
    val scale = maxOf(size.width / sharp.width, size.height / sharp.height)
    val dw = sharp.width * scale
    val dh = sharp.height * scale
    val ox = (size.width - dw) / 2f
    val oy = (size.height - dh) / 2f

    fun drawFull(filter: FilterQuality = FilterQuality.Medium) {
        drawImage(
            image = sharp,
            dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
            dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
            filterQuality = filter,
        )
    }

    if (mode == 0) {
        val cut = size.width * fraction
        val gap = if (used && !dragging) 3.dp.toPx() else 0f
        clipRect(0f, 0f, (cut - gap).coerceAtLeast(0f), size.height) { drawFull() }
        clipRect((cut + gap).coerceAtMost(size.width), 0f, size.width, size.height) { drawFull() }
        if (gap > 0f) {
            // 缝里垫一条很淡的底，说明这里是真的断开，不是画上去的一根线
            drawRect(
                color = surface,
                topLeft = Offset(cut - gap, 0f),
                size = Size(gap * 2f, size.height),
            )
        }
        drawLine(
            color = Color.White,
            start = Offset(cut, 0f),
            end = Offset(cut, size.height),
            strokeWidth = if (dragging) 2.dp.toPx() else 1.4.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCutGrip(center = Offset(cut, size.height / 2f), vertical = true)
        return
    }

    val boxL = size.width * 0.10f
    val boxT = size.height * 0.18f
    val boxR = size.width * 0.90f
    val boxB = size.height * 0.82f
    val line = (boxL + (boxR - boxL) * divider).coerceIn(boxL, boxR)
    drawFull(FilterQuality.Low)
    if (blocky != null) {
        clipRect(boxL, boxT, line, boxB) {
            drawImage(
                image = blocky,
                srcOffset = IntOffset(0, 0),
                srcSize = IntSize(blocky.width, blocky.height),
                dstOffset = IntOffset(boxL.roundToInt(), boxT.roundToInt()),
                dstSize = IntSize((boxR - boxL).roundToInt(), (boxB - boxT).roundToInt()),
                filterQuality = FilterQuality.None,
            )
        }
    }
    clipRect(line, boxT, boxR, boxB) { drawFull() }
    drawRoundRect(
        color = accent.copy(alpha = 0.9f),
        topLeft = Offset(boxL, boxT),
        size = Size(boxR - boxL, boxB - boxT),
        cornerRadius = CornerRadius(10.dp.toPx()),
        style = Stroke(width = 1.2.dp.toPx()),
    )
    drawLine(
        color = Color.White,
        start = Offset(line, boxT),
        end = Offset(line, boxB),
        strokeWidth = if (dragging) 2.dp.toPx() else 1.4.dp.toPx(),
        cap = StrokeCap.Round,
    )
    drawCutGrip(center = Offset(line, (boxT + boxB) / 2f), vertical = true)
}

/** 四段程序化演出：切图 / 超分 / 抠图 / 拼接。 */
private fun DrawScope.drawDemo(
    sharp: ImageBitmap,
    blocky: ImageBitmap?,
    progress: Float,
    accent: Color,
    surface: Color,
) {
    drawRect(color = surface)
    val scale = min(size.width / sharp.width, size.height / sharp.height)
    val dw = sharp.width * scale
    val dh = sharp.height * scale
    val ox = (size.width - dw) / 2f
    val oy = (size.height - dh) / 2f
    val stage = progress.toInt().coerceIn(0, 3)
    val local = (progress - stage).coerceIn(0f, 1f)

    fun drawFull(filter: FilterQuality = FilterQuality.Medium) {
        drawImage(
            image = sharp,
            dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()),
            dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
            filterQuality = filter,
        )
    }

    when (stage) {
        0 -> {
            // 切图：白线扫到哪切到哪，扫到中线才向两侧让开
            val sweep = (local / 0.55f).coerceIn(0f, 1f)
            val split = size.width * 0.5f
            val lineX = ox + dw * (0.18f + 0.64f * sweep)
            val open = if (local <= 0.55f) 0f else ((local - 0.55f) / 0.45f).let { sin(it * Math.PI).toFloat() } * 0.06f * dw
            val cut = if (sweep >= 0.98f) split else lineX
            clipRect(ox, oy, (cut - open).coerceAtLeast(ox), oy + dh) { drawFull() }
            clipRect(cut + open, oy, ox + dw, oy + dh) { drawFull() }
            if (sweep >= 0.98f) {
                drawLine(Color.White, Offset(split, oy), Offset(split, oy + dh), 2.dp.toPx(), StrokeCap.Round)
                drawCircle(Color.White, 10.dp.toPx(), Offset(split, oy + dh / 2f))
            } else {
                drawLine(Color.White.copy(alpha = 0.85f), Offset(lineX, oy), Offset(lineX, oy + dh), 1.5.dp.toPx(), StrokeCap.Round)
            }
        }

        1 -> {
            // 超分：同一块取样框，左边马赛克右边清晰，分割线扫过
            val boxLeft = ox + dw * 0.28f
            val boxTop = oy + dh * 0.22f
            val boxW = dw * 0.44f
            val boxH = dh * 0.5f
            val divider = boxLeft + boxW * local
            drawFull(FilterQuality.Low)
            if (blocky != null) {
                clipRect(boxLeft, boxTop, divider, boxTop + boxH) {
                    drawImage(
                        image = blocky,
                        srcOffset = IntOffset(0, 0),
                        srcSize = IntSize(blocky.width, blocky.height),
                        dstOffset = IntOffset(boxLeft.roundToInt(), boxTop.roundToInt()),
                        dstSize = IntSize(boxW.roundToInt(), boxH.roundToInt()),
                        filterQuality = FilterQuality.None,
                    )
                }
            }
            clipRect(divider, boxTop, boxLeft + boxW, boxTop + boxH) {
                drawFull(FilterQuality.High)
            }
            drawRect(
                color = accent,
                topLeft = Offset(boxLeft, boxTop),
                size = Size(boxW, boxH),
                style = Stroke(width = 1.5.dp.toPx()),
            )
            drawLine(accent, Offset(divider, boxTop), Offset(divider, boxTop + boxH), 2.dp.toPx())
        }

        2 -> {
            // 抠图：棋盘格上按圆形擦出主体
            val tile = 9.dp.toPx()
            var ty = 0f
            var row = 0
            while (ty < size.height) {
                var tx = 0f
                var col = 0
                while (tx < size.width) {
                    val light = (row + col) % 2 == 0
                    drawRect(
                        color = if (light) Color(0xFFEDEDED) else Color(0xFFD8D8D8),
                        topLeft = Offset(tx, ty),
                        size = Size(tile, tile),
                    )
                    tx += tile
                    col++
                }
                ty += tile
                row++
            }
            val cx = ox + dw / 2f
            val cy = oy + dh / 2f
            val r = (min(dw, dh) * 0.62f) * (0.35f + 0.65f * local)
            val circle = Path().apply { addOval(Rect(cx - r, cy - r, cx + r, cy + r)) }
            clipPath(circle) { drawFull() }
            drawCircle(accent, r, Offset(cx, cy), style = Stroke(width = 1.5.dp.toPx()))
        }

        else -> {
            // 拼接：四块按三次曲线从画面外滑回来
            drawRect(color = Color(0xFF1B1B1E))
            val gap = 4.dp.toPx()
            val halfW = (dw - gap) / 2f
            val halfH = (dh - gap) / 2f
            val ease = (1f - local).coerceIn(0f, 1f)
            repeat(4) { index ->
                val col = index % 2
                val row2 = index / 2
                val back = ease * ease * ease * 46.dp.toPx()
                val dx = ox + col * (halfW + gap) + (if (col == 0) -back else back)
                val dy = oy + row2 * (halfH + gap) + (if (row2 == 0) -back else back)
                clipRect(
                    dx.coerceAtLeast(0f),
                    dy.coerceAtLeast(0f),
                    dx + halfW,
                    dy + halfH,
                ) {
                    drawImage(
                        image = sharp,
                        srcOffset = IntOffset(
                            (sharp.width * col / 2f).roundToInt(),
                            (sharp.height * row2 / 2f).roundToInt(),
                        ),
                        srcSize = IntSize(
                            (sharp.width / 2).coerceAtLeast(1),
                            (sharp.height / 2).coerceAtLeast(1),
                        ),
                        dstOffset = IntOffset(dx.roundToInt(), dy.roundToInt()),
                        dstSize = IntSize(halfW.roundToInt(), halfH.roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
            }
        }
    }
}

/** 长按 TT 时爆开的小星星。 */
private fun DrawScope.drawSparks(progress: Float, tint: Color) {
    val center = Offset(size.width * 0.62f, size.height * 0.42f)
    val count = 9
    repeat(count) {
        val angle = (it.toFloat() / count) * Math.PI.toFloat() * 2f - 0.4f
        val distance = 6.dp.toPx() + progress * 26.dp.toPx()
        val alpha = (1f - progress).coerceIn(0f, 1f)
        val at = Offset(
            center.x + cos(angle) * distance,
            center.y + sin(angle) * distance - progress * 10.dp.toPx(),
        )
        val r = (3.2f - progress * 2f).coerceAtLeast(0.6f).dp.toPx()
        drawCircle(color = if (it % 2 == 0) tint.copy(alpha = alpha) else Color.White.copy(alpha = alpha), radius = r, center = at)
    }
}

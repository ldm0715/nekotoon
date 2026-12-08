package com.nekotoon.app.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.Image
import coil3.compose.AsyncImage
import com.nekotoon.app.data.net.RetryBackoff
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.ui.theme.AiColorOverlay
import com.nekotoon.app.ui.theme.AiTranslateOverlay
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 封面槽位的三种状态。 */
private enum class CoverState { LOADING, LOADED, FAILED }

/**
 * 封面失败后的重试次数。时间表同页图（2 / 4 / 8 秒）。
 *
 * 封面比页图少一档：一屏几十张，全屏失败时每次重试是几十个请求，再往上加没有收益。
 */
private const val MAX_COVER_RETRIES = 3

/**
 * 作品封面。**所有封面的唯一入口**。
 *
 * 之所以要包这一个组件，是因为封面牵扯到工作场合模式的三条分支，
 * 之前 `AlbumGrid` 和 `DownloadTab` 各写了一遍，任何一处写漏都会在
 * 安全模式泄露原图。收在一处之后，"用 [AlbumCover] 就自动合规"。
 *
 * 三条分支：
 * - [com.nekotoon.app.data.prefs.WorkMode.NO_IMAGES] → 只画 `#id`，
 *   **不发任何请求**。刻意用文字而不是灰块，好跟"加载失败"区分开。
 * - [com.nekotoon.app.data.prefs.WorkMode.MOSAIC] → 交给 [workSafeImageModel]，
 *   解码到 24px 再放大。注意原图字节仍会走网络并进 Coil 磁盘缓存。
 * - [com.nekotoon.app.data.prefs.WorkMode.OFF] → 原图。
 *
 * ## 占位不是「一片灰」
 *
 * 底色是 [MaterialTheme.colorScheme.outlineVariant]，**不能改**：
 * `surfaceVariant` 在本主题里被让给了卡片色（浅色下是白），拿它当占位会看不见。
 *
 * 「避免一片灰方块」的正解是**往上面加内容**，分三态：
 * - 加载中 → 慢慢明灭的图片图标（读作"正在加载"）
 * - 加载失败 → 破图图标（读作"坏了"，和加载中一眼分得开）
 * - 成功 → 图片盖住一切
 *
 * ⚠️ [coverUrl] 必须是**换过域名的** URL（见 `coverUrl(...)`）——
 * 原始域名 `*.wnacg.download` 是 NXDOMAIN，直接用会全部加载失败。
 *
 * ## 叠加物按「四个角各占一边」排
 *
 * 版面照官方 App 的卡片：
 *
 * ```
 * ┌──────────────────┐
 * │ [67P]     [类别] │  左上：页码
 * │                  │  右上：类别
 * │      封面         │
 * │                  │  左下：多选标记 + 收藏分组名
 * │ [✓][分组] [♥][⬇] │  右下：收藏 / 缓存 / 队列角标
 * └──────────────────┘
 * ```
 *
 * 四块互不遮挡 —— 每一行都是**一条 `Row` + `SpaceBetween`**，不是各自 `align` 的
 * 独立子项（后者在两块都很宽时会横向叠在一起）。
 *
 * ⚠️ **多选标记在左下角，不在左上角。** 它曾经在左上，2026-09-21 搬下来了：
 * 左上那一格要同时容下「标记 + 页码 + 类别」三样，而标记是其中唯一**不能截断**的
 * （另外两样都能省略号），于是它成了那一格里最硬的一块。左下那格只有分组名，
 * 同样可以截。顺带它离拇指也更近（卡片是 3:4 的竖长方形）。
 *
 * 标题**不在这里**，由调用方画在卡片底面上（见 `AlbumGrid.AlbumCard`）。
 *
 * @param iconSize 占位图标的边长。网格卡（约 165~178dp 宽）用默认值
 *   （[Sizes.IconEmpty]），100dp 的列表 / 下载缩略图要调到 [Sizes.IconRow]，
 *   否则图标会顶满整格。
 * @param favorite 已收藏就画一个 ♥ 角标（右下角）。
 * @param cached 已下完就画一个 ⬇✓ 角标（**`DONE` 才算**，下载中的不算 ——
 *   见 `DownloadRepo.observeDoneIds`）。
 * @param queued 已加入下载队列、但**还没下完**，画一个 ⬇ 角标。
 *   ⚠️ 和 [cached] **共用右下角同一个位置**：两者互斥（`DONE` vs 非 `DONE`），
 *   [cached] 优先。见 `DownloadRepo.observeQueuedIds`。
 * @param badgeSize 角标圆的直径。默认 22dp 配网格卡片；列表视图的缩略图
 *   100dp 宽，那里要传 16.dp。**多选标记也用它** —— 同一张封面上两个叠加物得一样大。
 * @param selected 多选态。**`null` = 不在多选态**；否则**左下角最左**画一个选中标记。
 * @param topStart 左上角胶囊：页码。网格卡传，列表行不传（页数在右栏元信息里）。
 * @param topEnd 右上角胶囊：类别。网格卡和列表行都传。
 * @param bottomStartText 左下角胶囊的文字：收藏分组名。**只有书架「收藏」列的网格卡片**传
 *   —— 列表视图那边不传，理由见 [bottomStartText] 自己的说明。
 */
@Composable
fun AlbumCover(
    coverUrl: String?,
    albumId: Long,
    modifier: Modifier = Modifier,
    coverModel: Any? = null,
    contentScale: ContentScale = ContentScale.Crop,
    contentAlignment: Alignment = Alignment.Center,
    iconSize: Dp = Sizes.IconEmpty,
    favorite: Boolean = false,
    cached: Boolean = false,
    queued: Boolean = false,
    badgeSize: Dp = Sizes.BadgeGrid,
    selected: Boolean? = null,
    /** 左上角胶囊：**页码**（`67P`），合集是话数（`5话`）。 */
    topStart: String? = null,
    /** 左上角胶囊的行首图标。只有合集传（[seriesIconOf]），尺寸由胶囊定。 */
    topStartIcon: ImageVector? = null,
    /** 右上角胶囊：默认类别或紧凑卡页数。 */
    topEnd: String? = null,
    /** 右上角胶囊的行首图标（如合集话数放在右上角时使用）。 */
    topEndIcon: ImageVector? = null,
    /**
     * 左下角的收藏**分组名**。`null` = 不画。
     *
     * 只有书架「收藏」列的**网格卡片**会传。列表视图那边不传，因为这个位置
     * **已经让给了多选标记** —— 两个都是 16dp 的小圆，并排挤在 100dp 缩略图的左下角，
     * 谁也认不出谁（2026-09-21 去掉；原来那边挂的是一个文件夹图标）。
     */
    bottomStartText: String? = null,
    /** 左下角胶囊的行首图标（如推荐卡片把合集话数移至左下角时使用）。 */
    bottomStartIcon: ImageVector? = null,
    /** 已有 AI 翻译成品。 */
    hasMtr: Boolean = false,
    /** 已有 AI 上色成品。 */
    hasMcolor: Boolean = false,
    /** AI 图标徽章落位：推荐卡与列表缩略图在左上，常规网格卡在左下。 */
    aiPosition: AiBadgePosition = AiBadgePosition.BOTTOM_START,
    /** 仅在正常显示模式（WorkMode.OFF）图片加载成功时回调，供沉浸式氛围取色使用。 */
    onImageLoaded: ((Image) -> Unit)? = null,
) {
    val mode = LocalWorkMode.current
    val imageModel = coverModel ?: coverUrl
    val latestOnImageLoaded by rememberUpdatedState(onImageLoaded)
    // 封面来源变了就是另一张图，状态必须重置
    var state by remember(imageModel) { mutableStateOf(CoverState.LOADING) }
    // ⚠️ **`attempt` 必须进 `key`，重试才真的重发** —— 只改一个计数，`ImageRequest` 的数据
    //    没变，`AsyncImagePainter` 认为输入没变不会重启（`ReaderPageImage` 踩过）。
    var attempt by remember(imageModel) { mutableIntStateOf(0) }
    var backingOff by remember(imageModel) { mutableStateOf(false) }
    val retryScope = rememberCoroutineScope()

    // 形变飞行中这张要隐身 —— 真正在飞的是 `MorphFlightOverlay` 里那份。
    // ⚠️ 用 alpha 而不是撤掉节点：**布局不能塌**，`AlbumCard` 还得从这一格量出屏幕矩形。
    // ⚠️ **落定之后要解除隐身**（`landed`）—— 浮层那时已经停手，真身不露出来就是空的；
    //    而且真身会跟着详情页滚，浮层里那张不会。
    //
    // ⚠️⚠️ **`settled` 必须短路在 `key` 命中之后读。** 它是**每帧都在变**的（浮层在写进度）；
    //     无条件读的话，全屏每一张封面都会订阅它 → 整个飞行过程中**每帧全屏重组一次**
    //     （一屏几十张封面）。这就是「感觉有点卡」的来源。
    val morph = LocalMorphFlight.current
    val flyingKey = morph?.key
    val flownAway = flyingKey != null &&
        flyingKey == coverMorphKey(albumId) &&
        !morph.settled

    Box(
        modifier = modifier
            .then(if (flownAway) Modifier.alpha(0f) else Modifier)
            .background(MaterialTheme.colorScheme.outlineVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (imagesSuppressed(mode)) {
            Text(
                text = "#$albumId",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (state != CoverState.LOADED) {
                PlaceholderIcon(
                    imageVector = when (state) {
                        CoverState.FAILED -> Icons.Outlined.BrokenImage
                        else -> Icons.Outlined.Image
                    },
                    size = iconSize,
                    // 只有加载中才明灭；失败是终态，继续闪会让人以为还在重试
                    pulsing = state == CoverState.LOADING,
                )
            }
            // ⚠️ `key(mode)`：换显示级别时**重建**这个图片节点，而不是指望 Coil
            // 自己认出"请求变了、要重画"。实测（见 `reader-image-pipeline-off-main.md`
            // 那一批的调试）出现过请求确实换了、画面却没换的情况；重建是最稳的。
            // 显示级别是低频操作，重建一次的代价无所谓。
            key(mode, attempt) {
                AsyncImage(
                    // 工作场合模式决定原图 / 马赛克；NO_IMAGES 上面已经拦掉了
                    model = workSafeImageModel(imageModel),
                    contentDescription = null,
                    contentScale = contentScale,
                    alignment = contentAlignment,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { result ->
                        state = CoverState.LOADED
                        if (mode == WorkMode.OFF) {
                            latestOnImageLoaded?.invoke(result.result.image)
                        }
                    },
                    onError = {
                        state = CoverState.FAILED
                        // 封面失败后没有任何东西会再碰它（详情页那张一直留在组合里），
                        // 一次瞬时故障就会一直破着 —— 这里补上和页图同源的有限退避。
                        if (!backingOff && attempt < MAX_COVER_RETRIES) {
                            backingOff = true
                            retryScope.launch {
                                delay(RetryBackoff.delayMillis(attempt + 1))
                                attempt += 1
                                state = CoverState.LOADING
                                backingOff = false
                            }
                        }
                    },
                )
            }
        }

        // ---- 四个角 ----
        //
        // 版面照官方 App 的卡片：**页码左上、类别右上**、收藏分组左下、状态角标右下。
        // 四块各占一边，互不遮挡。
        //
        // ⚠️ 每一行都是**一条 `Row` + `SpaceBetween`**，不是「两个各自 `align` 的
        // `Box` 子项」—— 后者在两块都很宽时会横向叠在一起，谁也拦不住。
        //
        // ⚠️ 角标都**不画空位**：没收藏就不占宽。用占位保持对齐的话，
        // 一张什么都没有的封面角上会挂一块看不见的空隙，反而更怪。

        val hasAi = hasMtr || hasMcolor
        val showTopAi = hasAi && aiPosition == AiBadgePosition.TOP_START
        // 多选态下左下角让位给勾选标记，避免叠满
        val showBottomAi = hasAi && aiPosition == AiBadgePosition.BOTTOM_START && selected == null

        val cornerPad = Spacing.xs + Spacing.hairline

        if (topStart != null || showTopAi || topEnd != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart)
                    .padding(cornerPad),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (topStart != null) {
                        CoverCaption(topStart, icon = topStartIcon)
                    }
                    if (showTopAi) {
                        AiCoverBadges(hasMtr = hasMtr, hasMcolor = hasMcolor, size = badgeSize)
                    }
                }
                if (topEnd != null) {
                    CoverCaption(topEnd, Modifier.weight(1f, fill = false), icon = topEndIcon)
                }
            }
        }

        if (selected != null || showBottomAi || bottomStartText != null || favorite || cached || queued) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .padding(cornerPad),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected != null) {
                        CoverCheckMark(checked = selected, size = badgeSize)
                    }
                    if (showBottomAi) {
                        AiCoverBadges(hasMtr = hasMtr, hasMcolor = hasMcolor, size = badgeSize)
                    }
                    if (bottomStartText != null) {
                        CoverCaption(
                            text = bottomStartText,
                            modifier = Modifier.weight(1f, fill = false),
                            icon = bottomStartIcon,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (favorite) {
                        CoverBadge(Icons.Filled.Favorite, "已收藏", badgeSize)
                    }
                    // ⚠️ `cached` 与 `queued` **共用这一个位置**，所以是 `else if` 而不是两个
                    // `if`。两者本来就互斥（`DONE` vs 非 `DONE`），拆成两个 `if` 等于在赌
                    // 数据不会同时成立 —— 真出现的话会并排挂两个角标、把角撑开。
                    if (cached) {
                        CoverBadge(Icons.Filled.DownloadDone, "已缓存", badgeSize)
                    } else if (queued) {
                        CoverBadge(Icons.Filled.Download, "已加入队列", badgeSize)
                    }
                }
            }
        }
    }
}

/**
 * 封面左上角的选中标记。
 *
 * **不用 M3 的 `Checkbox`**：它自带 48dp 的触达热区，压在一张 100dp 宽的缩略图
 * （或网格卡片）上会占掉一大块。这里要的只是一个**状态显示** ——
 * 点击是整行 / 整张卡片的事，所以自己画个小圆，和 [CoverBadge] 同一套做法。
 *
 * 那层半透明黑底同样不能省：封面是任意图片，纯白图形压在浅色封面上会消失。
 */
@Composable
private fun CoverCheckMark(checked: Boolean, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (checked) {
                Icons.Filled.CheckCircle
            } else {
                Icons.Outlined.RadioButtonUnchecked
            },
            contentDescription = if (checked) "已选中" else "未选中",
            tint = Color.White,
            modifier = Modifier.size(size),
        )
    }
}

/**
 * 封面右上角的圆形角标。
 *
 * 底下那层**半透明黑是必须的**：封面是任意一张图，白色图标压在浅色封面上会消失。
 * 用固定的黑而不是主题色，是因为它压的是**图片**不是界面 ——
 * 浅色主题下和深色主题下看到的是同一张图，角标就该是同一个样子。
 */
@Composable
private fun AiCoverBadges(hasMtr: Boolean, hasMcolor: Boolean, size: Dp) {
    if (hasMtr) {
        CoverBadge(
            icon = AiTranslateIcon,
            contentDescription = "AI翻译",
            size = size,
            containerColor = AiTranslateOverlay,
        )
    }
    if (hasMcolor) {
        CoverBadge(
            icon = AiColorIcon,
            contentDescription = "AI上色",
            size = size,
            containerColor = AiColorOverlay,
        )
    }
}

@Composable
private fun CoverBadge(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    containerColor: Color = Color.Black.copy(alpha = 0.55f),
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(size * 0.62f),
        )
    }
}

/**
 * 封面上的文字胶囊（页码 / 类别 / 分组名）。
 *
 * 底下那层半透明黑和 [CoverBadge] 是同一个理由：封面是任意一张图，纯白文字压在
 * 浅色封面上会消失。用固定的黑而不是主题色，是因为它压的是**图片**不是界面 ——
 * 浅色主题下和深色主题下看到的是同一张图，胶囊就该是同一个样子。
 *
 * 形状取 [AppShapes.Chip]（6dp 圆角）而不是 [CircleShape]：它是文字不是图标，
 * 撑成长条之后圆形会让两端的字贴到弧线上。
 *
 * ⚠️ `padding` 必须在 `background` **之后**：反过来的话内边距会落在底色外面，
 * 字贴着黑块的边，看着像底色没铺满。
 */
@Composable
private fun CoverCaption(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.48f), AppShapes.Button)
            .padding(horizontal = Spacing.xs + Spacing.hairline, vertical = Spacing.hairline),
        horizontalArrangement = Arrangement.spacedBy(Spacing.hairline),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            // 语义由文字（「5话」）承担，图标只是一眼认出合集
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(Sizes.IconInline),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PlaceholderIcon(
    imageVector: ImageVector,
    size: Dp,
    pulsing: Boolean,
) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant

    // ⚠️ rememberInfiniteTransition 要无条件调用路径一致 —— 这里靠 if/else 分成两条分支，
    // 是安全的：`pulsing` 在同一个组合位置上不会反复横跳（加载中 → 成功 后图标整个消失）。
    val alpha = if (pulsing) {
        val transition = rememberInfiniteTransition(label = "cover-placeholder")
        val animated by transition.animateFloat(
            initialValue = 0.2f,
            targetValue = 0.5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "cover-placeholder-alpha",
        )
        animated
    } else {
        0.4f
    }

    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = tint.copy(alpha = alpha),
        modifier = Modifier.size(size),
    )
}

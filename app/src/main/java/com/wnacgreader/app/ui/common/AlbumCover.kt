package com.wnacgreader.app.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/** 封面槽位的三种状态。 */
private enum class CoverState { LOADING, LOADED, FAILED }

/**
 * 作品封面。**所有封面的唯一入口**。
 *
 * 之所以要包这一个组件，是因为封面牵扯到工作场合模式的三条分支，
 * 之前 `AlbumGrid` 和 `DownloadTab` 各写了一遍，任何一处写漏都会在
 * 安全模式泄露原图。收在一处之后，"用 [AlbumCover] 就自动合规"。
 *
 * 三条分支：
 * - [com.wnacgreader.app.data.prefs.WorkMode.NO_IMAGES] → 只画 `#id`，
 *   **不发任何请求**。刻意用文字而不是灰块，好跟"加载失败"区分开。
 * - [com.wnacgreader.app.data.prefs.WorkMode.MOSAIC] → 交给 [workSafeImageModel]，
 *   解码到 24px 再放大。注意原图字节仍会走网络并进 Coil 磁盘缓存。
 * - [com.wnacgreader.app.data.prefs.WorkMode.OFF] → 原图。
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
 * │ [✓][67P]  [类别] │  左上：多选标记 + 页码
 * │                  │  右上：类别
 * │      封面         │
 * │                  │  左下：收藏分组名
 * │ [分组]  [♥][⬇]  │  右下：收藏 / 缓存 / 队列角标
 * └──────────────────┘
 * ```
 *
 * 四块互不遮挡 —— 每一行都是**一条 `Row` + `SpaceBetween`**，不是各自 `align` 的
 * 独立子项（后者在两块都很宽时会横向叠在一起）。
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
 * @param selected 多选态。**`null` = 不在多选态**；否则左上角最左画一个选中标记。
 * @param topStart 左上角胶囊：页码。网格卡传，列表行不传（页数在右栏元信息里）。
 * @param topEnd 右上角胶囊：类别。网格卡和列表行都传。
 * @param bottomStartText 左下角胶囊的文字：收藏分组名。只有书架「收藏」列有。
 * @param bottomStartIcon 左下角胶囊的图标。列表行的缩略图放不下分组名，只给这一个。
 */
@Composable
fun AlbumCover(
    coverUrl: String?,
    albumId: Long,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    iconSize: Dp = Sizes.IconEmpty,
    favorite: Boolean = false,
    cached: Boolean = false,
    queued: Boolean = false,
    badgeSize: Dp = Sizes.BadgeGrid,
    selected: Boolean? = null,
    /** 左上角胶囊：**页码**（`67P`）。多选态下勾选标记占最左，它往右让一格。 */
    topStart: String? = null,
    /** 右上角胶囊：**类别**。网格卡和列表行都传。 */
    topEnd: String? = null,
    /**
     * 左下角的收藏**分组名**。`null` = 不画。
     *
     * 只有书架的「收藏」列有分组信息。和 [bottomStartIcon] 共用一个位置：
     * 网格卡片给文字（放得下），列表行的缩略图只有 100dp 宽，**只给图标**。
     */
    bottomStartText: String? = null,
    /** 左下角的收藏分组**图标**。见 [bottomStartText]。 */
    bottomStartIcon: ImageVector? = null,
) {
    val mode = LocalWorkMode.current
    // coverUrl 变了就是另一张图，状态必须重置
    var state by remember(coverUrl) { mutableStateOf(CoverState.LOADING) }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.outlineVariant),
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
            key(mode) {
                AsyncImage(
                    // 工作场合模式决定原图 / 马赛克；NO_IMAGES 上面已经拦掉了
                    model = workSafeImageModel(coverUrl),
                    contentDescription = null,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { state = CoverState.LOADED },
                    onError = { state = CoverState.FAILED },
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

        if (selected != null || topStart != null || topEnd != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopStart)
                    .padding(Spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 多选标记在**左上角最左**，页码跟在它右边 —— 多选态下页码横移一格，
                    // 但四个角的语义不变，不会挤掉任何信息。
                    if (selected != null) {
                        CoverCheckMark(checked = selected, size = badgeSize)
                    }
                    if (topStart != null) {
                        CoverCaption(topStart)
                    }
                }
                if (topEnd != null) {
                    // `weight(1f, fill = false)`：类别正常时贴右边缘；左边那组太宽时
                    // 先截它自己，而不是把左边顶出去、或和它叠在一起。
                    CoverCaption(topEnd, Modifier.weight(1f, fill = false))
                }
            }
        }

        if (bottomStartText != null || bottomStartIcon != null ||
            favorite || cached || queued
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .padding(Spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (bottomStartText != null || bottomStartIcon != null) {
                    CoverCaption(
                        text = bottomStartText,
                        modifier = Modifier.weight(1f, fill = false),
                        icon = bottomStartIcon,
                    )
                } else {
                    // 没有分组时把角标顶到右边缘
                    Spacer(Modifier.weight(1f))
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
private fun CoverBadge(icon: ImageVector, contentDescription: String, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f)),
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
 *
 * [text] 与 [icon] 至少给一个：只给图标是列表行缩略图的用法（那里放不下分组名）。
 */
@Composable
private fun CoverCaption(
    text: String?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    if (text == null && icon == null) return
    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f), AppShapes.Chip)
            .padding(horizontal = Spacing.xs, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(Sizes.IconInline),
            )
        }
        if (text != null) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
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

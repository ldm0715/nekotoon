package com.wnacgreader.app.ui.common

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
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
 * @param iconSize 占位图标的边长。160dp 的网格卡片用默认值（[Sizes.IconEmpty]），
 *   88dp 的列表 / 下载缩略图要调到 [Sizes.IconRow]，否则图标会顶满整格。
 * @param favorite 已收藏就画一个 ♥ 角标。
 * @param cached 已下完就画一个 ⬇✓ 角标（**`DONE` 才算**，下载中的不算 ——
 *   见 `DownloadRepo.observeDoneIds`）。
 * @param queued 已加入下载队列、但**还没下完**，画一个 ⬇ 角标。
 *   ⚠️ 和 [cached] **共用右上角同一个位置**：两者互斥（`DONE` vs 非 `DONE`），
 *   [cached] 优先。见 `DownloadRepo.observeQueuedIds`。
 * @param badgeSize 角标圆的直径。默认 22dp 配网格卡片（封面约 160dp 宽）；
 *   列表视图的缩略图 88dp 宽，那里要传 16.dp。**多选标记也用它** ——
 *   同一张封面上两个叠加物得一样大。
 * @param selected 多选态。**`null` = 不在多选态**；否则左上角画一个选中标记。
 * @param title 压在封面底部渐变上的标题。`null` = 不画。
 *   ⚠️ **必须是已经过 [maskedTitle] 的字符串** —— 脱敏是调用方的责任，
 *   这个组件只负责画。`WorkSafeGuardTest` 扫的是「渲染 `xxx.title` 的文件有没有调
 *   `maskedTitle`」，所以脱敏留在调用方（`AlbumGrid` / `AlbumList`）那里是正确的位置。
 *   ⚠️ **列表行的缩略图不传它** —— 那是 88dp 宽，压不下标题。
 *   列表的标题在右栏，用 16sp SemiBold 表达同一层级。
 * @param captionStart 底部**左侧**的文字胶囊。**网格卡片传类别，列表行也传** ——
 *   这是两个视图共用「封面压字」这套语言的抓手，别只在网格那边传。
 * @param captionEnd 底部**右侧**的文字胶囊，网格卡片传页数（`67P`）。`null` = 不画。
 *   两块都 `null` 时整条不出现。
 *   ⚠️ **列表行只传 [captionStart]，不传它**：缩略图只有 88dp 宽，
 *   左边已经压了类别，右边再挂一个 `67P` 会挤成两截省略号；
 *   页数在右栏的元信息行里已经有了，本来也是重复。
 * @param overlay 底部渐变块里的额外内容（网格卡片的元信息 / 阅读进度）。
 *   画在标题与胶囊**之下**，所以内容要自带浅色前景 —— 它压在黑渐变上。
 *   `null` = 不画。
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
    title: String? = null,
    captionStart: String? = null,
    captionEnd: String? = null,
    overlay: (@Composable () -> Unit)? = null,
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

        // 多选标记在**左上角**：右上角被收藏 / 缓存角标占了。
        //
        // ⚠️ 和角标一样放在这个 `Box` 里，**不要**让调用方在外面叠 ——
        // 列表行和网格卡片都试过自己叠一个，结果是两处各写一遍、还得各自处理
        // 「用什么形状」「要不要垫底色」。收进来之后两边天然一致。
        if (selected != null) {
            CoverCheckMark(
                checked = selected,
                size = badgeSize,
                modifier = Modifier.align(Alignment.TopStart).padding(Spacing.xs),
            )
        }

        // 本地状态角标。**放在这个 Box 里**（而不是让调用方在外面再包一层）：
        // 只有在这里才能保证它永远在封面的裁剪区内、永远压在图上。
        //
        // ⚠️ 角标都**不画空位**：没收藏就不占宽。用占位保持对齐的话，
        // 一张什么都没有的封面右上角会挂一块看不见的空隙，反而更怪。
        if (favorite || cached || queued) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (favorite) {
                    CoverBadge(Icons.Filled.Favorite, "已收藏", badgeSize)
                }
                // ⚠️ `cached` 与 `queued` **共用这一个位置**，所以是 `else if` 而不是两个 `if`。
                // 两者本来就互斥（`DONE` vs 非 `DONE`），拆成两个 `if` 等于在赌数据不会同时成立 ——
                // 真出现的话会并排挂两个角标、把封面右上角撑开。
                if (cached) {
                    CoverBadge(Icons.Filled.DownloadDone, "已缓存", badgeSize)
                } else if (queued) {
                    CoverBadge(Icons.Filled.Download, "已加入队列", badgeSize)
                }
            }
        }

        // 底部文字块：渐变底 + 标题 + 类别/页数胶囊。
        //
        // 底部那条是**唯一**一条空着的边 —— 左上角多选时被勾选标记占、右上角被
        // 收藏 / 下载角标占。
        //
        // ⚠️ **整块自适应高度，但卡片高度不受它影响** —— 卡片用的是
        // `aspectRatio(CoverAspect)`，标题一行还是两行都不会改变卡片尺寸。
        // 这个性质是**刻意**的：标题原来在卡片下方用 `Text(maxLines = 2)`，
        // 而 `LazyVerticalGrid` 的项按内容定高，于是「一行标题的卡片」和
        // 「两行标题的卡片」在网格里高矮不一 —— 那正是「有的卡片大有的卡片小」
        // 的来源。改成压在封面内之后卡片高度只由宽高比决定，天然等高。
        if (title != null || captionStart != null || captionEnd != null || overlay != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    // 渐变在**下**,透明在**上**：上方那截透明是给文字留的呼吸区，
                    // 没有它，黑底会从标题上沿切出一条硬边。
                    // 用固定黑而不是主题色 —— 它压的是**图片**，浅色主题和深色主题
                    // 看到的是同一张图，渐变就该是同一个样子（同 CoverBadge 的理由）。
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.78f),
                        ),
                    )
                    .padding(
                        start = Spacing.sm,
                        end = Spacing.sm,
                        top = Spacing.xl,
                        bottom = Spacing.sm,
                    ),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (title != null) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (captionStart != null || captionEnd != null) {
                    // ⚠️ 只有左边那块带 `weight(1f, fill = false)`，右边那块**不带**：
                    // 两块都带 weight 时 `Row` 把可用宽度**均分**，类别会被压在半个封面宽以内，
                    // 明明放得下也被省略号截掉（`MetaLine` 的 KDoc 记过同一个坑）。
                    // 右边不设权重 → 先按内容量出它需要多少，剩下的才是类别的上限；
                    // `fill = false` 让类别短的时候胶囊贴着文字，不撑成一整条。
                    //
                    // ⚠️ **试过把这一行改成水平居中（`Arrangement.Center` + 去掉下面那个
                    // `Spacer`），真机上更丑，已退回。** 原因是标题是左对齐的多行文字，
                    // 上面左对齐、下面居中，两块对不齐；而且中文标题居中后右边缘参差。
                    // 要动这一块，得连标题一起动 —— 别只改胶囊行。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (captionStart != null) {
                            CoverCaption(captionStart, Modifier.weight(1f, fill = false))
                        } else {
                            // 只有页数时靠右对齐 —— 否则它会贴在左边，和别的卡片对不齐
                            Spacer(Modifier.weight(1f))
                        }
                        if (captionEnd != null) {
                            CoverCaption(captionEnd)
                        }
                    }
                }

                // 网格卡片塞进来的元信息 / 阅读进度。放在最后 = 画在最下面，
                // 也就是渐变最深的那一段，白字对比度最高。
                overlay?.invoke()
            }
        }
    }
}

/**
 * 封面左上角的选中标记。
 *
 * **不用 M3 的 `Checkbox`**：它自带 48dp 的触达热区，压在一张 88dp 宽的缩略图
 * （或 115dp 宽的卡片）上会占掉一大块。这里要的只是一个**状态显示** ——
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
 * 封面底部的文字胶囊（类别 / 页数）。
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
private fun CoverCaption(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f), AppShapes.Chip)
            .padding(horizontal = Spacing.xs, vertical = 2.dp),
    ) {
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

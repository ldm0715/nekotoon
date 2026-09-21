package com.wnacgreader.app.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.ui.common.LocalWorkMode
import com.wnacgreader.app.ui.common.ReaderPageImage
import com.wnacgreader.app.ui.common.SectionTitle
import com.wnacgreader.app.ui.common.imagesSuppressed
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Motion
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/** 3 列。8 张缩略图 + 1 个「查看全部」正好填满 3×3。 */
private const val COLUMNS = 3
private const val MAX_THUMBS = 8

/**
 * 内容预览九宫格：作品开头的几张页图，让用户进阅读器之前就知道这本是什么。
 *
 * ## 默认收起 ★
 *
 * 九宫格是一屏里最大的一块，而且**只有 8 张、点进去还是从头看**，信息量远配不上它占的
 * 版面。所以默认只留一行标题，点一下才铺开。
 *
 * 顺带一个实打实的收益：缩略图是**组合即请求**（`ReaderPageImage` 一被组合就发请求），
 * 收起状态下 `ThumbCell` 压根不组合 —— 那 8 张 lq 图（实测单张约 136KB，合计一兆多）
 * **一个请求都不发**。这不是「省一点」，是从「进详情页必下 8 张」变成「用户要才下」。
 *
 * ⚠️ **`previewPages` 本身仍然是进页面就拉的**（`DetailViewModel.loadPreview` 里那次
 * `act=pages`）。那次是后台请求、不阻塞详情页渲染，所以没跟着一起延迟 —— 要省它得
 * 改成「展开时才拉」，那会多一个加载态的界面，本次没做。
 *
 * ## 为什么是手搭的 `Column` + `Row`
 *
 * 这个组件被放进详情页的 `verticalScroll(Column)` 里，**不能**用
 * `LazyVerticalGrid` —— 后者会拿到无限高约束直接崩（`RecommendPane` 里
 * 记录过同一个坑）。格子总数固定（最多 9 个），本来也不需要懒加载。
 *
 * ## 工作场合模式
 *
 * - **不出图**档：不发任何请求，8 个格子显示「第 N 页」。
 *   刻意和「加载失败」的灰格长得不一样。
 * - **马赛克**档：交给 [ReaderPageImage] → `workSafeImageModel`，解码到 24px 再放大。
 *   注意原图字节**仍会下载**并进 Coil 磁盘缓存。
 *
 * ## 流量
 *
 * 缩略图只有一百多 dp，所以固定用低画质版（`lq`）：实测单张约 136KB vs 原图 572KB，
 * 八张能省下三兆多。本地已下载的作品走本地文件，一个请求都不发。
 *
 * @param pages 已加载的页列表。调用方只传前几张即可，这里会再截一次。
 * @param totalPages 总页数，用于「查看全部」那格的文案。
 */
@Composable
fun PreviewGrid(
    pages: List<ReaderPage>,
    totalPages: Int,
    onOpenPage: (index: Int) -> Unit,
    onOpenAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = pages.take(MAX_THUMBS)
    // 缩略图 + 末尾那格「查看全部」
    val cellCount = shown.size + 1
    val rowCount = (cellCount + COLUMNS - 1) / COLUMNS
    val suppressed = imagesSuppressed(LocalWorkMode.current)
    val total = totalPages.takeIf { it > 0 } ?: pages.size

    // `rememberSaveable`：展开了去阅读器再回来，还是展开的。
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // ⚠️ 可点的是**整个标题行**，不是右边那个小箭头 —— 箭头是个 24dp 的图标，
        // 单戳它太小。`SectionTitle` 内部那个 `Text` 带 `weight(1f)`，所以整行通栏。
        SectionTitle(
            icon = Icons.Outlined.GridView,
            text = "内容预览",
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = if (expanded) "收起内容预览" else "展开内容预览") {
                    expanded = !expanded
                },
            action = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 收起时把页数亮出来，否则一行「内容预览」看不出里面有什么
                    if (!expanded) {
                        Text(
                            text = "共 $total 页",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(Spacing.xs))
                    }
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Filled.KeyboardArrowUp
                        } else {
                            Icons.Filled.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = tween(Motion.Duration.Fast, easing = Motion.Easing.Standard),
                expandFrom = Alignment.Top,
            ) + fadeIn(Motion.fade()),
            exit = shrinkVertically(
                animationSpec = tween(Motion.Duration.Fast, easing = Motion.Easing.Standard),
                shrinkTowards = Alignment.Top,
            ) + fadeOut(Motion.fade()),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                repeat(rowCount) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        repeat(COLUMNS) { column ->
                            val index = row * COLUMNS + column
                            when {
                                index < shown.size -> ThumbCell(
                                    page = shown[index],
                                    suppressed = suppressed,
                                    onClick = { onOpenPage(shown[index].index) },
                                    modifier = Modifier.weight(1f),
                                )

                                index == shown.size -> OpenAllCell(
                                    totalPages = total,
                                    onClick = onOpenAll,
                                    modifier = Modifier.weight(1f),
                                )

                                // 补齐最后一行的空位，保持列宽一致，免得剩下的格子被拉变形
                                else -> Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThumbCell(
    page: ReaderPage,
    suppressed: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.aspectRatio(Sizes.PageAspect),
        shape = AppShapes.Card,
        // 占位色只能用 outlineVariant：surfaceVariant 在本主题里被让给了卡片色（浅色下是白）
        color = MaterialTheme.colorScheme.outlineVariant,
    ) {
        if (suppressed) {
            // 「不出图」档：一个请求都不发，用页码占位。
            // 文案和阅读器 ZoomablePage 在同一个档位下保持一致。
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "第 ${page.displayNumber} 页",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ReaderPageImage(
                page = page,
                // 缩略图固定用低画质版，见类注释的流量说明
                highSpeed = true,
                contentScale = ContentScale.Crop,
                onExhausted = { pageNumber, _ ->
                    // 小格子里放不下重试按钮，标记页码就够了 —— 点开阅读器里还有完整出口
                    PageNumberLabel(pageNumber, modifier = Modifier.fillMaxSize())
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun OpenAllCell(
    totalPages: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.aspectRatio(Sizes.PageAspect),
        shape = AppShapes.Card,
        // ⚠️ 底与其余八格**同一个色** —— 它们未加载时都是 `outlineVariant`（见 `ThumbCell`）。
        // 原来这里是 `surfaceContainerLow`，于是同一排里八格灰、一格亮，
        // 像没做完。它是动作不是缩略图，靠主色图标 +「查看全部」区分就够了。
        color = MaterialTheme.colorScheme.outlineVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(Spacing.sm),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Filled.GridView,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "查看全部",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            if (totalPages > 0) {
                Text(
                    text = "共 $totalPages 页",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PageNumberLabel(pageNumber: Int, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            text = "第 $pageNumber 页",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

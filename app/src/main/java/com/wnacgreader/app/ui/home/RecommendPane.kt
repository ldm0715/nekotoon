package com.wnacgreader.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.api.dto.HomeSection
import com.wnacgreader.app.ui.common.AlbumCard
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.DEFAULT_COLUMNS
import com.wnacgreader.app.ui.common.Emphasis
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.LoadingBox
import com.wnacgreader.app.ui.common.PullableState
import com.wnacgreader.app.ui.common.SectionHeader
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/** 每块显示几行。列数直接取 [DEFAULT_COLUMNS]，与分类页的网格保持一致。 */
private const val ROWS = 2

/**
 * 首页「推荐」tab —— `act=home` 返回的分组，每组一个 [ROWS]×[DEFAULT_COLUMNS] 的固定网格。
 *
 * 用 `Column` + `Row` 手搭而不是嵌套 `LazyVerticalGrid`：
 * 后者塞进 `LazyColumn` 会拿到无限高约束直接崩，而每组的条目数本来也不多，不需要懒加载。
 *
 * ⚠️ 列数跟着 [DEFAULT_COLUMNS] 走（现在是 **2**，卡片改成封面铺满之后 3 列太窄、
 * 露不出画面 —— 见那个常量的说明）。所以每组是 2×2 = **4 个**，不是以前的 6 个。
 * 卡片变大、每组的条目数变少是这次改动的**预期结果**，不是 bug。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecommendPane(
    viewModel: HomeViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onMore: (HomeSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // ⚠️ **声明在分支之外**。`LazyColumn` 不传 `state` 时会自己 `rememberLazyListState()`，
    // 但那个调用落在下面的 `else ->` 分支里 —— 而外层 pager 切走时这一整页会被销毁，
    // 位置只能靠 `SaveableStateHolder` 恢复，那条路要求所有 `remember*`
    // 每次组合都以相同顺序执行。放在这里就没有这个前提了。
    val listState = rememberLazyListState()

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
    ) {
        when {
            state.error != null && state.sections.isEmpty() -> PullableState {
                ErrorBox(state.error!!, onRetry = viewModel::load, modifier = Modifier.fillMaxWidth())
            }

            state.sections.isEmpty() && !state.loadedOnce -> PullableState {
                LoadingBox(Modifier.fillMaxWidth())
            }

            state.sections.isEmpty() -> PullableState {
                EmptyBox("首页没有内容", Modifier.fillMaxWidth())
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = Spacing.sm, bottom = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            ) {
                items(state.sections, key = { "${it.cate_id}-${it.title}" }) { section ->
                    SectionGrid(
                        section = section,
                        imgDomains = imgDomains,
                        onAlbumClick = onAlbumClick,
                        onMore = { onMore(section) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionGrid(
    section: HomeSection,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onMore: () -> Unit,
) {
    Column {
        SectionHeader(
            title = section.title,
            emphasis = Emphasis.STRONG,
            action = {
                // 跳到「分类」tab 并选中这一组对应的分类（HomeSection 自带 cate_id）。
                // 尾部的箭头是**纯提示**：这个按钮不是展开，是跳走 ——
                // 光一个「更多」，用户不知道点下去是就地展开还是换页。
                AppTextButton(onClick = onMore) {
                    Text("更多")
                    Spacer(Modifier.width(Spacing.xs))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(Sizes.IconInline),
                    )
                }
            },
        )

        Column(
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            repeat(ROWS) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    repeat(DEFAULT_COLUMNS) { column ->
                        val album = section.items.getOrNull(row * DEFAULT_COLUMNS + column)
                        if (album != null) {
                            AlbumCard(
                                album = album,
                                imgDomains = imgDomains,
                                onClick = { onAlbumClick(album) },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            // 数量不足时补占位，保持列宽一致，免得最后一行被拉变形
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

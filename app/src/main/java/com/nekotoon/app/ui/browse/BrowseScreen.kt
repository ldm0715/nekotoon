package com.nekotoon.app.ui.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.CategoryNode
import com.nekotoon.app.ui.common.AlbumListPane
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.ListToolbar
import com.nekotoon.app.ui.common.LocalTopBarOverlap
import com.nekotoon.app.ui.common.ToolbarFilter

/**
 * 首页「分类」tab。
 *
 * 分类树不在这一屏里摊开 —— 左上角是一个**紧凑的筛选按钮**（不是通栏假输入框），
 * 点开从底部弹层里选。弹层是 **Finder 分栏视图**（见 [CategoryPickerSheet]），
 * 选完自动收起，主界面始终留给作品列表。右边对称地放视图切换键。
 *
 * ⚠️ 列表**没有排序选项**，API 不支持，固定按最新优先。
 */
@Composable
fun BrowseScreen(
    viewModel: BrowseViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tree by viewModel.tree.collectAsStateWithLifecycle()
    val selectedCateId by viewModel.selectedCateId.collectAsStateWithLifecycle()
    val page by viewModel.pager.state.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()

    var sheetOpen by rememberSaveable { mutableStateOf(false) }

    Column(modifier.fillMaxSize().padding(top = LocalTopBarOverlap.current)) {
        ListToolbar(
            viewMode = viewMode,
            onViewModeChange = viewModel::setViewMode,
            // `selectedCateId == 0` 就是「全部分類」（见 BrowseViewModel），
            // 那是默认条件，按钮不高亮 —— 高亮只用来标「筛选正在生效」。
            // 胶囊上**不挂前导图标**：见 `ListToolbar` 里那条说明。
            filters = listOf(
                ToolbarFilter(
                    label = categoryLabel(tree.tree, selectedCateId),
                    active = selectedCateId != 0,
                    onClick = { sheetOpen = true },
                ),
            ),
        )

        when {
            // 两个分支都要 weight(1f)：Column 给非 weight 子项的是完整入站高度约束，
            // 里面的 fillMaxSize 列表会拿满全屏高，底部被工具条顶出屏幕
            // （同 `ShelfScreen` 里那条注释）。
            tree.error != null && tree.tree.isEmpty() ->
                ErrorBox(tree.error!!, onRetry = viewModel::loadTree, modifier = Modifier.weight(1f))

            else -> AlbumListPane(
                page = page,
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
                onRetry = viewModel.pager::retry,
                onLoadMore = viewModel.pager::loadMore,
                onRefresh = viewModel.pager::pullRefresh,
                viewMode = viewMode,
                emptyContent = {
                    EmptyBox(
                        icon = Icons.Outlined.Inbox,
                        title = "这个分类下没有内容",
                        description = "换个分类看看。",
                    )
                },
                onAddDownload = viewModel::addToQueue,
                onAddFavorite = viewModel::addFavorite,
                onRemoveFavorite = viewModel::removeFavorite,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (sheetOpen) {
        CategoryPickerSheet(
            tree = tree.tree,
            selectedCateId = selectedCateId,
            onDismiss = { sheetOpen = false },
            onSelect = { cateId ->
                viewModel.selectCate(cateId)
                sheetOpen = false
            },
        )
    }
}

/**
 * 当前筛选条件的可读名称，如 `同人誌 · 漢化`。
 *
 * 它现在是这颗胶囊上**唯一**的内容（文字 + 下拉箭头）。这里曾经给它挂过
 * `Icons.Filled.Category`，2026-09-21 去掉了 —— 理由见 [ListToolbar] 的
 * 「为什么没有前导图标」一节。
 */
private fun categoryLabel(tree: List<CategoryNode>, cateId: Int): String {
    tree.forEach { top ->
        if (top.id == cateId) return top.name
        top.subs.firstOrNull { it.id == cateId }?.let { return "${top.name} · ${it.name}" }
    }
    return "全部分類"
}

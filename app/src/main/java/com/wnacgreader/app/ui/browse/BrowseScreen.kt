package com.wnacgreader.app.ui.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.api.dto.CategoryNode
import com.wnacgreader.app.ui.common.AlbumListPane
import com.wnacgreader.app.ui.common.BarButton
import com.wnacgreader.app.ui.common.ErrorBox

/**
 * 首页「分类」tab。
 *
 * 分类树不在这一屏里摊开 —— 顶栏是一个选择器入口，点开从底部弹层里选。
 * 弹层是 **Finder 分栏视图**（见 [CategoryPickerSheet]），选完自动收起，
 * 主界面始终留给作品网格。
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

    var sheetOpen by rememberSaveable { mutableStateOf(false) }

    Column(modifier.fillMaxSize()) {
        CategorySelectorBar(
            label = categoryLabel(tree.tree, selectedCateId),
            onClick = { sheetOpen = true },
        )

        when {
            tree.error != null && tree.tree.isEmpty() ->
                ErrorBox(tree.error!!, onRetry = viewModel::loadTree)

            else -> AlbumListPane(
                page = page,
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
                onRetry = viewModel.pager::retry,
                onLoadMore = viewModel.pager::loadMore,
                onRefresh = viewModel.pager::pullRefresh,
            )
        }
    }

    if (sheetOpen) {
        CategoryPickerSheet(
            tree = tree.tree,
            selectedCateId = selectedCateId,
            onDismiss = { sheetOpen = false },
            onSelect = { cateId, closeSheet ->
                viewModel.selectCate(cateId)
                if (closeSheet) sheetOpen = false
            },
        )
    }
}

/**
 * 当前筛选条件的可读名称，如 `同人誌 · 漢化`。
 *
 * 图标用 [Icons.Filled.Category] 而不是原来的 `Icons.Filled.List` ——
 * `List` 是个纯列表图形，跟「选分类」没关系，而且底部导航的「书架」也用了它。
 */
@Composable
private fun CategorySelectorBar(label: String, onClick: () -> Unit) {
    BarButton(
        label = label,
        onClick = onClick,
        leadingIcon = Icons.Filled.Category,
        trailingIcon = Icons.Filled.KeyboardArrowDown,
    )
}

/** 把 cate id 翻成「父 · 子」这样的可读名称。 */
private fun categoryLabel(tree: List<CategoryNode>, cateId: Int): String {
    tree.forEach { top ->
        if (top.id == cateId) return top.name
        top.subs.firstOrNull { it.id == cateId }?.let { return "${top.name} · ${it.name}" }
    }
    return "全部分類"
}

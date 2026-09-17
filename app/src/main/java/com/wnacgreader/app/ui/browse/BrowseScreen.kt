package com.wnacgreader.app.ui.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.api.dto.CategoryNode
import com.wnacgreader.app.ui.common.AlbumListPane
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

/** 当前筛选条件的可读名称，如 `同人誌 · 漢化`。 */
@Composable
private fun CategorySelectorBar(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.List,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = "选择分类",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 把 cate id 翻成「父 · 子」这样的可读名称。 */
private fun categoryLabel(tree: List<CategoryNode>, cateId: Int): String {
    tree.forEach { top ->
        if (top.id == cateId) return top.name
        top.subs.firstOrNull { it.id == cateId }?.let { return "${top.name} · ${it.name}" }
    }
    return "全部分類"
}

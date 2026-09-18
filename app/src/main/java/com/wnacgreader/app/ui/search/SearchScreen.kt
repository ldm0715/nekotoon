package com.wnacgreader.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.ui.common.AlbumListPane
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.ListToolbar

/**
 * 搜索页。从首页顶部的搜索栏进入，所以带返回。
 *
 * ⚠️ 提交时参数名必须是 **`kw`**（见 `BrowseRepo.search`），
 * 用 `q` 会拿到 openresty 的 HTTP 404。
 */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyword by viewModel.keyword.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val submitted by viewModel.submitted.collectAsStateWithLifecycle()
    val page by viewModel.pager.state.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()

    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
            OutlinedTextField(
                value = keyword,
                onValueChange = viewModel::onKeywordChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("搜索作品") },
                trailingIcon = {
                    IconButton(onClick = { viewModel.search() }) {
                        Icon(Icons.Filled.Search, contentDescription = "搜索")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.search() }),
            )
        }

        if (suggestions.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(suggestions) { word ->
                    Text(
                        text = word,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.applySuggestion(word) }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
        } else if (submitted.isBlank()) {
            EmptyBox("输入关键词开始搜索")
        } else {
            // 搜索没有可筛的维度 —— `albums` / `search` 都不支持排序（见 `docs/api.md`），
            // 所以这里只有右边的视图切换键，不摆一个点了没用的筛选按钮。
            //
            // ⚠️ 作为**兄弟节点**插进外层 Column，别再套一层 Column：
            // 外层 Column 的高度是 wrap-content，嵌套后内层拿不到有界约束。
            ListToolbar(
                viewMode = viewMode,
                onViewModeChange = viewModel::setViewMode,
            )
            AlbumListPane(
                page = page,
                imgDomains = imgDomains,
                onAlbumClick = onAlbumClick,
                onRetry = viewModel.pager::retry,
                onLoadMore = viewModel.pager::loadMore,
                onRefresh = viewModel.pager::pullRefresh,
                viewMode = viewMode,
                emptyText = "没有搜到「$submitted」",
            )
        }
    }
}

package com.wnacgreader.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.api.dto.AlbumBrief
import com.wnacgreader.app.data.api.dto.HomeSection
import com.wnacgreader.app.ui.common.AlbumCard
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.LoadingBox

/** 每块显示几行几列。 */
private const val ROWS = 2
private const val COLUMNS = 3

/**
 * 首页「推荐」tab —— `act=home` 返回的分组，每组一个 [ROWS]×[COLUMNS] 的固定网格。
 *
 * 用 `Column` + `Row` 手搭而不是嵌套 `LazyVerticalGrid`：
 * 后者塞进 `LazyColumn` 会拿到无限高约束直接崩，而每组只有 6 个，本来也不需要懒加载。
 */
@Composable
fun RecommendPane(
    viewModel: HomeViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onMore: (HomeSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    when {
        state.error != null -> ErrorBox(state.error!!, onRetry = viewModel::load, modifier = modifier)
        state.sections.isEmpty() && !state.loadedOnce -> LoadingBox(modifier)
        state.sections.isEmpty() -> EmptyBox("首页没有内容", modifier)
        else -> LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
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

@Composable
private fun SectionGrid(
    section: HomeSection,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onMore: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            // 跳到「分类」tab 并选中这一组对应的分类（HomeSection 自带 cate_id）
            TextButton(onClick = onMore) { Text("更多") }
        }

        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(ROWS) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(COLUMNS) { column ->
                        val album = section.items.getOrNull(row * COLUMNS + column)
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

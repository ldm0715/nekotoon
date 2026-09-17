package com.wnacgreader.app.ui.shelf

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.wnacgreader.app.ui.common.EmptyBox

private val SHELF_TABS = listOf("浏览记录", "缓存下载")

/**
 * 书架：浏览记录 + 缓存下载。
 *
 * ⚠️ **两个 tab 目前都是空的**：
 * - 浏览记录属于 Phase 4（收藏、历史、阅读进度）
 * - 缓存下载属于 Phase 6（WorkManager 队列 + SAF 目录选择）
 *
 * 先把结构和入口定下来，内容后填。
 */
@Composable
fun ShelfScreen(modifier: Modifier = Modifier) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            SHELF_TABS.forEachIndexed { index, label ->
                Tab(
                    selected = tab == index,
                    onClick = { tab = index },
                    text = { Text(label) },
                )
            }
        }

        when (tab) {
            0 -> EmptyBox(
                "还没有浏览记录。\n\n（阅读历史与进度是 Phase 4 的内容，尚未实现。）",
            )
            else -> EmptyBox(
                "还没有下载内容。\n\n（下载与离线阅读是 Phase 6 的内容，尚未实现。）",
            )
        }
    }
}

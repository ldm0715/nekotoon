package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.wnacgreader.app.ui.theme.Sizes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 工具条位置上的搜索输入框：**展开时整条换掉 [ListToolbar]**。
 *
 * ⚠️ 自带左右页面边距（[Spacing.lg]），同 [ListToolbar] —— 父容器必须**通栏**，
 * 别再给外层加一次水平内边距，否则会叠成双倍。
 *
 * 高度比 [TOOLBAR_HEIGHT] 高一些（`OutlinedTextField` 的自然高度），
 * 展开 / 收起时下面的内容会跟着挪一下。**这是有意的**：
 * 硬把它压到 48dp 要么裁掉 M3 输入框自己的内边距，要么得改用 `BasicTextField`
 * 自己搭一套 —— 那和 `GroupSheetParts.GroupSearchField` 就不是同一个东西了。
 *
 * @param placeholder 搜的是什么。写清楚比写「搜索」有用 ——
 *   书架这两列搜的是**标题**，不是类别也不是作者。
 */
@Composable
fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    // 展开就聚焦 —— 点了 🔍 还要再点一下输入框才能打字，等于白点一次。
    //
    // `runCatching`：`requestFocus` 在节点还没挂上时会抛，而 `LaunchedEffect(Unit)`
    // 和第一帧的组合之间没有保证。抢不到焦点顶多是用户再点一下，不该崩。
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        leadingIcon = {
            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(Sizes.IconRow))
        },
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "关闭搜索")
            }
        },
        placeholder = { Text(placeholder) },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .focusRequester(focusRequester),
    )
}

package com.nekotoon.app.ui.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.common.AlbumListPane
import com.nekotoon.app.ui.common.AppSnackbarHost
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ListToolbar
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import kotlinx.coroutines.launch

/**
 * 搜索页。从首页顶部的搜索栏进入。
 *
 * ⚠️ **刻意没有返回箭头**。这一页的出口是系统返回手势 / 返回键 ——
 * 布局是「输入框在最顶、结果占满下面」，左上角再摆一个箭头既和输入框抢横向空间，
 * 又是纯冗余的（Android 上返回手势本来就覆盖了这一页的全部退出路径）。
 *
 * ⚠️ 提交时参数名必须是 **`kw`**（见 `BrowseRepo.search`），
 * 用 `q` 会拿到 openresty 的 HTTP 404。
 *
 * ## 从别处带词进来
 *
 * [initialQuery] 由路由参数 `search?kw=` 传入（详情页点标签走的就是这条），
 * 非空时**自动搜一次**。走的是 [SearchViewModel.search] 而不是 `onKeywordChange`：
 * 只有前者会真的发请求，也顺带把这个词记进搜索历史 —— 点标签就是一次真实的搜索，
 * 记下来和点历史胶囊的行为是一致的。
 *
 * ## 四个分支的优先级
 *
 * **编号直达** → 联想词 → **历史** → 空态 → 结果。历史排在 `submitted` 那条**之前**是有意的：
 * 搜完「護士」再清空输入框时 `submitted` 仍是「護士」，历史排在后面就永远看不见 ——
 * 而「输入框为空时盖住结果区」正是这个功能本身。
 *
 * 历史为空时（首次安装 / 刚清空）行为与加这个功能之前**完全一致**。
 *
 * ## 编号直达（`#` 开头）
 *
 * 站内 API 的 `search` 只按标题模糊匹配，**没有按 id 检索的能力**；但 `act=detail&aid=`
 * 本身就是精确查询。于是把「用户输入的是一个编号」识别出来（见 `AlbumIdQuery`），
 * 直接进那本作品的详情页 —— 全程只多一次详情请求，不预先校验。
 * 输入框里 `#` 一旦去掉，原来的结果列表原样回来（`submitted` / pager 全程不碰）。
 *
 * @param initialQuery 进页时就要搜的词。空串 = 跟以前一样，停在空输入框。
 * @param onOpenAlbumId 编号直达：直接进这本作品的详情页。
 */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onOpenAlbumId: (Long) -> Unit,
    modifier: Modifier = Modifier,
    initialQuery: String = "",
) {
    val keyword by viewModel.keyword.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val submitted by viewModel.submitted.collectAsStateWithLifecycle()
    val page by viewModel.pager.state.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()

    // ⚠️ **`LaunchedEffect` 在「重新组合」时同样会跑**，不只是在全新进页时。
    // 从本页点进详情再返回，本页是重新组合的，而 ViewModel 挂在返回栈条目上、
    // **没有**重建 —— 所以不加判据的话每次返回都会重搜一遍：
    // 白打一次接口（本项目的 429 就是这么来的），而且 `search()` 里的
    // `pager.refresh()` 会清空 albums，连带触发下面 `AlbumListPane` 的
    // 「换条件就归零」分支 → **列表回到顶部**。
    //
    // 判据用 `submitted`：它就是「这次进页已经搜过什么」的记录，跟着 ViewModel 活，
    // 返回时还是旧值；全新进页时它是空串。
    //
    // key 仍用 `initialQuery` 而不是 `Unit`：万一将来不 push 新条目了
    // （比如改成 `launchSingleTop`），换词时至少 key 会变。那种情况下这个
    // `submitted` 判据要重新想 —— 它假定了「同一个 ViewModel 只会被进页搜一次」。
    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank() && viewModel.submitted.value.isBlank()) {
            viewModel.search(initialQuery)
        }
    }

    // ⚠️ 这两个声明在**顶层、Column 之外**：历史分支一旦被清空就不再组合，
    // 状态留在分支里会跟着一起没（弹窗会自己关掉、Snackbar 会断在半路）。
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showClearDialog by remember { mutableStateOf(false) }

    val idMode = isIdQuery(keyword)
    val idHit = parseIdQuery(keyword)

    /**
     * 两个提交入口（放大镜与输入法的「搜索」）。`#` 模式下**不发搜索请求**：
     * 格式对就进详情页，格式不对什么都不做 —— 页面上已经写着格式是怎么回事。
     */
    fun submit(query: String = keyword) {
        if (!isIdQuery(query)) {
            viewModel.search(query)
        } else {
            parseIdQuery(query)?.let(onOpenAlbumId)
        }
    }

    // ⚠️ 必须 fillMaxSize：否则 Box 是 wrap-content（高度 = Column 的高度），
    // 底部对齐的 Snackbar 会飘在**内容**底部而不是屏幕底部 —— 历史只有一两条时最明显。
    //
    // ⚠️ 刻意**不吃 ime insets**。以前这里挂了
    // `windowInsetsPadding(ime.exclude(navigationBars))`，键盘收起的动画里每一帧
    // 都在重排整页 —— 恰好和「搜索结果落地」的首帧组合叠在同一瞬间，就是
    // 「结果出来第一时间滑不动」的一部分。去掉后键盘只是盖在列表上面：
    // 打字时键盘以下的历史 / 联想够不着，等收起键盘即可（同输入法聊天类 App 的惯例）。
    Box(modifier.fillMaxSize()) {
        // ⚠️ 必须 fillMaxSize 而不是 wrap-content：结果分支的 `AlbumListPane` 靠
        // `weight(1f)` 限高（见下面那条注释），weight 只在 Column 自身有界时才有
        // 剩余高度可分 —— wrap 的 Column 会让列表拿满全屏高、底部溢出到屏幕外。
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = keyword,
                onValueChange = viewModel::onKeywordChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.sm,
                        bottom = Spacing.sm,
                    ),
                singleLine = true,
                placeholder = { Text("搜索作品或 #编号") },
                trailingIcon = {
                    IconButton(onClick = { submit() }) {
                        Icon(Icons.Filled.Search, contentDescription = "搜索")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )

            if (idMode) {
                val id = idHit
                if (id != null) {
                    IdDirectCard(id = id, onClick = { onOpenAlbumId(id) })
                } else {
                    EmptyBox(
                        icon = Icons.Outlined.Numbers,
                        title = "输入作品编号",
                        description = "格式：#385414 或 #wnacg385414。",
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (suggestions.isNotEmpty()) {
                // weight(1f)：限到输入框以下的剩余空间。Column 给非 weight 子项的是
                // 完整入站高度，不加 weight 的话这条列表会拿满全屏高、底部溢出屏幕外。
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    items(suggestions) { word ->
                        Text(
                            text = word,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.applySuggestion(word) }
                                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                        )
                    }
                }
            } else if (keyword.isBlank() && history.isNotEmpty()) {
                // 只看 keyword 不看 submitted —— 一打字就立刻让位，
                // 哪怕联想词还没回来（那个请求有 300ms 防抖）。
                SearchHistoryBlock(
                    history = history,
                    onPick = viewModel::search,
                    onRemove = { term ->
                        viewModel.removeHistory(term)
                        scope.launch { snackbarHostState.showSnackbar("已删除") }
                    },
                    onClearAll = { showClearDialog = true },
                )
            } else if (submitted.isBlank()) {
                // weight(1f)：空态文案居中在输入框以下的剩余空间里，而不是被
                // fillMaxSize 撑到全屏高、中心点往下偏一个输入框。
                EmptyBox(
                    icon = Icons.Filled.Search,
                    title = "输入关键词开始搜索",
                    description = "也可以直接输入 #编号。",
                    modifier = Modifier.weight(1f),
                )
            } else {
                // 搜索没有可筛的维度 —— `albums` / `search` 都不支持排序（见 `docs/api.md`），
                // 所以这里只有右边的视图切换键，不摆一个点了没用的筛选按钮。
                //
                // ⚠️ 作为**兄弟节点**插进外层 Column，别再套一层 Column：weight 是
                // ColumnScope 的作用域扩展，套一层就够不着了。
                //
                // ⚠️ AlbumListPane 必须给 `weight(1f)`：Column 给非 weight 子项的是
                // 完整入站高度约束，里面的 `AlbumGrid`/`AlbumList`（`fillMaxSize`）会
                // 拿满全屏高 —— 加上输入框和工具条的高度，列表底部 ~120dp 被顶出屏幕，
                // 滑到底也看不到最后的行和加载更多指示（同 `ShelfScreen` 里那条注释）。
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
                    emptyContent = {
                        EmptyBox(
                            icon = Icons.Outlined.SearchOff,
                            title = "没有搜到「$submitted」",
                            description = "换个关键词，或用 #编号 精确查找。",
                        )
                    },
                    onAddDownload = viewModel::addToQueue,
                    onAddFavorite = viewModel::addFavorite,
                    onRemoveFavorite = viewModel::removeFavorite,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        AppSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(Spacing.lg),
        )
    }

    // 单条删除不确认、清空要确认 —— 这个不对称是有意的：
    // 单条误删的代价只是重打一次词，而清空不可逆。同 `DownloadTab` 的删除确认。
    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("清空搜索历史？") },
            text = { Text("会删掉全部 ${history.size} 条记录，删了不能恢复。") },
            confirmButton = {
                AppTextButton(onClick = {
                    viewModel.clearHistory()
                    showClearDialog = false
                }) { Text("清空") }
            },
            dismissButton = {
                AppTextButton(onClick = { showClearDialog = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 编号直达卡：`#` 模式下编号格式正确时，出现在输入框下面。
 *
 * 它**不是**一条搜索结果，点它直接进那本作品的详情页（`act=detail&aid=`），
 * 所以行尾给的是「点了会去别处」的尖括号（[RowChevron]），而不是列表行那些就地动作。
 *
 * 底与描边取全 App 的**浮起面**那一套（同 `IconButtonSurface`、底栏胶囊）：
 * `cardContainer` + `outlineVariant` 细描边 —— 它是个可点的入口，不是内容卡。
 */
@Composable
private fun IdDirectCard(id: Long, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
            // 顺序不能反：`Surface` 的 `shape` 只画自己的底，水波纹是 `clickable` 画的，
            // 不先裁就会是一个方角波纹盖在圆角上。
            .clip(AppShapes.Card)
            .clickable(onClick = onClick),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.cardContainer,
        border = BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Icon(
                imageVector = Icons.Outlined.Numbers,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(text = "编号直达 $id", style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = "回车或点这里打开",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RowChevron()
        }
    }
}

package com.nekotoon.app.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.data.api.dto.SearchSort
import com.nekotoon.app.ui.common.AlbumListPane
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ListToolbar
import com.nekotoon.app.ui.common.LocalMorphFlight
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.tagMorphKey
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.common.ToolbarFilter
import com.nekotoon.app.ui.common.ContentRefreshEffect
import com.nekotoon.app.ui.common.isIdQuery
import com.nekotoon.app.ui.common.parseIdQuery
import com.nekotoon.app.ui.shelf.TagGroupPickerSheet
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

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
 * @param fillOnly `true` 时只把 [initialQuery] 填进输入框、不自动搜（详情页标题弹窗那条路）。
 * @param onOpenAlbumId 编号直达：直接进这本作品的详情页。
 */
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    imgDomains: List<String>,
    onAlbumClick: (AlbumBrief) -> Unit,
    onOpenAlbumId: (Long) -> Unit,
    contentBlocks: @Composable (dismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    initialQuery: String = "",
    fillOnly: Boolean = false,
) {
    ContentRefreshEffect(viewModel.contentRefresh)
    val keyword by viewModel.keyword.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val submitted by viewModel.submitted.collectAsStateWithLifecycle()
    val page by viewModel.page.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val ai by viewModel.ai.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val facets by viewModel.facets.collectAsStateWithLifecycle()
    val treeReady by viewModel.treeReady.collectAsStateWithLifecycle()
    val hasServerFacets by viewModel.hasServerFacets.collectAsStateWithLifecycle()
    val viewMode by viewModel.viewMode.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val favoriteTags by viewModel.favoriteTags.collectAsStateWithLifecycle()
    val tagGroups by viewModel.tagGroups.collectAsStateWithLifecycle()

    // 标签形变：这一页可能是从详情页点标签进来的，那时搜索框就是那个胶囊的落点。
    val flight = LocalMorphFlight.current
    val morphKey = tagMorphKey(initialQuery)
    // ⚠️ `settled` 是**每帧都在变**的，**只在 key 命中之后读** —— 无条件读会让整页
    //    在飞行期间每帧重组一次（同 `AlbumCover` 里那条说明）。
    val fieldHidden = flight?.key == morphKey && !flight.settled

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
        if (initialQuery.isBlank()) return@LaunchedEffect
        if (fillOnly) {
            // 只填不搜，`prefill` 自己保证只填一次（返回重组时不覆盖用户的编辑）。
            // 不走 `onKeywordChange`：那会起一次联想请求，而用户还没开始编辑。
            viewModel.prefill(initialQuery)
        } else if (viewModel.submitted.value.isBlank()) {
            viewModel.search(initialQuery)
        }
    }

    // ⚠️ `showClearDialog` 声明在**顶层、Column 之外**：历史分支一旦被清空就不再组合，
    // 状态留在分支里会跟着一起没（弹窗会自己关掉）。
    var showClearDialog by remember { mutableStateOf(false) }

    // 待收藏为标签的搜索词。与上面同一个理由：弹层必须留在顶层，不能挂在历史分支里。
    var collectingTerms by remember { mutableStateOf<List<String>?>(null) }

    // 历史选择态：与详情页标签选择同一套 —— 爱心键进入、点胶囊勾选、确认后选分组。
    var historySelecting by remember { mutableStateOf(false) }
    var selectedHistory by remember { mutableStateOf<Set<String>>(emptySet()) }

    // 当前打开的筛选弹层。
    var openPicker by remember { mutableStateOf<SearchPicker?>(null) }

    // 高级查询弹层。**不是常用功能**，所以整块收在弹层里 —— 不放常驻的键排，
    // 那会白占搜索页一条。入口是输入框尾部那枚调节键。
    var syntaxOpen by remember { mutableStateOf(false) }

    // 提示条全 App 只有 `AppNavHost` 上那一处，这里只取发送入口。
    val notify = LocalNotifier.current

    val focusManager = LocalFocusManager.current

    // 选择态里返回键只退出选择，不离开搜索页（同详情页标签选择）。
    BackHandler(enabled = historySelecting) {
        historySelecting = false
        selectedHistory = emptySet()
    }

    // 结果页返回：先退回带搜索历史的那一屏，再按一次才离开。
    // ⚠️ **只对「从主页空手进来」的这一趟生效**（`initialQuery` 为空）。
    // 带词进来的（详情页点标签 / 标题弹窗）是探索路径，返回必须一步回上一级 ——
    // 否则要按两次返回才退得出去。
    // 历史为空时也没有可退回的内容，交给默认返回直接离开。
    BackHandler(
        enabled = initialQuery.isBlank() &&
            submitted.isNotBlank() &&
            keyword.isNotBlank() &&
            history.isNotEmpty(),
    ) {
        viewModel.backToHistory()
    }

    // 一打字历史分支就让位，选择态跟着收掉 —— 别让它在下一次清空输入框时冒出来。
    LaunchedEffect(keyword) {
        if (keyword.isNotBlank() && historySelecting) {
            historySelecting = false
            selectedHistory = emptySet()
        }
    }

    // 搜完就收键盘 —— 结果区被键盘盖住等于没搜到（这一页刻意不让出 ime insets，
    // 键盘只是盖在列表上面，见文件头）。
    //
    // ⚠️ 挂在 `submitted` 上，而不是写进 `submit()`：提交搜索的出口不止一个 ——
    // 回车 / 放大镜 / 联想词 / 历史胶囊 / 从详情页点标签带词进来，**它们最后都写这个字段**。
    // 写进 `submit()` 的话联想词和历史胶囊那两条路就漏了。
    //
    // `#编号` 那一支不写 `submitted`（它直接跳详情页），但那时输入框整棵离开组合、
    // 焦点自然释放，键盘自己就收了 —— 不用在这儿再管。
    LaunchedEffect(submitted) {
        if (submitted.isNotBlank()) focusManager.clearFocus()
    }

    // 输入框走 `TextFieldState` 版本：只有它能拿到 `ScrollState`，拖手柄到边缘时才滚得动。
    // VM 的 `keyword` 仍是唯一给外部看的值，两边同步见下面两个 effect。
    val fieldState = remember { TextFieldState(viewModel.keyword.value) }
    val fieldScroll = rememberScrollState()
    val echo = remember { TextEcho(fieldState.text.toString()) }
    // 不进状态：onTextLayout 每次布局都会回调，写状态会引发多余的重组
    val fieldLayout = remember { FieldLayoutRef() }

    // 输入框 → VM。`echo` 记下输入框最后报出的值，用来认出 VM 那边的回声。
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { text ->
            // ⚠️ 与 `echo` 相同就跳过：首帧那次发射是建框时的空串，而进页时 `prefill` / `search`
            //    已经先把词写进 VM 了，不跳过就会用空串把它盖掉（标题预填、点标签都踩到过）。
            if (text == echo.value) return@collect
            echo.value = text
            if (text != viewModel.keyword.value) viewModel.onKeywordChange(text)
        }
    }
    // VM → 输入框：只接外部改动（搜索时去空格、联想词、历史、预填、高级查询）。
    // ⚠️ 比的是 `echo` 不是输入框当前内容：快速连打时 VM 落后一拍，拿当前内容比会把刚打的字盖掉。
    LaunchedEffect(keyword) {
        if (keyword != echo.value) {
            echo.value = keyword
            fieldState.setTextAndPlaceCursorAtEnd(keyword)
        }
    }
    FieldEdgeAutoScroll(fieldState, fieldScroll) { fieldLayout.get?.invoke() }

    val idMode = isIdQuery(keyword)
    val idHit = parseIdQuery(keyword)

    /**
     * 两个提交入口（放大镜与输入法的「搜索」）。`#` 模式下**不发搜索请求**：
     * 格式对就进详情页，格式不对什么都不做 —— 页面上已经写着格式是怎么回事。
     */
    fun submit(query: String = fieldState.text.toString()) {
        if (!isIdQuery(query)) {
            viewModel.search(query)
        } else {
            parseIdQuery(query)?.let(onOpenAlbumId)
        }
    }

    /**
     * 打开某一维的筛选弹层。
     *
     * ⚠️ **先把键盘收掉，再开弹层。** 这一页刻意不吃 ime insets（见文件头），键盘在的时候
     * 它只是**盖在列表上面**；而弹层是独立窗口、它**要吃** ime insets。键盘还立着就开弹层，
     * 两个窗口会为同一段时间抢 insets，表现就是「点筛选那一下卡一下」——
     * 实测（`FilterPerf` + `JankMonitor`）点完紧跟着一帧 77ms。
     *
     * 顺带也是对的交互：都在挑取值了，输入框没必要还占着键盘。
     */
    fun openPickerSheet(picker: SearchPicker) {
        focusManager.clearFocus()
        if (picker == SearchPicker.TYPE || picker == SearchPicker.VARIANT) viewModel.ensureCategoryTree()
        openPicker = picker
    }

    // ⚠️ 必须 fillMaxSize 而不是 wrap-content：结果分支的 `AlbumListPane` 靠
    // `weight(1f)` 限高（见下面那条注释），weight 只在 Column 自身有界时才有
    // 剩余高度可分 —— wrap 的 Column 会让列表拿满全屏高、底部溢出到屏幕外。
    //
    // ⚠️ 刻意**不吃 ime insets**。以前这里挂了
    // `windowInsetsPadding(ime.exclude(navigationBars))`，键盘收起的动画里每一帧
    // 都在重排整页 —— 恰好和「搜索结果落地」的首帧组合叠在同一瞬间，就是
    // 「结果出来第一时间滑不动」的一部分。去掉后键盘只是盖在列表上面：
    // 打字时键盘以下的历史 / 联想够不着，等收起键盘即可（同输入法聊天类 App 的惯例）。
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            state = fieldState,
            scrollState = fieldScroll,
            onTextLayout = { getResult -> fieldLayout.get = getResult },
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.sm,
                    bottom = Spacing.sm,
                )
                // 形变用：把「标签该落到哪儿」报回去。从首页搜索框进来时没有飞行，是 no-op。
                .onGloballyPositioned { coords ->
                    flight?.arrive(morphKey, coords.boundsInWindow())
                }
                // 标签还在飞的时候先把输入框藏起来 —— 浮层里那个正在变形的胶囊就是它。
                // ⚠️ 只改透明度：**布局不能塌**，落点还得靠它量出来。
                .alpha(if (fieldHidden) 0f else 1f),
            lineLimits = TextFieldLineLimits.SingleLine,
            placeholder = { Text("搜索作品或 #编号") },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        // ⚠️ 先收键盘再开弹层，同 `openFacetSheet` —— 这一页刻意不吃
                        // ime insets，而弹层是独立窗口、它要吃；键盘立着就开，两个窗口
                        // 抢 insets，表现是点下去卡一下。弹层自己会重新聚焦。
                        focusManager.clearFocus()
                        syntaxOpen = true
                    }) {
                        Icon(Icons.Outlined.Tune, contentDescription = "高级搜索")
                    }
                    IconButton(onClick = { submit() }) {
                        Icon(Icons.Filled.Search, contentDescription = "搜索")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { submit() },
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
                selecting = historySelecting,
                selected = selectedHistory,
                onPick = viewModel::search,
                onToggle = { term ->
                    selectedHistory = if (term in selectedHistory) {
                        selectedHistory - term
                    } else {
                        selectedHistory + term
                    }
                },
                onEnterSelect = {
                    // 选择态要看得见胶囊，键盘先收掉
                    focusManager.clearFocus()
                    historySelecting = true
                    selectedHistory = emptySet()
                },
                onCancelSelect = {
                    historySelecting = false
                    selectedHistory = emptySet()
                },
                onConfirmSelect = {
                    if (selectedHistory.isNotEmpty()) {
                        // 弹层是独立窗口、要吃 ime insets；先收键盘再开，
                        // 免得两个窗口抢 insets（同 `openFacetSheet`）。
                        focusManager.clearFocus()
                        collectingTerms = selectedHistory.sorted()
                    }
                },
                onRemove = { term ->
                    viewModel.removeHistory(term)
                    notify("已删除")
                },
                onClearAll = { showClearDialog = true },
            )
        } else if (submitted.isBlank() || keyword.isBlank()) {
            // ⚠️ `keyword.isBlank()` 这一支不能省：从结果页返回、或清空历史之后，
            // 输入框为空而 `submitted` 还留着旧词 —— 漏掉它就会落进下面的结果分支，
            // 把上一轮结果重新露出来（「清空历史后凭空搜了一次」）。
            // weight(1f)：空态文案居中在输入框以下的剩余空间里，而不是被
            // fillMaxSize 撑到全屏高、中心点往下偏一个输入框。
            EmptyBox(
                icon = Icons.Filled.Search,
                title = "输入关键词开始搜索",
                description = "也可以直接输入 #编号。",
                modifier = Modifier.weight(1f),
            )
        } else {
            // 所有筛选由服务端处理，切换条件后从第一页重新加载。
            ListToolbar(
                viewMode = viewMode,
                onViewModeChange = viewModel::setViewMode,
                filters = listOf(
                    ToolbarFilter(
                        label = if (sort == SearchSort.NEW) "时间" else sort.label,
                        active = sort != SearchSort.NEW,
                        onClick = { openPickerSheet(SearchPicker.SORT) },
                    ),
                    ToolbarFilter(
                        label = filter.type ?: FacetKind.TYPE.title,
                        active = filter.type != null,
                        onClick = { openPickerSheet(SearchPicker.TYPE) },
                    ),
                    ToolbarFilter(
                        label = filter.variant ?: FacetKind.VARIANT.title,
                        active = filter.variant != null,
                        onClick = { openPickerSheet(SearchPicker.VARIANT) },
                    ),
                    ToolbarFilter(
                        label = when (ai.size) {
                            0 -> "AI"
                            1 -> ai.first().label
                            else -> "AI (${ai.size})"
                        },
                        active = ai.isNotEmpty(),
                        onClick = { openPickerSheet(SearchPicker.AI) },
                    ),
                ),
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
                    if (filter.active || ai.isNotEmpty() || sort != SearchSort.NEW) {
                        EmptyBox(
                            icon = Icons.Outlined.FilterAltOff,
                            title = "没有符合筛选条件的结果",
                            description = "试试放宽筛选条件。",
                        )
                    } else {
                        EmptyBox(
                            icon = Icons.Outlined.SearchOff,
                            title = "没有搜到「$submitted」",
                            description = "换个关键词，或用 #编号 精确查找。",
                        )
                    }
                },
                onAddDownload = viewModel::addToQueue,
                onAddFavorite = viewModel::addFavorite,
                onRemoveFavorite = viewModel::removeFavorite,
                resetKey = Triple(filter, sort, ai),
                modifier = Modifier.weight(1f),
            )
        }
    }

    // 单条删除不确认、清空要确认 —— 这个不对称是有意的：
    // 单条误删的代价只是重打一次词，而清空不可逆。同 `DownloadTab` 的删除确认。
    if (showClearDialog) {
        AppDialog(
            onDismissRequest = { showClearDialog = false },
            title = "清空搜索历史？",
            confirmText = "清空",
            destructive = true,
            onConfirm = {
                viewModel.clearHistory()
                showClearDialog = false
            },
            dismissText = "取消",
            onDismiss = { showClearDialog = false },
        ) {
            Text(
                text = "将删除全部 ${history.size} 条搜索记录，无法恢复。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    when (openPicker) {
        SearchPicker.AI -> SearchAiSheet(
            selected = ai,
            onApply = { value ->
                viewModel.selectAi(value)
                openPicker = null
            },
            onDismiss = { openPicker = null },
        )

        SearchPicker.SORT -> SearchSortSheet(
            selected = sort,
            onSelect = { value ->
                viewModel.selectSort(value)
                openPicker = null
            },
            onDismiss = { openPicker = null },
        )

        SearchPicker.TYPE, SearchPicker.VARIANT -> {
            val kind = if (openPicker == SearchPicker.TYPE) FacetKind.TYPE else FacetKind.VARIANT
            SearchFacetSheet(
                kind = kind,
                group = when (kind) {
                    FacetKind.TYPE -> facets.types
                    FacetKind.VARIANT -> facets.variants
                },
                selected = when (kind) {
                    FacetKind.TYPE -> filter.type
                    FacetKind.VARIANT -> filter.variant
                },
                onSelect = { value ->
                    when (kind) {
                        FacetKind.TYPE -> viewModel.selectType(value)
                        FacetKind.VARIANT -> viewModel.selectVariant(value)
                    }
                    openPicker = null
                },
                onDismiss = { openPicker = null },
                emptyHint = if (treeReady) "当前搜索结果里没有可选的取值" else "分类目录加载中，请稍候。",
                hint = if (hasServerFacets) "条数统计当前搜索的全部结果。" else null,
                contentBlocks = { contentBlocks { openPicker = null } },
            )
        }

        null -> Unit
    }

    // 高级查询。⚠️ 它只写 `keyword`（走 `onKeywordChange`），**不触发搜索** ——
    // 拼完由用户自己按放大镜 / 回车。弹层里每改一下都实时回写，所以关掉时输入框已是最新。
    if (syntaxOpen) {
        SearchSyntaxSheet(
            initial = keyword,
            onChange = viewModel::onKeywordChange,
            // 走页面自己那条提交路径 —— `#编号` 那一支也一并处理了
            onSubmit = { submit(it) },
            onDismiss = { syntaxOpen = false },
        )
    }

    // 历史选择态的「确认」：与详情页收藏标签同一个归属弹层。
    // 选中的词若本来就同属一个分组，预选它；混合 / 未收藏 / 未分组则落在「未分组」。
    collectingTerms?.let { terms ->
        val groupIds = tagGroups.mapTo(HashSet()) { it.id }
        val initialGroupId = terms
            .map { name -> favoriteTags.firstOrNull { it.name == name }?.groupId }
            .distinct()
            .singleOrNull()
            ?.takeIf { it in groupIds }
        TagGroupPickerSheet(
            title = "收藏为标签",
            hint = "选中的 ${terms.size} 个标签会一起进这个分组。",
            initialGroupId = initialGroupId,
            groups = tagGroups,
            ungroupedCount = favoriteTags.count {
                it.groupId == null || it.groupId !in groupIds
            },
            countOf = { id -> favoriteTags.count { it.groupId == id } },
            onDismiss = { collectingTerms = null },
            onConfirm = { groupId, newGroupName ->
                viewModel.addFavoriteTags(terms, groupId, newGroupName)
                collectingTerms = null
                historySelecting = false
                selectedHistory = emptySet()
                notify("已加入收藏标签")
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

private enum class SearchPicker {
    SORT,
    TYPE,
    VARIANT,
    AI,
}

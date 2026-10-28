package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.repo.FavoriteGroupItem

/**
 * 长按作品后 / 书架多选后的分组选择弹层：**多选**，一本书可以同时进多个分组。
 *
 * 书架、详情页、阅读器三处（单本）+ 书架的「浏览记录」/「已缓存」两列多选（批量）共用
 * （同 `FavoriteToggle` 放在 `ui/common` 的理由 —— 同一件事在不同页面表现成两样，
 * 用户就该怀疑它们是不是同一件事了）。
 *
 * ```
 * ┌────────────────────────────────────┐
 * │ 加入分组                            │
 * ├────────────────────────────────────┤
 * │ 不勾任何分组 = 「未分组」。          │
 * │ ╭────────────────────────────────╮ │
 * │ │ ☑ 本子                          │ │
 * │ │ ────────────────────────────── │ │
 * │ │ ☐ 同人志                        │ │
 * │ │ ────────────────────────────── │ │
 * │ │ ＋ 新建分组                     │ │
 * │ ╰────────────────────────────────╯ │
 * ├────────────────────────────────────┤
 * │      [ 取消 ]      [ 保存 ]         │
 * └────────────────────────────────────┘
 * ```
 *
 * ## 单本与批量的差别：覆盖 vs 只增
 *
 * 单本那条路径的保存是 `setGroups` —— **先清后插**，弹层里画着的勾选就是这本的全部归属。
 * 批量（书架两列多选）那条是 `LibraryDao.addFavorites` —— **只增不减**，因为 N 本的现状
 * 各不相同，勾选框只能全部空白，勾了就是「追加到这些分组」，已经在里面的跳过。
 * 覆盖式在看不见现状的地方会静默删东西，所以两条路径的标题与说明句也**不能共用**
 * —— 由 [batchCount] 一处切换，别把它拆成调用方各传一份文案。
 *
 * ## 为什么是行，不是胶囊
 *
 * 这里要在 N 个分组里挑几个。胶囊视觉高只有 32dp、相邻又近，点歪一个就加错分组，
 * 而且**看不出来**（分组名往往只差一两个字）；长短不一的名字铺下来还会参差不齐。
 * 整行 52dp 高、通栏宽，两个问题一起消失。
 *
 * ## 合成的「全部」「未分组」不在这张弹层里
 *
 * 它们只存在于**筛选**侧（书架那个弹层）。归属侧表达「没有分组」的方式就是
 * **一个都不勾** —— 再摆一个「未分组」勾选项等于把同一件事说两遍。
 *
 * 勾选非空时 `setGroups` 会顺手把这本一起收藏（不变式：在分组里 ⇒ 一定在收藏里），
 * 所以未收藏的作品勾一个分组再保存，等于同时完成收藏 —— 说明文字照实写。
 *
 * ## 保存才落库
 *
 * 「＋新建分组」建的是**待落库**的名字：新行立刻出现，点「保存」时才和勾选
 * **同一个事务**一起写（见 `LibraryDao.setGroups`）。所以点「取消」不会留下半个空分组。
 *
 * ## ⚠️ 这里不渲染任何作品标题
 *
 * 长按的那张卡片就在眼前，标题是冗余的。顺带也让 `WorkSafeGuardTest`
 * （源码扫描，禁止直接渲染 `*.title`）不会因为这个新文件变红。
 */
/**
 * 弹层这次是为什么开的。**它同时决定标题与说明句** —— 三条路径的保存语义不同
 * （单本是覆盖、批量是只增），文案必须跟着一起换。
 *
 * 做成「调用方各传一份文案」的话，五个调用点各说各话，漏一次就是撒谎，
 * 而且没有任何东西会拦住它。文案收在这里，调用方只声明意图。
 */
sealed interface GroupPickerIntent {
    /** 单本（长按作品）。勾选画的就是这本的全部归属，保存是**覆盖式**（`setGroups`）。 */
    data class Single(val favorited: Boolean) : GroupPickerIntent

    /** 书架「浏览记录」/「已缓存」两列多选：这几本还没收藏，保存 = 收藏 + 可选归组。 */
    data class BatchFavorite(val count: Int) : GroupPickerIntent

    /** 书架「收藏」列多选：只归组，收藏本身不动。 */
    data class BatchGroup(val count: Int) : GroupPickerIntent

    /** 标题。 */
    val title: String
        get() = when (this) {
            is Single, is BatchGroup -> "加入分组"
            is BatchFavorite -> "加入收藏"
        }

    /** 标题下那句说明。 */
    val hint: String
        get() = when (this) {
            is Single -> if (favorited) {
                "不勾任何分组就是「未分组」，收藏本身不受影响。"
            } else {
                "勾选任意分组后，这本会一并收藏。"
            }

            // ⚠️ 两条批量都必须写出「已经在里面的不会退出」：这是这一屏与单本那屏
            // 长得一样、行为却相反的地方（那边取消勾 = 移出，这边取消勾什么也不会发生）。
            is BatchFavorite ->
                "勾了就是把这 $count 本加进去，已经在里面的不会退出；不勾就是只收藏、不进分组。"

            is BatchGroup ->
                "勾了就是把这 $count 本加进去，已经在里面的不会退出；收藏本身不受影响。"
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteGroupPickerSheet(
    groups: List<FavoriteGroupItem>,
    checked: Set<Long>,
    intent: GroupPickerIntent,
    onDismiss: () -> Unit,
    onConfirm: (ids: Set<Long>, newNames: List<String>) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // 只有真实的分组可以勾（合成的两行 id 为 null）
    val userGroups = remember(groups) { groups.filter { it.id != null } }

    var checkedIds by remember(checked) { mutableStateOf(checked) }
    var pending by remember { mutableStateOf<List<String>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }

    val visible = if (query.isBlank()) {
        userGroups
    } else {
        userGroups.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }

    // 查重按**全量**算，不是按筛出来的那批 —— 否则搜着「本子」建一个屏上看不见的重名分组。
    val existingNames = userGroups.map { it.name } + pending

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        // 阅读器里开这个弹层时系统栏是藏着的，弹层有自己的 window，得再藏一次
        ImmersiveDialogWindow()
        Column(Modifier.fillMaxWidth()) {
            GroupSheetTitle(intent.title)
            GroupSheetDivider()

            GroupSheetBody {
                GroupSheetHint(intent.hint)

                GroupSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    show = userGroups.size >= GROUP_SEARCH_THRESHOLD,
                )

                GroupScroll {
                    GroupCard {
                        visible.forEach { item ->
                            GroupPickRow(
                                label = item.name,
                                checked = item.id in checkedIds,
                                onClick = {
                                    checkedIds = if (item.id in checkedIds) {
                                        checkedIds - item.id!!
                                    } else {
                                        checkedIds + item.id!!
                                    }
                                },
                            )
                        }

                        pending.forEach { name ->
                            GroupPickRow(
                                // 刚打的名字一律先勾上 —— 用户打了它就是想加进去
                                label = name,
                                checked = true,
                                onClick = { pending = pending - name },
                                trailing = {
                                    Text(
                                        text = "待新建",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                            )
                        }

                        NewGroupRow(
                            draftName = query.takeIf { it.isNotBlank() },
                        ) {
                            draft = query.trim()
                            naming = true
                        }
                    }

                    if (query.isNotBlank() && visible.isEmpty() && pending.isEmpty()) {
                        GroupSheetEmpty("没有匹配的分组")
                    }
                }
            }

            GroupSheetDivider()
            GroupSheetActions(
                onCancel = onDismiss,
                onConfirm = { onConfirm(checkedIds, pending) },
            )
        }
    }

    if (naming) {
        GroupNameDialog(
            title = "新建分组",
            existing = existingNames,
            initial = draft,
            onConfirm = { name ->
                pending = pending + name
                naming = false
                draft = ""
                query = ""
            },
            onDismiss = { naming = false },
        )
    }
}

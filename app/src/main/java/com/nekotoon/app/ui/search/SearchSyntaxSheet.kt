package com.nekotoon.app.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.GroupSheetBody
import com.nekotoon.app.ui.common.GroupSheetDivider
import com.nekotoon.app.ui.common.GroupSheetHint
import com.nekotoon.app.ui.common.GroupSheetTitle
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 高级查询的编辑弹层。
 *
 * 站点那套语法（空格 = AND、`-` 排除、`OR`、括号分组、`"` 严格字串、`tags:` 那一组前缀）
 * **不是常用功能**，所以整块收在这里 —— 只在输入框尾部那枚键点开时才占屏幕。
 *
 * ⚠️ **弹层里必须有自己的输入框。** 只放记号键的话，用户插完就接不上打字，
 * 只能反复开关。所以这里的编辑区是完整的 `TextFieldValue`（带光标与选区），
 * 插入沿用它 —— 和搜索页那个输入框是两份独立的状态。
 *
 * ⚠️ **每次改动实时回写**（[onChange]），不是「完成」时才写：手势下滑关掉弹层同样不丢。
 *
 * ⚠️ 打开之前调用方要**先把键盘收掉**（见 `SearchScreen` 里那处说明）—— 搜索页刻意不吃
 * ime insets，而这一层是独立窗口、它要吃，键盘立着就开会抢 insets、点下去卡一下。
 * 收掉之后由这里的 `focusRequester` 重新聚焦。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SearchSyntaxSheet(
    initial: String,
    onChange: (String) -> Unit,
    /** 回车 / 点放大镜：拿当前串**去搜**（调用方走它自己那条提交路径，含 `#编号` 那一支）。 */
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    // 光标落在末尾：进这一层多半是接着往后面拼
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    // 样例默认收起 —— 它们只是「想不起来怎么拼」时的参考，摊开会把弹层撑得很长
    var samplesOpen by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // 节点还没挂上时 `requestFocus` 会抛，抢不到顶多再点一下输入框
        runCatching { focusRequester.requestFocus() }
    }

    /** 改完串两边一起更新：`field` 管光标，`onChange` 是往搜索页回写。 */
    fun apply(text: String, cursor: Int) {
        field = TextFieldValue(text, TextRange(cursor))
        onChange(text)
    }

    fun insert(token: QueryToken) {
        val edit = insertQueryToken(field.text, field.selection.start, field.selection.end, token)
        apply(edit.text, edit.cursor)
    }

    /** 拼完就搜出去，顺手收掉弹层 —— 用户在这一层就是为了搜，不该逼他回去再按一次。 */
    fun submit() {
        onSubmit(field.text)
        onDismiss()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(Modifier.fillMaxWidth()) {
            GroupSheetTitle("高级搜索")
            GroupSheetDivider()

            OutlinedTextField(
                value = field,
                // ⚠️ 不能用 `apply` —— 那会把光标塌缩成一个点，用户选中的那一段就没了。
                // 打字时光标/选区是输入法给的，原样收下。
                onValueChange = {
                    field = it
                    onChange(it.text)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md)
                    .focusRequester(focusRequester),
                singleLine = true,
                placeholder = { Text("護士 -3D tags:漢化") },
                // 回车和放大镜都是「搜出去并收起来」
                trailingIcon = {
                    IconButton(onClick = { submit() }) {
                        Icon(Icons.Filled.Search, contentDescription = "搜索")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )

            // 记号键。**用 FlowRow 换行、不横滚** —— 八枚都带作用说明，横着要找半天。
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                QueryToken.entries.forEach { token ->
                    PillButton(text = token.label, onClick = { insert(token) })
                }
            }

            // 样例可以滚（弹层超屏时兜住），输入框和键排固定在上面。
            GroupScroll {
                GroupSheetBody {
                    // 提示挂在按钮**右边**、和按钮同一行 —— 收起时也要看得见，
                    // 不然用户不知道这枚键是干什么的。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        PillButton(
                            text = if (samplesOpen) "收起" else "案例",
                            // ⚠️ 展开 / 收起类**必须带箭头**（`ui-design.md` §四）
                            icon = if (samplesOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            height = Sizes.ChipSmall,
                            onClick = { samplesOpen = !samplesOpen },
                        )
                        GroupSheetHint(
                            text = "下面是一些案例，点任一条填进上面的输入框。",
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // ⚠️ 容器高度跟着内容变 —— 不补这个动画，弹层顶边是瞬间跳过去的
                    // （同阅读设置弹层切段那处，`Motion.settleSize`）
                    AnimatedVisibility(
                        visible = samplesOpen,
                        enter = expandVertically(Motion.settleSize),
                        exit = shrinkVertically(Motion.settleSize),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            EXAMPLE_QUERIES.forEach { sample ->
                                QuerySampleRow(
                                    sample = sample,
                                    onClick = { apply(sample.query, sample.query.length) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 一条样例：查询串 + 它是干什么的。 */
private data class QuerySample(val query: String, val hint: String)

/**
 * 样例表。读者是「知道有这套语法、但想不起来怎么拼」的人，所以每条都挑一个**真实场景**
 * 而不是抽象说明 —— 「排除」这种东西说十遍不如给一个 `護士 -3D` 看。
 */
private val EXAMPLE_QUERIES = listOf(
    QuerySample("護士 -3D", "两个词都要有，但排除带 3D 的"),
    QuerySample("護士 OR 制服", "有任一个就成"),
    QuerySample("tags:漢化", "只在标签里找，不看标题"),
    QuerySample("title:護士", "只在标题里找"),
    QuerySample("(title:護士 OR 護士) -3D", "括号把 OR 收成一组，再整体排除 3D"),
)

/**
 * 一条样例行：整行可点，点了把它填进输入框。
 *
 * 串本身用主色（读起来像「这个可以点」），说明跟在下面一行用弱色 ——
 * 同 `EmptyBox` 的「主句说状态、说明给出路」那条：两者分开，别压进一个字符串。
 */
@Composable
private fun QuerySampleRow(sample: QuerySample, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // ⚠️ `clip` 必须在 `clickable` 之前，否则方形水波纹会露在圆角外
            .clip(AppShapes.Chip)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
    ) {
        Text(
            text = sample.query,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = sample.hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

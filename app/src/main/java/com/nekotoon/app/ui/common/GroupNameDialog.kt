package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nekotoon.app.data.repo.ALL_GROUP_NAME
import com.nekotoon.app.data.repo.UNGROUPED_GROUP_NAME

/**
 * 分组名长度上限。
 *
 * 12 个字是**显示约束**倒推出来的：分组名要挤在书架左上角那个筛选胶囊里
 * （`ListToolbar.FilterChipButton`），胶囊只能用剩余宽度、超了走省略号。
 * 本机屏宽约 395dp，扣掉页面边距和右边的视图切换键，12 个汉字已经是能读全的上限。
 */
private const val MAX_GROUP_NAME = 12

/** 合成行的名字，用户不能再拿它们命名分组 —— 撞上了列表里就看不出谁是谁。 */
private val SYNTHETIC_GROUP_NAMES = setOf(ALL_GROUP_NAME, UNGROUPED_GROUP_NAME)

/** 分组名不合法的几种情况。 */
enum class GroupNameError {
    /** 空或全是空白。 */
    Blank,

    /** 超过 [MAX_GROUP_NAME]。 */
    TooLong,

    /** 和「全部」/「未分组」这两个合成行撞名。 */
    Reserved,

    /** 和已有分组重名。 */
    Duplicate,
}

/**
 * 分组名校验。**纯函数**，抽出来是为了能进 JVM 单测 —— Compose 侧的
 * `OutlinedTextField` 校验在无设备环境里验不了（同 `TagBlock.fitInLines` 的做法）。
 *
 * [existing] 是**全量**的已有分组名，不是当前搜出来的那批 —— 否则搜「本子」时
 * 建一个屏上看不见的重名分组，两行会一模一样。
 *
 * ⚠️ 「全部2」「未分组本」**不**算保留字：列表上不会看混，只有完全相等才拦。
 */
internal fun groupNameError(raw: String, existing: List<String>): GroupNameError? {
    val name = raw.trim()
    return when {
        name.isEmpty() -> GroupNameError.Blank
        name.length > MAX_GROUP_NAME -> GroupNameError.TooLong
        name in SYNTHETIC_GROUP_NAMES -> GroupNameError.Reserved
        existing.any { it.trim() == name } -> GroupNameError.Duplicate
        else -> null
    }
}

private fun GroupNameError.message() = when (this) {
    GroupNameError.Blank -> "分组名不能为空"
    GroupNameError.TooLong -> "最多 $MAX_GROUP_NAME 个字"
    GroupNameError.Reserved -> "「${SYNTHETIC_GROUP_NAMES.joinToString("」「")}」是保留名，换一个"
    GroupNameError.Duplicate -> "已经有同名分组了"
}

/**
 * 取分组名的弹层。新建和重命名共用，差别只在 [title] 和 [initial]。
 *
 * 四个错误都走输入框下方的行内提示（`isError` + `supportingText`），
 * **有错时确认键直接禁用** —— 让按钮点下去没反应比让提示文字告诉用户哪里错了难懂得多。
 * 这里也不用 `Snackbar` / `Toast`：本 App 没有那种反馈通道，弹层里再加一层弹层更糟。
 *
 * @param existing 全量已有分组名，用来查重。重命名时调用方要把**自己原来的名字**排除掉。
 */
@Composable
fun GroupNameDialog(
    title: String,
    existing: List<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    initial: String = "",
) {
    var text by remember { mutableStateOf(initial) }
    val error = groupNameError(text, existing)

    // 空输入框在刚打开时先别骂一句 —— 那一刻用户什么都还没做。
    // 确认键仍然按**真实**校验结果禁用，只有提示文字在这时是中性色的。
    val showError = error != null && !(error == GroupNameError.Blank && text.isEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = showError,
                    placeholder = { Text("分组名") },
                    supportingText = {
                        Text(
                            text = if (showError) error.message() else "最多 $MAX_GROUP_NAME 个字",
                            color = if (showError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = error == null,
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

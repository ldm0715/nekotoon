package com.wnacgreader.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 首次启动时的「是否在工作场合」询问。
 *
 * 三个选项都摆出来，而不是「是/否」二选一 —— 因为「糊图」和「不出图」
 * 的安全级别差很多（前者仍会下载原图），用户有权知道并自己选。
 *
 * 不可点外部关闭：这是个安全相关的选择，不能糊里糊涂地默认过去。
 */
@Composable
fun WorkModeDialog(onChoose: (WorkMode) -> Unit) {
    AlertDialog(
        onDismissRequest = { /* 必须显式选择 */ },
        title = { Text("现在是工作场合吗？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text(
                    "本应用的内容为 18+。选一个显示级别，之后可以在「设置」里随时改。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "· 马赛克 —— 图片糊到认不出，但原图仍会下载并缓存到本机\n" +
                        "· 不出图 —— 完全不发图片请求，只显示页码\n" +
                        "· 正常 —— 直接显示",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onChoose(WorkMode.NO_IMAGES) }) { Text("不出图") }
        },
        dismissButton = {
            // AlertDialog 只给两个按钮位，第三个放在 dismiss 区里并排
            androidx.compose.foundation.layout.Row {
                TextButton(onClick = { onChoose(WorkMode.MOSAIC) }) { Text("马赛克") }
                TextButton(onClick = { onChoose(WorkMode.OFF) }) { Text("正常显示") }
            }
        },
    )
}

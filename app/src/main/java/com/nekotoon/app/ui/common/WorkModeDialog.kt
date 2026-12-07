package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekotoon.app.data.prefs.WorkMode
import com.nekotoon.app.ui.theme.Spacing

@Composable
fun WorkModeDialog(onChoose: (WorkMode) -> Unit) {
    AppDialogShell(
        onDismissRequest = { /* 必须显式选择 */ },
        dismissOnBackPress = false,
        dismissOnClickOutside = false,
    ) {
        Text(
            text = "现在是工作场合吗？",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(Spacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                "本应用的内容为 18+，之后可在「设置」里随时修改。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "· 马赛克：封面打码、标题脱敏\n· 不出图：不发图片请求，仅显页码\n· 正常：直接显示",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Spacing.xl))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton(
                onClick = { onChoose(WorkMode.NO_IMAGES) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("不出图") }
            TonalButton(
                onClick = { onChoose(WorkMode.MOSAIC) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("马赛克") }
            TonalButton(
                onClick = { onChoose(WorkMode.OFF) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("正常显示") }
        }
    }
}

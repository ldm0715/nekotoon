package com.nekotoon.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 备份 / 恢复对比里的「增加」绿。
 *
 * 取值与测速的「好」同一档（浅色 `#2E7D32` / 深色 `#81C784`）：它们是同一类**语义色**
 * —— 不跟种子色走，也不塞进 `tertiary`。深浅由配色自己的明度判断，同 `isLightScheme`。
 */
@Composable
fun diffAddedColor(): Color =
    if (isLightScheme()) Color(0xFF2E7D32) else Color(0xFF81C784)

/** 备份 / 恢复对比里的「减少」红：直接取配色自带的 `error`，与全 App 的破坏性提示同色。 */
@Composable
fun diffRemovedColor(): Color = MaterialTheme.colorScheme.error

package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nekotoon.app.R
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.theme.Spacing

/**
 * 「开源许可」二级页：内置字体的 OFL 全文。
 *
 * 字体是 OFL 1.1 授权下的**修改版**（由 `artwork/build_font.py` 子集化并改名），
 * 协议要求随分发附带这份全文 —— 正文从 `res/raw/ofl.txt` 原样读出，
 * **不要改写、翻译或摘要**。文案改了就不再是协议要求随附的那一份。
 *
 * 不用 `MarkdownBody`：OFL 是纯文本，交给 Markdown 会把段内单换行压成空格
 * （见 `Markdown.kt`），`---` 分隔行也会变成画出来的分割线。
 */
@Composable
fun LicenseSection(onBack: () -> Unit) {
    val context = LocalContext.current
    val license = remember(context) {
        context.resources.openRawResource(R.raw.ofl).bufferedReader().use { it.readText() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.LICENSE.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Text(
                text = "内置字体 NekoToon Sans 由 Noto Sans SC 子集化而来，" +
                    "按 SIL Open Font License 1.1 授权，全文如下。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = license,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

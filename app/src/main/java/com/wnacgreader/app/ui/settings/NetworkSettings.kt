package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.LineManager
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.RouteListItem
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 接口线路 / 图片线路 / DoH 三个二级页。
 *
 * 三个页面结构一致：顶栏（返回 + 标题 + ⓘ + ↻）→ 一行当前状态 → 一张装内容的卡。
 * 长技术说明全部收进 ⓘ 后面的对话框 —— 它们只对排障有用，
 * 常驻正文会把真正的设置项挤出屏幕。
 */

@Composable
internal fun ApiLinesSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.API_LINES.title,
            actions = {
                HelpDialogButton(API_LINES_HELP)
                IconButton(onClick = viewModel::refreshLines, enabled = !lines.probing) {
                    if (lines.probing) {
                        // 注意是 strokeWidth，不是 size —— size 会让按钮被撑成大方块
                        CircularProgressIndicator(strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "重新探测全部线路")
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = Spacing.xl),
        ) {
            item("status") {
                SectionStatusText(
                    buildString {
                        append("当前线路：")
                        append(lines.currentBase ?: LineManager.DEFAULT_BASE)
                        lines.lastError?.let { append("\n$it") }
                    },
                )
            }

            // 只在不是默认线路时才显示 —— 它就是默认值时这个按钮没有意义
            if (lines.currentBase != null && lines.currentBase != LineManager.DEFAULT_BASE) {
                item("reset") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.lg, bottom = Spacing.sm),
                    ) {
                        AppTextButton(onClick = viewModel::resetLines) { Text("恢复默认线路") }
                    }
                }
            }

            item("list") {
                SettingsCard {
                    lines.lines.forEachIndexed { index, line ->
                        RouteListItem(
                            title = line.baseUrl,
                            subtitle = if (line.baseUrl == lines.currentBase) {
                                "当前使用中"
                            } else {
                                "点按切换到这条"
                            },
                            selected = line.baseUrl == lines.currentBase,
                            trailing = line.rttMs?.let { "$it ms" } ?: "未测速",
                            trailingIsError = false,
                            testEnabled = !lines.probing,
                            onTest = { viewModel.probeOne(line.baseUrl) },
                            showDivider = index < lines.lines.lastIndex,
                            onClick = { viewModel.selectLine(line.baseUrl) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ImgLinesSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.IMG_LINES.title,
            actions = {
                HelpDialogButton(IMG_LINES_HELP)
                IconButton(onClick = viewModel::probeImgDomains, enabled = !lines.probingImg) {
                    if (lines.probingImg) {
                        CircularProgressIndicator(strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "给图片域名测速")
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = Spacing.xl),
        ) {
            item("status") {
                SectionStatusText(
                    "当前图片域名：" + (lines.orderedImgDomains.firstOrNull()
                        ?: LineManager.DEFAULT_IMG_DOMAINS.first()),
                )
            }

            if (lines.orderedImgDomains.firstOrNull() != LineManager.DEFAULT_IMG_DOMAINS.first()) {
                item("reset") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = Spacing.lg, bottom = Spacing.sm),
                    ) {
                        AppTextButton(onClick = viewModel::resetImgDomain) { Text("恢复默认域名") }
                    }
                }
            }

            item("list") {
                SettingsCard {
                    // ⚠️ 用 orderedImgDomains 而不是 imgDomains —— 前者把当前选中的排在
                    // 第一位，和 `coverUrl(cover, imgDomains)` 实际取 `first()` 的行为一致。
                    // 用原始列表的话，「当前使用中」会标错行。
                    lines.orderedImgDomains.forEachIndexed { index, domain ->
                        RouteListItem(
                            title = domain,
                            subtitle = if (index == 0) "当前使用中" else "点按切换到这条",
                            selected = index == 0,
                            trailing = lines.imgRtt[domain]?.let { "$it ms" } ?: "未测速",
                            // 图片域名没有单条测速，整组一起测（按钮在顶栏）
                            onClick = { viewModel.selectImgDomain(domain) },
                            showDivider = index < lines.orderedImgDomains.lastIndex,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DohSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val endpoints by viewModel.dohEndpoints.collectAsStateWithLifecycle()
    // 用 endpoints 做 key：外部改了（比如恢复默认）就重建输入框内容
    var text by remember(endpoints) { mutableStateOf(endpoints.joinToString(",")) }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.DOH.title,
            actions = { HelpDialogButton(DOH_HELP) },
        )

        SectionStatusText("逗号分隔，从上到下尝试。系统 DNS 失败时才会用到。")

        SettingsCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SecondaryButton(
                        onClick = { viewModel.setDohEndpoints(text.split(',').map(String::trim)) },
                    ) {
                        Text("保存")
                    }
                    SecondaryButton(onClick = viewModel::resetDohEndpoints) { Text("恢复默认") }
                }
            }
        }
    }
}

// ---------------- 收起来的说明文字 ----------------

private val API_LINES_HELP = """
点某一条可以把它固定下来。固定之后自动探测不会再改动它，
除非那一条实测不可达（那时会切回自动选择并提示你）。

顶栏的 ↻ 会测所有线路的延迟，按最快的那条自动择优。
每行右侧的仪表图标只测那一条，用来单独排查某条线路。

「不可达」= 探测时连不上。注意接口恒返回 HTTP 200、错误写在 body 的 code 里，
所以这里的「可达」指的是 TCP + 响应正常，不代表业务一定成功。
""".trimIndent()

private val IMG_LINES_HELP = """
图片域名与接口线路是分开管的：接口走哪条线路，和封面/页图从哪个域名拉，
互不影响。

图片域名是**裸域名**，实际请求会拼上原图的 subdomain
（如 qy0.ru → img5.qy0.ru），所以这里看不到完整主机名。

「首选项」排第一的会被全 App 的封面、页图和详情页预览使用。
手动固定它之后自动排序不再改动；不固定时按实测 TTFB 升序。
""".trimIndent()

private val DOH_HELP = """
只有系统 DNS 解析失败时才会用到。

⚠️ 注意：wnacg.download 这类域名在 DNS 里根本不存在（NXDOMAIN），
DoH 也救不了 —— 图片能显示靠的是**把域名换成上面选的这个**，不是这里。
""".trimIndent()

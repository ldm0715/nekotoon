package com.wnacgreader.app.ui.settings

import android.os.SystemClock
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.LineManager
import com.wnacgreader.app.data.net.normalizeDohEndpoint
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.NoticeTone
import com.wnacgreader.app.ui.common.RouteListItem
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.common.SettingSection
import com.wnacgreader.app.ui.common.WarningBanner
import com.wnacgreader.app.ui.common.color
import com.wnacgreader.app.ui.common.speedTierOf
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 线路页（接口线路 + 图片线路合成一页）与 DoH 页。
 *
 * ## 为什么接口和图片合成一页
 *
 * 它们是同一件事的两半 —— 「请求走哪条路」和「图片从哪个域名拉」。分成两个入口，
 * 用户得进两次才能看全，而「网络」组那三行也本来就是碎的。
 *
 * 两栏的语义差别（**分开管的**：接口走哪条线路和图片从哪个域名拉互不影响）
 * 现在收进顶栏 ⓘ，那是这一页唯一能说清它们关系的地方。
 *
 * ## 版面
 *
 * 两个 `SettingSection`，各自的 ↻ 放在**标题右侧的 `action` 槽**里，顶栏只留返回 + ⓘ。
 * 顶栏那个「测全部」被去掉了：两个 ↻ 各测各的，不会搞混谁在测。
 */
@Composable
internal fun LinesSection(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    // ⚠️ 用**组合**作用域而不是 viewModelScope：这个 ViewModel 是 Activity 作用域、
    // 还和 pager 第 4 页共用，在里面 launch 的话用户退出这一页后测速会继续在后台跑。
    // 需求是「离开页面就停」—— 组合一销毁这个 scope 就取消，串行循环自然停下。
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.LINES.title,
            actions = { HelpDialogButton(LINES_HELP) },
        )

        // ⚠️ 这一条**常驻在最顶上**（用户要求的：放分组里的一行小字看不见）。
        // 用 Caution 档而不是 Warning 档 —— 它是提醒不是出错，常驻红底会变成墙纸。
        WarningBanner(
            text = "测速会真的发请求（一轮十几个），短时间反复测容易被限速封禁 —— " +
                "能用就别测了。",
            tone = NoticeTone.Caution,
        )

        // ⚠️ 这里**不写**「当前线路：xxx」那一行 —— 选中的那一行已经有 3dp 竖条 +
        // 标题加重，再写一遍是同一件事说两次。
        //
        // 真出错时用 **Warning 档**：限速是「你再点下去会更糟」，必须比上面那条常驻提醒更重。
        lines.lastError?.let { WarningBanner(it) }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = Spacing.xl),
        ) {
            item("api") {
                SettingSection(
                    title = "接口线路",
                    action = {
                        Row {
                            // 恢复默认放在 ↻ **左边**，而且**一直显示**（已经是默认值时置灰）。
                            // 以前它是列表下面一行条件显示的文字按钮 —— 用户根本找不到，
                            // 而且"没有这个按钮"和"你已经在默认值上"两种情况长得一模一样。
                            ResetButton(
                                enabled = lines.currentBase != null &&
                                    lines.currentBase != LineManager.DEFAULT_BASE,
                                description = "恢复默认线路",
                                onClick = viewModel::resetLines,
                            )
                            ProbeButton(
                                probing = lines.probing,
                                cooldownUntilMs = lines.probeCooldownUntilMs,
                                description = "重新测速接口线路",
                                onProbe = { scope.launch { viewModel.refreshLines() } },
                            )
                        }
                    },
                ) {
                    lines.lines.forEachIndexed { index, line ->
                        RouteListItem(
                            title = line.baseUrl,
                            selected = line.baseUrl == lines.currentBase,
                            trailing = line.rttMs?.let { "$it ms" } ?: "未测速",
                            // 没测过的不给颜色 —— 「未测速」不是"慢"
                            trailingColor = speedTierOf(line.rttMs)?.color(),
                            testing = line.baseUrl == lines.probingBase,
                            testEnabled = !lines.probing,
                            onTest = { scope.launch { viewModel.probeOne(line.baseUrl) } },
                            showDivider = index < lines.lines.lastIndex,
                            onClick = { viewModel.selectLine(line.baseUrl) },
                        )
                    }
                }
            }

            item("img") {
                SettingSection(
                    title = "图片线路",
                    modifier = Modifier.padding(top = Spacing.lg),
                    action = {
                        Row {
                            // ⚠️ 用 `pinnedImgDomain` 直接比，**不要**用
                            // `orderedImgDomains.firstOrNull()` —— 固定的域名万一不在下发的
                            // 列表里（服务端换过域名池），`sortedBy` 会保持原序，
                            // `firstOrNull()` 拿到的根本不是"当前选中的那个"。
                            ResetButton(
                                enabled = lines.pinnedImgDomain !=
                                    LineManager.DEFAULT_IMG_DOMAINS.first(),
                                description = "恢复默认域名",
                                onClick = viewModel::resetImgDomain,
                            )
                            ProbeButton(
                                probing = lines.probingImg,
                                // 图片那一组和接口**共用同一个冷却时钟** ——
                                // 从服务端看就是同一个 IP、同一套限制。
                                cooldownUntilMs = lines.probeCooldownUntilMs,
                                description = "重新测速图片域名",
                                onProbe = { scope.launch { viewModel.probeImgDomains() } },
                            )
                        }
                    },
                ) {
                    // ⚠️ 用 orderedImgDomains 而不是 imgDomains —— 前者把当前选中的排在
                    // 第一位，和 `coverUrl(cover, imgDomains)` 实际取 `first()` 的行为一致。
                    // 用原始列表的话，竖条会标错行。
                    lines.orderedImgDomains.forEachIndexed { index, domain ->
                        RouteListItem(
                            title = domain,
                            selected = index == 0,
                            trailing = lines.imgRtt[domain]?.let { "$it ms" } ?: "未测速",
                            trailingColor = speedTierOf(lines.imgRtt[domain])?.color(),
                            // 和接口线路那一组**完全同构**：同样的按钮、同样的转圈、
                            // 同样的串行语义。两组行为不一致会让人以为其中一个坏了。
                            testing = domain == lines.probingImgDomain,
                            testEnabled = !lines.probingImg,
                            onTest = { scope.launch { viewModel.probeImgDomain(domain) } },
                            showDivider = index < lines.orderedImgDomains.lastIndex,
                            onClick = { viewModel.selectImgDomain(domain) },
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
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.DOH.title,
            actions = { HelpDialogButton(DOH_HELP) },
        )

        SectionStatusText("从上到下依次尝试。系统 DNS 失败时才会用到。长按某一条可以删除。")

        SettingSection(title = "端点") {
            endpoints.forEachIndexed { index, endpoint ->
                DohRow(
                    order = index + 1,
                    value = endpoint,
                    // ⚠️ 最后一条**不给删**。`SettingsStore.dohEndpoints` 的语义是
                    // 「空 = 用内置默认」，删掉最后一条不会得到空列表，而是静默换回默认值 ——
                    // 用户以为删干净了。宁可让他删不动（长按没反应比"删了却变回来"好懂）。
                    onLongClick = if (endpoints.size > 1) {
                        { deleting = endpoint }
                    } else {
                        null
                    },
                    showDivider = index < endpoints.lastIndex,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(onClick = { adding = true }) { Text("添加端点") }
            SecondaryButton(onClick = viewModel::resetDohEndpoints) { Text("恢复默认") }
        }
    }

    if (adding) {
        AddDohDialog(
            onDismiss = { adding = false },
            onAdd = { raw ->
                viewModel.addDohEndpoint(raw)
                adding = false
            },
        )
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除这个端点？") },
            // 破坏性动作要说清**不会波及什么**：删的只是"以后不再试它"，
            // 已经解析过的地址不受影响 —— 不说的话用户会以为删了会断网。
            text = { Text("「$target」会从列表里移掉，之后不再尝试它。已经解析过的地址不受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeDohEndpoint(target)
                        deleting = null
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            },
        )
    }
}

/**
 * 端点列表里的一行：**序号 + 地址**。
 *
 * 序号不是装饰 —— 这一页的语义就是「从上到下依次尝试」，没有序号的话顺序这件事
 * 只能靠行距去猜。样式上它比地址弱一档（`labelSmall` + 次要色）。
 *
 * [onLongClick] 为 `null` 时这一行**完全不可交互**（最后一条就是）。
 * 短按什么都不做：这一行没有"点进去"的地方，给它一个假的按下反馈只会让人以为能点。
 */
@Composable
private fun DohRow(
    order: Int,
    value: String,
    onLongClick: (() -> Unit)?,
    showDivider: Boolean,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onLongClick != null) {
                        Modifier.combinedClickable(
                            onClick = {},
                            onLongClickLabel = "删除",
                            onLongClick = onLongClick,
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$order",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(ORDER_WIDTH),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.sm),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(start = Spacing.lg),
            )
        }
    }
}

/** 序号那一列的宽度。两位数以内够用；超了会自动撑开（`width` 不是 `widthIn` 的下限）。 */
private val ORDER_WIDTH = 16.dp

/**
 * 「添加端点」。输入框 + 行内提示 + 确认键按校验结果禁用 ——
 * 这一套照 `ui/common/GroupNameDialog.kt`，包括「有错时禁用确认键而不是让点了没反应」。
 *
 * ⚠️ `supportingText` 的**默认**文案要写清楚「不写协议会自动补」，
 * 否则用户敲 `doh.pub/dns-query` 之后看到列表里变成 `https://doh.pub/dns-query`，
 * 会以为是自己看错了或者被改坏了。
 */
@Composable
private fun AddDohDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    // 用同一套规范化判断"现在能不能加" —— 界面判空、VM 再判一次，
    // 但两边用的是**同一个函数**，不会出现"按钮亮着却加不进去"。
    val normalized = normalizeDohEndpoint(text)
    val blank = text.isBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加 DoH 端点") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = { Text("doh.example.com/dns-query") },
                supportingText = {
                    Text(
                        text = if (blank) {
                            "不写 https:// 会自动补上"
                        } else {
                            "会保存成：$normalized"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { normalized?.let(onAdd) },
                enabled = normalized != null,
            ) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/**
 * 分组标题右侧的测速按钮。
 *
 * 三种形态，都在**同一个 48dp 槽位**里（宽度不跳，右边的按钮不会跟着挪）：
 *
 * | 状态 | 长什么样 |
 * |---|---|
 * | 正在测 | 转圈 |
 * | 冷却中 | **剩余秒数** |
 * | 空闲 | ↻ 图标 |
 *
 * ⚠️ 测的时候**换成转圈、冷却时换成秒数，都不写「在测」「请等待」这类文字** ——
 * 状态由图形和数字说。
 *
 * ⚠️ 是 `strokeWidth` 不是靠 `size` 收线宽：`Modifier.size` 是把整个**指示器**
 * 缩到和图标同级（不给的话它会撑满 IconButton 的 48dp，变成一个细的大圈）。
 *
 * @param cooldownUntilMs 冷却截止时刻（`elapsedRealtime`）。`0` = 没有冷却 ——
 *   图片那一组传 `0`，见 `LineManager.PROBE_GAP_MILLIS` 的说明（只冷接口那一组）。
 */
@Composable
private fun ProbeButton(
    probing: Boolean,
    cooldownUntilMs: Long,
    description: String,
    onProbe: () -> Unit,
) {
    val remaining = rememberCooldownSeconds(cooldownUntilMs)

    when {
        probing -> Box(BUTTON_SLOT, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        }

        remaining > 0 -> Box(BUTTON_SLOT, contentAlignment = Alignment.Center) {
            Text(
                text = "${remaining}s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        else -> IconButton(onClick = onProbe) {
            Icon(Icons.Filled.Refresh, contentDescription = description)
        }
    }
}

/** 和 `IconButton` 的默认尺寸一致 —— 三种形态共用，按钮不会因为换形态而位移。 */
private val BUTTON_SLOT = Modifier.size(48.dp)

/**
 * 冷却剩余秒数。到点自动归零。
 *
 * ⚠️ 初值要**按当前时刻算**，不能用 `remember { mutableIntStateOf(0) }` ——
 * `LaunchedEffect` 是组合之后才跑的，那样会有一帧显示"可用"，按钮闪一下。
 */
@Composable
private fun rememberCooldownSeconds(untilMs: Long): Int {
    var remaining by remember(untilMs) {
        mutableIntStateOf(
            ((untilMs - SystemClock.elapsedRealtime()) / 1000).toInt().coerceAtLeast(0),
        )
    }
    LaunchedEffect(untilMs) {
        while (true) {
            val left = ((untilMs - SystemClock.elapsedRealtime()) / 1000).toInt()
            remaining = left.coerceAtLeast(0)
            if (left <= 0) break
            delay(500)
        }
    }
    return remaining
}

/**
 * 「恢复默认」。和 [ProbeButton] 并排放在分组标题右侧，**在它左边**。
 *
 * ⚠️ **一直显示**，已经是默认值时置灰 —— 不要改回"条件显示"。
 * 以前它是列表下面一行条件显示的文字按钮，结果「没有这个按钮」和
 * 「你已经在默认值上」两种情况长得一模一样，用户根本分不清。
 * 置灰还顺带传达了「你现在就在默认值上」这个信息。
 */
@Composable
private fun ResetButton(enabled: Boolean, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            imageVector = Icons.Outlined.RestartAlt,
            contentDescription = description,
        )
    }
}

// ---------------- 收起来的说明文字 ----------------

/**
 * 接口线路和图片线路**合并成一个说明** —— 顶栏只有一个 ⓘ，
 * 而「两者是分开管的」这件事必须留在页面上，它是两栏关系唯一的解释。
 */
private val LINES_HELP = """
接口线路走哪条，和图片从哪个域名拉，是**分开管**的，互不影响。

⚠️ 测速会**真实发出请求**（接口一轮约 7 个，图片按域名个数算），
都是从你的出口 IP 打出去的。**短时间反复测很容易撞上限速** ——
症状是返回「请求过于频繁」，那时换线路、换域名都没用，只能换网络或等一会儿。
**能正常用就别测**，这个页面是出问题时才来的。

两条限制是为了这个：

- 接口探测**每条之间隔 1.2 秒**（并发会把排队时间算进延迟，量出来的快慢不可比；
  而一条接一条连着打又太冲）。所以一轮要十几秒，**看着慢是正常的**。
- 一轮测完之后 **60 秒内不能再测**，按钮会变成倒计时。单条测速不受这个限制。

【接口线路】
点某一条可以把它固定下来。固定之后自动探测不会再改动它，
除非那一条实测不可达（那时会切回自动选择并提示你）。

标题右侧的 ↻ 逐条重测所有线路，测完按最快的那条自动择优；
每行右侧的仪表图标只测那一条，用来单独排查。测速是一条接一条发的 ——
并发会把彼此的排队时间算进去，量出来的快慢就不准了。

「不可达」= 探测时连不上。注意接口恒返回 HTTP 200、错误写在 body 的 code 里，
所以这里的「可达」指的是 TCP + 响应正常，不代表业务一定成功。

【图片线路】
图片域名是**裸域名**，实际请求会拼上原图的 subdomain
（如 qy0.ru → img5.qy0.ru），所以这里看不到完整主机名。

第一条会被全 App 的封面、页图和详情页预览使用。手动固定它之后自动排序不再改动；
不点测速就不动它。
""".trimIndent()

private val DOH_HELP = """
只有系统 DNS 解析失败时才会用到。

⚠️ 注意：wnacg.download 这类域名在 DNS 里根本不存在（NXDOMAIN），
DoH 也救不了 —— 图片能显示靠的是**把域名换成上面选的这个**，不是这里。
""".trimIndent()

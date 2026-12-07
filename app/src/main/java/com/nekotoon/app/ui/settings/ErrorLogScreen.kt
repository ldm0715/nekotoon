package com.nekotoon.app.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.nekotoon.app.data.log.ErrorLog
import com.nekotoon.app.data.log.ErrorLogEntry
import com.nekotoon.app.data.log.ErrorLogKind
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppDropdownDivider
import com.nekotoon.app.ui.common.AppDropdownMenu
import com.nekotoon.app.ui.common.AppDropdownMenuItem
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.IconButtonSurface
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.RowSubtitle
import com.nekotoon.app.ui.common.RowTitle
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsRowShell
import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.common.formatDate
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * 「错误日志」二级页。
 *
 * 一条记录一张卡，**默认只露时间与类型**，点右端那枚箭头键才铺开全文 ——
 * 20 条堆栈连着排是一屏几千行，谁也扫不动。
 *
 * 三块内容：
 * - **设备信息**：当前这台机器（机型 / 系统 / 构建）。排在最前，因为它回答的是
 *   「这是不是某一类设备才有的问题」—— 那是这类日志最主要的一个用法。
 * - **记录**：崩溃与严重错误，各带「复制 / 删除」两个常驻动作键。
 * - 顶栏右端的「更多」：复制所有日志 / 清空日志。
 *
 * ## 为什么导出是「复制到剪贴板」
 *
 * 全项目没有 `ACTION_SEND` 先例，分享一律走剪贴板。⚠️ **不要**为了导出日志去碰
 * `res/xml/file_paths.xml` —— 它的 KDoc 要求最小暴露面，为一个诊断页面把
 * FileProvider 的口子开大不划算。
 *
 * ## 空态为什么那样写
 *
 * 崩溃处理器只看得到 **JVM 层未捕获异常**：native 崩溃、被系统杀进程、ANR 都不在此列。
 * 所以空态**不能**写「没有错误」—— 用户刚闪退完进来看见那句话，只会觉得这个功能是坏的。
 */
@Composable
fun ErrorLogScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val notify = LocalNotifier.current
    val scope = rememberCoroutineScope()

    // null = 还没加载完。正文在这里一次读齐（20 条 × 几 KB），
    // 复制与展开就都是纯内存操作，不必每点一次读一次盘。
    var items by remember { mutableStateOf<List<LogItem>?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    // 提升到页面级：空态那一支要靠它决定走哪套布局（见下面那段注释）
    var deviceExpanded by remember { mutableStateOf(false) }
    // 不变量，`ErrorLog.install()` 时就算好了，这里只是取回来
    val deviceReport = remember { ErrorLog.deviceReport() }

    suspend fun reload() {
        items = viewModel.errorLogs().map { LogItem(it, viewModel.errorLogText(it)) }
        viewModel.refreshErrorLogCount()
    }

    LaunchedEffect(Unit) { reload() }

    fun copy(text: String, label: String) {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, text))
        // 提示不能省：Android 13+ 有系统浮层，minSdk 26 那几档什么都没有
        notify("已复制「$label」")
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(
            onBack = onBack,
            title = SettingsSection.ERROR_LOG.title,
            actions = {
                Box {
                    IconButtonSurface(
                        icon = Icons.Filled.MoreVert,
                        contentDescription = "更多",
                        onClick = { menuOpen = true },
                    )
                    val hasAny = !items.isNullOrEmpty()
                    AppDropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        alignEnd = true,
                    ) {
                        AppDropdownMenuItem(
                            label = "复制所有日志",
                            enabled = hasAny,
                            onClick = {
                                menuOpen = false
                                copy(
                                    items.orEmpty().joinToString("\n\n") { displayText(it.body) },
                                    "全部日志",
                                )
                            },
                        )
                        AppDropdownDivider()
                        AppDropdownMenuItem(
                            label = "清空日志",
                            enabled = hasAny,
                            destructive = true,
                            onClick = {
                                menuOpen = false
                                confirming = true
                            },
                        )
                    }
                }
            },
        )

        val current = items
        if (current == null) {
            LoadingBox(modifier = Modifier.weight(1f))
        } else if (current.isEmpty() && !deviceExpanded) {
            // 空态：设备信息收着（一行），空态占满剩余并居中。
            //
            // ⚠️ 这一支只在**设备信息也收着**时走。展开后它的内容比一屏还长，
            // 需要一个滚动容器 —— 而「固定头部 + 滚动内容」和「整屏居中」是冲突的，
            // 所以按状态分两套布局，而不是硬凑一套。
            Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
                DeviceCard(
                    report = deviceReport,
                    expanded = deviceExpanded,
                    onToggle = { deviceExpanded = !deviceExpanded },
                    onCopy = { copy(deviceReport, "设备信息") },
                )
            }
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                EmptyBox(
                    icon = Icons.Outlined.CheckCircle,
                    title = "没有记录到崩溃或严重错误",
                    // 边界要和空态同屏 —— 否则「我的闪退这里怎么没有」无解
                    description = "出现时会自动记在这里。只保留最近 20 条；" +
                        "native 崩溃、系统杀进程与 ANR 不在此列。",
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    // 左右 16dp 由页面提供，卡片自身不带
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
            ) {
                SettingsGroup {
                    DeviceCard(
                        report = deviceReport,
                        expanded = deviceExpanded,
                        onToggle = { deviceExpanded = !deviceExpanded },
                        onCopy = { copy(deviceReport, "设备信息") },
                    )
                }

                if (current.isNotEmpty()) {
                    SettingsGroup {
                        SettingsHeaderCard(
                            position = SettingsCardPosition.FIRST,
                            title = "记录",
                            subtitle = "保留最近 20 条",
                        )
                        current.forEachIndexed { index, item ->
                            LogCard(
                                item = item,
                                position = settingsCardPosition(index + 1, current.size + 1),
                                onCopy = { copy(displayText(item.body), "这条日志") },
                                onDelete = { scope.launch { viewModel.deleteErrorLog(item.entry); reload() } },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirming) {
        AppDialog(
            onDismissRequest = { confirming = false },
            title = "清空日志？",
            confirmText = "清空",
            destructive = true,
            onConfirm = {
                confirming = false
                scope.launch { viewModel.clearErrorLogs(); reload() }
            },
            dismissText = "取消",
            onDismiss = { confirming = false },
        ) {
            Text(
                text = "删掉全部 ${items?.size ?: 0} 条记录，不影响收藏、下载与其他设置。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class LogItem(val entry: ErrorLogEntry, val body: String)

/**
 * 当前设备的 DEVICE / APP INFO。可展开 —— 它默认不占版面，
 * 但「这是不是机型问题」一问出来就要能立刻看到。
 */
@Composable
private fun DeviceCard(
    report: String,
    /** 由页面持有：空态那一支要靠它决定走哪套布局。 */
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
) {
    SettingsCard(SettingsCardPosition.SINGLE) {
        SettingsRowShell(onClick = null, enabled = true) {
            Column(modifier = Modifier.weight(1f)) {
                RowTitle(title = "设备信息", enabled = true)
            }
            IconButtonSurface(
                icon = Icons.Outlined.ContentCopy,
                contentDescription = "复制设备信息",
                onClick = onCopy,
            )
            PillButton(
                text = if (expanded) "收起" else "展开",
                icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                onClick = onToggle,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = Motion.settleSize, expandFrom = Alignment.Top) +
                fadeIn(animationSpec = Motion.fade()),
            exit = shrinkVertically(animationSpec = Motion.settleSize, shrinkTowards = Alignment.Top) +
                fadeOut(animationSpec = Motion.fade()),
        ) {
            Text(
                text = report.ifBlank { "设备信息不可用。" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.md),
            )
        }
    }
}

/**
 * 一条记录。
 *
 * ⚠️ 「复制 / 删除」**常驻**（不展开也要能点）。
 * 「展开 / 收起」走 `PillButton` —— 那是这个动作在项目里的唯一形态
 * （见「开源许可」页），换成图标键就会和别处长不一样。
 */
@Composable
private fun LogCard(
    item: LogItem,
    position: SettingsCardPosition,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    SettingsCard(position) {
        SettingsRowShell(onClick = null, enabled = true) {
            Column(modifier = Modifier.weight(1f)) {
                RowTitle(title = formatAt(item.entry.at), enabled = true)
                RowSubtitle(text = kindLabel(item.entry.kind), enabled = true)
            }
            IconButtonSurface(
                icon = Icons.Outlined.ContentCopy,
                contentDescription = "复制这条日志",
                onClick = onCopy,
            )
            IconButtonSurface(
                icon = Icons.Outlined.DeleteOutline,
                contentDescription = "删除这条日志",
                onClick = onDelete,
            )
            // 展开 / 收起在项目里的唯一形态是 `PillButton`（见「开源许可」那一页）——
            // 换成图标键就会和别处长得不一样，而它们做的是同一件事。
            PillButton(
                text = if (expanded) "收起" else "展开",
                icon = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                onClick = { expanded = !expanded },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = Motion.settleSize, expandFrom = Alignment.Top) +
                fadeIn(animationSpec = Motion.fade()),
            exit = shrinkVertically(animationSpec = Motion.settleSize, shrinkTowards = Alignment.Top) +
                fadeOut(animationSpec = Motion.fade()),
        ) {
            Text(
                text = displayText(item.body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.md),
            )
        }
    }
}

private fun kindLabel(kind: ErrorLogKind): String =
    if (kind == ErrorLogKind.CRASH) "崩溃" else "严重错误"

private fun formatAt(at: Long): String = "${formatDate(at)} ${formatClock(at)}"

/**
 * 把正文里那行裸毫秒换成可读时间。
 *
 * 文件里存的是 `time: <epochMillis>` —— 落盘发生在 `data/` 层，那里够不着
 * `ui/common/DateFormat.kt`（两侧零 import），而项目禁用 `SimpleDateFormat`。
 * 所以可读的渲染只在这里做一次，**展示与复制用同一份结果**，两边不会漂。
 *
 * ⚠️ 除那一行之外**逐字不动**：堆栈是原始证据，任何美化都是在改证据。
 * 原始毫秒留在括号里，方便和 logcat 对时。
 */
internal fun displayText(raw: String, zone: ZoneId = ZoneId.systemDefault()): String {
    val at = raw.lineSequence()
        .firstOrNull { it.startsWith(TIME_PREFIX) }
        ?.removePrefix(TIME_PREFIX)
        ?.trim()
        ?.toLongOrNull()
        ?: return raw
    val readable = "${formatDate(at, zone)} ${formatClock(at, zone)}"
    return raw.lineSequence().joinToString("\n") { line ->
        if (line.startsWith(TIME_PREFIX)) "$TIME_PREFIX$readable   ($at)" else line
    }
}

private const val TIME_PREFIX = "time: "

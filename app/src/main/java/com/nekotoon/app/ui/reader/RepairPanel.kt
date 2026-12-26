package com.nekotoon.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nekotoon.app.data.api.dto.RepairTask
import com.nekotoon.app.data.repo.McolorImage
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.data.repo.RepairOptions
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppDialogShell
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.ImmersiveDialogWindow
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.common.ReaderPageImage
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

private val hairColors = listOf(
    "" to "不指定", "black" to "黑色", "brown" to "棕色", "blonde" to "金色",
    "pink" to "粉色", "red" to "红色", "silver" to "银色", "blue" to "蓝色",
)
private val skinColors = listOf("" to "不指定", "fair" to "白皙", "tanned" to "晒黑")

private val RepairTask.statusText get() = when {
    isExpired -> "已过期"
    generating -> "生成中 · $batch_done / $batch_total"
    status == 4 -> "生成失败"
    appliedVersion != null -> "已替换为 v$appliedVersion"
    else -> "待选图 · ${maxOf(ver_count, versions.size)} 张"
}

@Composable
internal fun RepairPanel(state: RepairState, controller: RepairController) {
    val history = state.showingHistory
    val dismiss: () -> Unit = {
        when {
            state.writing -> Unit
            state.fromHistory -> controller.history()
            history -> controller.checkPage()
            else -> controller.close()
        }
    }
    AppDialogShell(
        onDismissRequest = dismiss,
        maxWidth = Sizes.FilterDialogWidth,
        dismissOnBackPress = !state.writing,
        dismissOnClickOutside = !state.writing,
    ) {
        ImmersiveDialogWindow()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (history) "修复记录" else "修复第 ${state.page} 页",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            AppTextButton(
                enabled = !state.writing,
                onClick = { if (history) controller.checkPage() else controller.history() },
            ) { Text(if (history) "返回当前页" else "修复记录") }
            IconButton(onClick = controller::close, enabled = !state.writing) {
                Icon(Icons.Filled.Close, contentDescription = "关闭修复面板")
            }
        }
        key(state.target, history, state.id) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (!history) {
                    val title = state.task?.title?.takeIf { it.isNotBlank() }
                    Text(
                        listOfNotNull(state.style, title).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.loading || state.writing) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    SecondaryButton(onClick = controller::retry) { Text("重新查询") }
                }
                when {
                    history -> RepairHistory(state, controller)
                    state.task != null -> RepairResults(state, state.task, controller)
                    state.id == null && state.check != null && !state.loading -> {
                        when {
                            !state.check.can_repair -> Text(state.check.msg.ifBlank { "当前页暂不支持修复" })
                            state.cost < 0 -> Text("未获取到修复费用，暂时无法提交")
                            else -> RepairForm(state, controller)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RepairHistory(state: RepairState, controller: RepairController) {
    if (state.history.isEmpty() && !state.loading && state.error == null) Text("暂无单页修复记录")
    state.history.forEach { row ->
        Column(
            modifier = Modifier.fillMaxWidth().clip(AppShapes.Chip)
                .clickable(enabled = !state.loading) { controller.detail(row.id) }.padding(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                row.title.ifBlank { "修复任务 #${row.id}" },
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf("第 ${row.page_num} 页", row.style_label, row.statusText).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    if (state.moreHistory && !state.loading && state.error == null && state.history.isNotEmpty()) {
        AppTextButton(onClick = { controller.history(next = true) }, modifier = Modifier.fillMaxWidth()) {
            Text("加载更多")
        }
    }
}

@Composable
private fun RepairForm(state: RepairState, controller: RepairController) {
    var hair by rememberSaveable { mutableStateOf("") }
    var skin by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf<RepairState?>(null) }
    val days = state.task?.keep_days ?: state.check?.keep_days ?: 7
    val quota = state.task?.quota?.takeIf { it >= 0 }
    val cost = "消耗 ${state.cost} 页上色额度"
    Text(
        "生成 ${state.count} 张候选图，保留 $days 天。" + (quota?.let { "剩余额度 $it 页。" } ?: ""),
        style = MaterialTheme.typography.bodyMedium,
    )
    ColorChoices("主角发色", hairColors, hair, state.canCreate) { hair = it }
    ColorChoices("主角肤色", skinColors, skin, state.canCreate) { skin = it }
    PrimaryButton(onClick = { confirm = state }, enabled = state.canCreate, modifier = Modifier.fillMaxWidth()) {
        Text(if (state.writing) "提交中…" else "生成候选图 · $cost")
    }
    confirm?.let { snapshot ->
        AppDialog(
            title = "确认生成候选图",
            onDismissRequest = { confirm = null },
            confirmText = "确认生成",
            confirmEnabled = snapshot == state && state.canCreate,
            onConfirm = {
                confirm = null
                controller.generate(snapshot, RepairOptions(hair, skin))
            },
        ) {
            ImmersiveDialogWindow()
            snapshot.task?.title?.takeIf { it.isNotBlank() }?.let {
                Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text("第 ${snapshot.page} 页 · ${snapshot.style}\n本次将$cost，生成 ${snapshot.count} 张候选图。生成后可先对比，确认替换后才会更新正式图。")
        }
    }
}

@Composable
private fun ColorChoices(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    enabled: Boolean,
    onChoose: (String) -> Unit,
) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onChoose(value) },
                    label = { Text(label) },
                    enabled = enabled,
                    shape = AppShapes.Button,
                )
            }
        }
    }
}

private data class Preview(val label: String, val url: String, val version: Int)

@Composable
private fun RepairResults(state: RepairState, task: RepairTask, controller: RepairController) {
    Text(task.statusText, style = MaterialTheme.typography.titleMedium)
    if (task.isExpired) {
        Text("候选图已过期，无法替换。")
        return
    }
    if (task.status == 4) Text(task.msg.ifBlank { "本次生成失败" }, color = MaterialTheme.colorScheme.error)
    if (task.generating) LinearProgressIndicator(
        progress = { (task.batch_done.toFloat() / task.batch_total.coerceAtLeast(1)).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
    )
    val previews = buildList {
        if (task.orig_url.isNotBlank()) add(Preview("原图", task.orig_url, -1))
        if (task.current_url.isNotBlank()) add(Preview("当前上色", task.current_url, 0))
        task.versions.forEach { add(Preview("v${it.ver}", it.url, it.ver)) }
    }
    var choice by rememberSaveable(task.id) { mutableStateOf<Int?>(null) }
    var fullscreen by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<RepairState, Int>?>(null) }
    var more by rememberSaveable(task.id) { mutableStateOf(false) }
    val selected = previews.find { it.version == (choice ?: task.appliedVersion) } ?: previews.lastOrNull()
    if (selected != null) {
        val previewKey = "repair:${task.id}:${task.appliedVersion}:${selected.version}"
        var loaded by remember(previewKey, selected.url) { mutableStateOf(false) }
        PreviewImage(selected, previewKey, Modifier.fillMaxWidth().height(Sizes.ThemePreviewHeight)
            .clip(AppShapes.Card).clickable { fullscreen = true }, onLoaded = { loaded = true })
        PreviewOptions(previews, selected) { choice = it }
        val variant = task.versions.find { it.ver == selected.version }
        val hint = listOfNotNull(
            variant?.mode_label?.takeIf { it.isNotBlank() },
            task.remain_days.takeIf { it >= 0 }?.let { "剩余 $it 天" },
            "点图放大",
        ).joinToString(" · ")
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (fullscreen) {
            Dialog(
                onDismissRequest = { fullscreen = false },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
            ) {
                ImmersiveDialogWindow()
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "第 ${state.page} 页 · ${selected.label}",
                            modifier = Modifier.weight(1f).padding(start = Spacing.lg),
                        )
                        IconButton(onClick = { fullscreen = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "关闭大图")
                        }
                    }
                    ZoomableBox(
                        zoom = remember { ZoomState() },
                        onClickLeft = {}, onClickCenter = {}, onClickRight = {}, onZoomChanged = {},
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    ) {
                        PreviewImage(selected, previewKey, Modifier.fillMaxSize(), expanded = true)
                    }
                    Box(Modifier.padding(horizontal = Spacing.md)) {
                        PreviewOptions(previews, selected) { choice = it }
                    }
                }
            }
        }
        if (task.canApply(selected.version)) {
            PrimaryButton(
                onClick = { confirm = state to selected.version },
                modifier = Modifier.fillMaxWidth(),
                enabled = loaded && !state.writing && !state.loading && state.error == null,
            ) { Text("替换为 ${selected.label}") }
        }
    } else if (!task.generating) Text("暂无可用候选图")
    if (!task.generating && !task.canRegenerate && task.can_regen && task.cost_pages > 0 && task.quota in 0 until task.cost_pages) {
        Text("再生成需要 ${task.cost_pages} 页上色额度，当前剩余 ${task.quota} 页。", style = MaterialTheme.typography.bodySmall)
    }
    if (task.canRegenerate) {
        SecondaryButton(
            onClick = { more = !more },
            enabled = state.canCreate,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (more) "收起生成选项" else "再生成 ${state.count} 张") }
        if (more) RepairForm(state, controller)
    }
    confirm?.let { (snapshot, version) ->
        AppDialog(
            onDismissRequest = { confirm = null },
            title = "确认替换正式上色图",
            confirmText = "全站替换",
            destructive = true,
            confirmEnabled = state == snapshot,
            onConfirm = {
                confirm = null
                controller.apply(snapshot, version)
            },
        ) {
            ImmersiveDialogWindow()
            if (task.title.isNotBlank()) Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("第 ${snapshot.page} 页 · ${snapshot.style} · v$version\n替换后，全站读者都会看到该版本。黑白原图和其他风格将保留。")
        }
    }
}

@Composable
private fun PreviewOptions(previews: List<Preview>, selected: Preview, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        previews.forEach { preview ->
            FilterChip(
                selected = preview == selected,
                onClick = { onSelect(preview.version) },
                label = { Text(preview.label) },
                shape = AppShapes.Button,
            )
        }
    }
}

@Composable
private fun PreviewImage(
    preview: Preview,
    cacheKey: String,
    modifier: Modifier,
    expanded: Boolean = false,
    onLoaded: () -> Unit = {},
) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        key(cacheKey, preview.url) {
            var loading by remember { mutableStateOf(true) }
            ReaderPageImage(
                page = ReaderPage(0, preview.url, null, 0, 0),
                highSpeed = false,
                overrideData = McolorImage(preview.url, cacheKey, preview.version),
                contentDescription = preview.label,
                modifier = Modifier.fillMaxSize(),
                onLoaded = {
                    loading = false
                    onLoaded()
                },
                onExhausted = { _, retry ->
                    LaunchedEffect(Unit) { loading = false }
                    AppTextButton(onClick = {
                        loading = true
                        retry()
                    }) { Text("图片加载失败，点击重试", color = Color.White) }
                },
            )
            if (loading) CircularProgressIndicator()
        }
        if (!expanded) {
            Icon(Icons.Outlined.Fullscreen, "放大对比", Modifier.align(Alignment.BottomEnd).padding(Spacing.sm), tint = Color.White)
        }
    }
}

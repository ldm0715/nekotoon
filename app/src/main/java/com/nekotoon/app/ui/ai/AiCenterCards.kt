package com.nekotoon.app.ui.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.data.api.coverUrl
import com.nekotoon.app.data.api.dto.AiCenterSummaryData
import com.nekotoon.app.data.api.dto.AiCrowdRow
import com.nekotoon.app.data.api.dto.AiHallRow
import com.nekotoon.app.data.api.dto.AiHallSummaryData
import com.nekotoon.app.data.api.dto.AiMod
import com.nekotoon.app.data.api.dto.AiMyTaskRow
import com.nekotoon.app.data.api.dto.AiMyTasksCounts
import com.nekotoon.app.data.repo.crowdDefaultPages
import com.nekotoon.app.data.repo.crowdPresets
import com.nekotoon.app.data.repo.parseAiProgress
import com.nekotoon.app.data.repo.validateCrowdContrib
import com.nekotoon.app.ui.common.AiBadgePosition
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AlbumCover
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.LoadMoreRow
import com.nekotoon.app.ui.common.LocalLibraryIds
import com.nekotoon.app.ui.common.LocalWorkMode
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.RowActionButton
import com.nekotoon.app.ui.common.maskedTitle
import com.nekotoon.app.ui.common.pagesLabel
import com.nekotoon.app.ui.settings.AiQuotaProgressBar
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalSpeedColors
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer

private val NON_DIGITS = Regex("[^0-9]")

/** 维护提示轻横幅（8% 语义底 + 0.5dp 语义细描边）。 */
@Composable
internal fun AiMaintBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    val accent = LocalSpeedColors.current.medium
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(Spacing.divider, accent.copy(alpha = 0.24f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Text(
                text = message.ifBlank { "当前服务维护中，暂不可提交新任务，已完成作品可正常查看" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 我的任务单行 4 格总览卡（与任务大厅同款），点按各格快捷切换筛选，再点一次恢复全部。 */
@Composable
internal fun AiMyTasksSummaryCard(
    counts: AiMyTasksCounts?,
    activeFilter: MyTaskFilter,
    onSelectFilter: (MyTaskFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val speed = LocalSpeedColors.current
    val active = counts?.active ?: 0
    val pool = counts?.pool ?: 0
    val done = counts?.done ?: 0
    val failed = counts?.failed ?: 0

    fun toggle(target: MyTaskFilter) {
        onSelectFilter(if (activeFilter == target) MyTaskFilter.ALL else target)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            MyTaskStatCell(
                label = "进行中",
                value = active.toString(),
                accent = MaterialTheme.colorScheme.primary,
                selected = activeFilter == MyTaskFilter.ACTIVE,
                onClick = { toggle(MyTaskFilter.ACTIVE) },
                modifier = Modifier.weight(1f),
            )
            MyTaskStatCell(
                label = "众筹中",
                value = pool.toString(),
                accent = speed.medium,
                selected = activeFilter == MyTaskFilter.POOL,
                onClick = { toggle(MyTaskFilter.POOL) },
                modifier = Modifier.weight(1f),
            )
            MyTaskStatCell(
                label = "已完成",
                value = done.toString(),
                accent = speed.fast,
                selected = activeFilter == MyTaskFilter.DONE,
                onClick = { toggle(MyTaskFilter.DONE) },
                modifier = Modifier.weight(1f),
            )
            MyTaskStatCell(
                label = "失败",
                value = failed.toString(),
                accent = if (failed > 0) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                selected = activeFilter == MyTaskFilter.FAILED,
                onClick = { toggle(MyTaskFilter.FAILED) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MyTaskStatCell(
    label: String,
    value: String,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cellBg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        Color.Transparent
    }
    Column(
        modifier = modifier
            .clip(AppShapes.Chip)
            .background(cellBg)
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 任务大厅单行 4 格精简总览卡（全站累计完成移入下方工具行右侧，减少垂直堆叠）。 */
@Composable
internal fun AiHallSummaryCard(
    summary: AiHallSummaryData?,
    modifier: Modifier = Modifier,
) {
    val speed = LocalSpeedColors.current
    val running = summary?.running ?: 0
    val queued = summary?.queued ?: 0
    val doneToday = summary?.done_today ?: 0
    val poolCnt = summary?.pool_cnt ?: 0

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.sm, vertical = Spacing.md),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            HallStatCell("处理中", running.toString(), speed.fast, Modifier.weight(1f))
            HallStatCell("排队中", queued.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            HallStatCell("今日完成", doneToday.toString(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
            HallStatCell("众筹中", poolCnt.toString(), speed.medium, Modifier.weight(1f))
        }
    }
}

@Composable
private fun HallStatCell(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** 「我的任务」卡片：与封面等高，进度条贴底边；点整卡进详情，已完成时右下提供快捷「阅读」。 */
@Composable
internal fun AiMyTaskCard(
    row: AiMyTaskRow,
    imgDomains: List<String>,
    onOpenDetail: () -> Unit,
    onOpenReader: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workMode = LocalWorkMode.current
    val ids = LocalLibraryIds.current
    val speed = LocalSpeedColors.current
    val isDone = row.tab_key == "done"
    val badgeColor = when (row.tab_key) {
        "done" -> speed.fast
        "pool" -> speed.medium
        "failed" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val activeProgress = if (row.tab_key == "active" || row.state == "running") {
        parseAiProgress(row.hint) ?: parseAiProgress(row.state_text)
    } else {
        null
    }
    val cardProgress = when {
        row.state == "pool" && row.pool_need > 0 ->
            (row.pool_got.toFloat() / row.pool_need.toFloat()).coerceIn(0f, 1f)
        else -> activeProgress?.fraction
    }
    val cardProgressColor = if (row.state == "pool") speed.medium else speed.fast

    AiRowCardShell(
        aid = row.aid,
        cover = row.cover,
        cateName = row.cate_name,
        imgDomains = imgDomains,
        favorite = row.aid in ids.favorites,
        cached = row.aid in ids.cached,
        queued = row.aid in ids.queued,
        progress = cardProgress,
        progressColor = cardProgressColor,
        onClick = onOpenDetail,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = maskedTitle(row.name, row.aid, workMode),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (row.state_text.isNotBlank()) {
                    StatusDotLabel(text = row.state_text, color = badgeColor)
                }
                if (row.prio == 1) {
                    StatusDotLabel(text = "优先", color = speed.medium)
                }
                if (row.my_pages > 0) {
                    StatusDotLabel(text = "已投 ${row.my_pages} 页", color = speed.fast)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            val meta = when {
                row.state == "pool" && row.pool_need > 0 -> "${row.pool_got}/${row.pool_need} 页"
                activeProgress != null -> activeProgress.compactText
                else -> buildString {
                    pagesLabel(row.pages, isSeries = false)?.let { append(it) }
                    if (row.time_str.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(row.time_str)
                    }
                }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isDone) {
                RowActionButton(
                    text = "阅读",
                    onClick = onOpenReader,
                    primary = true,
                )
            }
        }
    }
}

/** 任务大厅「排队中」卡片：点卡片进详情，底栏左侧元信息、右侧单颗紧凑「提醒 / 已提醒」。 */
@Composable
internal fun AiHallQueueCard(
    row: AiHallRow,
    imgDomains: List<String>,
    watchBusy: Boolean,
    onOpenDetail: () -> Unit,
    onWatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workMode = LocalWorkMode.current
    val ids = LocalLibraryIds.current
    val speed = LocalSpeedColors.current
    val running = row.status == 1
    val statusText = if (running) "处理中" else if (row.rank > 0) "第 ${row.rank} 位" else "排队中"
    val statusColor = if (running) speed.fast else MaterialTheme.colorScheme.primary
    val taskProgress = parseAiProgress(row.progress)

    AiRowCardShell(
        aid = row.aid,
        cover = row.cover,
        cateName = row.cate_name,
        imgDomains = imgDomains,
        favorite = row.aid in ids.favorites,
        cached = row.aid in ids.cached,
        queued = row.aid in ids.queued,
        progress = taskProgress?.fraction,
        progressColor = statusColor,
        onClick = onOpenDetail,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = maskedTitle(row.name, row.aid, workMode),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                StatusDotLabel(text = statusText, color = statusColor)
                if (row.prio == 1) {
                    StatusDotLabel(text = "优先", color = speed.medium)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            val meta = when {
                taskProgress != null -> taskProgress.compactText
                row.progress.isNotBlank() -> row.progress
                row.eta_min > 0 -> "预计约 ${row.eta_min} 分钟"
                else -> pagesLabel(row.pages, isSeries = false).orEmpty().ifBlank { "等待调度" }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (row.watching) {
                WatchedStatusPill()
            } else {
                RowActionButton(
                    text = if (watchBusy) "订阅中" else "提醒",
                    onClick = onWatch,
                    enabled = !watchBusy,
                    primary = true,
                    icon = Icons.Outlined.NotificationsActive,
                )
            }
        }
    }
}

/** 「已提醒」状态胶囊：淡主色底 + 主色勾选，与「提醒」实心主按钮等高，明确区分已生效与禁用置灰。 */
@Composable
private fun WatchedStatusPill() {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = AppShapes.Button,
        color = accent.copy(alpha = 0.14f),
        contentColor = accent,
    ) {
        Row(
            modifier = Modifier
                .height(Sizes.ButtonRow)
                .padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(Sizes.IconInline),
            )
            Text(
                text = "已提醒",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/** 任务大厅「最近完成」网格裸海报卡（对齐 `AlbumCard` 规范）。 */
@Composable
internal fun AiHallDoneCard(
    row: AiHallRow,
    mod: AiMod,
    imgDomains: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workMode = LocalWorkMode.current
    val ids = LocalLibraryIds.current
    val coverShape = AppShapes.Card
    val hasMtr = mod == AiMod.MTR || row.has_mtr
    val hasMcolor = mod == AiMod.MCOLOR || row.has_mcolor

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(coverShape)
            .clickable(onClick = onClick),
    ) {
        AlbumCover(
            coverUrl = coverUrl(row.cover, imgDomains),
            albumId = row.aid,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(Sizes.CoverAspect)
                .clip(coverShape),
            favorite = row.aid in ids.favorites,
            cached = row.aid in ids.cached,
            queued = row.aid in ids.queued,
            badgeSize = Sizes.BadgeGrid,
            topStart = pagesLabel(row.pages, isSeries = false),
            topEnd = row.cate_name.takeIf { it.isNotBlank() },
            hasMtr = hasMtr,
            hasMcolor = hasMcolor,
            aiPosition = AiBadgePosition.BOTTOM_START,
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            text = maskedTitle(row.name, row.aid, workMode),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (row.done_time.isNotBlank()) {
            Text(
                text = row.done_time,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 众筹卡片：与封面等高，进度条贴底边，点整卡进详情，右下仅留单颗「参与众筹」。 */
@Composable
internal fun AiCrowdCard(
    row: AiCrowdRow,
    imgDomains: List<String>,
    maintActive: Boolean,
    onOpenDetail: () -> Unit,
    onContribute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val workMode = LocalWorkMode.current
    val ids = LocalLibraryIds.current
    val speed = LocalSpeedColors.current
    val progress = if (row.need > 0) {
        (row.got.toFloat() / row.need.toFloat()).coerceIn(0f, 1f)
    } else {
        (row.pct / 100f).coerceIn(0f, 1f)
    }

    AiRowCardShell(
        aid = row.aid,
        cover = row.cover,
        cateName = row.cate_name,
        imgDomains = imgDomains,
        favorite = row.aid in ids.favorites,
        cached = row.aid in ids.cached,
        queued = row.aid in ids.queued,
        progress = progress.takeIf { row.need > 0 },
        progressColor = MaterialTheme.colorScheme.primary,
        onClick = onOpenDetail,
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(
                text = maskedTitle(row.name, row.aid, workMode),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                if (row.left_need > 0) {
                    StatusDotLabel(text = "还差 ${row.left_need} 页", color = MaterialTheme.colorScheme.primary)
                }
                if (row.prio == 1) {
                    StatusDotLabel(text = "优先", color = speed.medium)
                }
                if (row.mine > 0) {
                    StatusDotLabel(text = "已投 ${row.mine} 页", color = speed.fast)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            val meta = buildString {
                if (row.need > 0) append("${row.got}/${row.need} 页")
                if (row.days_left > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("剩 ${row.days_left} 天")
                }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            RowActionButton(
                text = if (maintActive) "维护中" else "参与众筹",
                onClick = onContribute,
                enabled = !maintActive,
                primary = !maintActive,
            )
        }
    }
}

/** 顶栏点击额度图标弹出的 AI 翻译与 AI 上色完整额度详情弹窗。 */
@Composable
internal fun AiQuotaDialog(
    summary: AiCenterSummaryData?,
    loading: Boolean,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mtr = summary?.mtr_quota
    val color = summary?.color_quota
    val mtrMaint = (summary?.mtr_maint?.maint ?: 0) != 0
    val colorMaint = (summary?.color_maint?.maint ?: 0) != 0

    val mtrValue = when {
        loading && summary == null -> "读取中…"
        mtr?.quota != null && mtr.limit != null && mtr.limit > 0 -> "${mtr.quota} / ${mtr.limit} 页"
        mtr?.quota != null -> "${mtr.quota} 页"
        else -> "—"
    }
    val mtrProgress = if (mtr?.quota != null && mtr.limit != null && mtr.limit > 0) {
        (mtr.quota.toFloat() / mtr.limit).coerceIn(0f, 1f)
    } else {
        null
    }
    val mtrSub = when {
        mtrMaint -> "维护中"
        mtr != null -> buildString {
            if ((mtr.vip ?: 0) > 0) append("月卡优先")
            val refill = mtr.refill ?: 0
            if (refill > 0) {
                if (isNotEmpty()) append(" · ")
                append("每日恢复 $refill 页")
            }
        }.ifBlank { null }
        else -> null
    }

    val colorValue = when {
        loading && summary == null -> "读取中…"
        color != null -> {
            val total = color.total ?: ((color.free ?: 0) + (color.paid ?: 0))
            val paid = color.paid ?: 0
            val daily = color.daily_gift ?: 2
            if (paid == 0 && daily > 0) "$total / $daily 页" else "$total 页"
        }
        else -> "—"
    }
    val colorProgress = color?.let { c ->
        val free = (c.free ?: 0).coerceAtLeast(0)
        val paid = (c.paid ?: 0).coerceAtLeast(0)
        val total = (c.total ?: (free + paid)).coerceAtLeast(0)
        val daily = (c.daily_gift ?: 2).coerceAtLeast(1)
        val cap = (daily + paid).coerceAtLeast(total).coerceAtLeast(1)
        (total.toFloat() / cap).coerceIn(0f, 1f)
    }
    val colorSub = when {
        colorMaint -> "维护中"
        color != null -> buildString {
            val free = color.free ?: 0
            val paid = color.paid ?: 0
            append("免费 $free · 兑换 $paid")
            if (paid > 0) {
                val daysLeft = color.paid_days_left ?: 0
                val expireDate = color.paid_expire_date.orEmpty()
                when {
                    daysLeft > 0 -> append(" · 剩 $daysLeft 天")
                    expireDate.isNotBlank() -> append(" · 至 $expireDate")
                }
            }
        }
        else -> null
    }

    AppDialog(
        onDismissRequest = onDismiss,
        title = "AI 额度",
        confirmText = "关闭",
        onConfirm = onDismiss,
        dismissText = if (loading) "刷新中…" else "刷新",
        dismissEnabled = !loading,
        onDismiss = onRefresh,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            QuotaDetailBlock(
                icon = AiTranslateIcon,
                title = "AI 翻译",
                valueText = mtrValue,
                progress = mtrProgress,
                subtitle = mtrSub,
            )
            QuotaDetailBlock(
                icon = AiColorIcon,
                title = "AI 上色",
                valueText = colorValue,
                progress = colorProgress,
                subtitle = colorSub,
            )
        }
    }
}

@Composable
private fun QuotaDetailBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    valueText: String,
    progress: Float?,
    subtitle: String?,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Sizes.IconRow),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        AiQuotaProgressBar(progress = progress)
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 众筹投入额度确认弹窗（25% / 50% / 最大可投快捷档位 + 页数输入 + 校验确认）。 */
@Composable
internal fun AiCrowdContribDialog(
    mod: AiMod,
    row: AiCrowdRow,
    availQuota: Int,
    busy: Boolean,
    onConfirm: (pages: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val workMode = LocalWorkMode.current
    val presets = remember(row.left_need, availQuota) {
        crowdPresets(row.left_need, availQuota)
    }
    var input by remember(row.aid, row.left_need, availQuota) {
        mutableStateOf(crowdDefaultPages(row.left_need, availQuota).toString())
    }
    val parsed = input.toIntOrNull() ?: 0
    val validationError = validateCrowdContrib(parsed, row.left_need, availQuota)
    val canSubmit = !busy && validationError == null

    AppDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = if (mod == AiMod.MTR) "确认参与众筹翻译" else "确认参与众筹上色",
        confirmText = if (busy) "投入中…" else "确认投入",
        confirmEnabled = canSubmit,
        onConfirm = { if (canSubmit) onConfirm(parsed) },
        dismissText = "取消",
        dismissEnabled = !busy,
        onDismiss = { if (!busy) onDismiss() },
        dismissOnBackPress = !busy,
        dismissOnClickOutside = !busy,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = maskedTitle(row.name, row.aid, workMode),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "还差 ${row.left_need} 页集满 · 当前可用 $availQuota 页",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                PillButton(
                    text = "25%",
                    onClick = { input = presets.quarter.toString() },
                    enabled = !busy,
                    height = Sizes.ChipSmall,
                )
                PillButton(
                    text = "50%",
                    onClick = { input = presets.half.toString() },
                    enabled = !busy,
                    height = Sizes.ChipSmall,
                )
                PillButton(
                    text = "最大可投",
                    onClick = { input = presets.maxCan.toString() },
                    enabled = !busy,
                    height = Sizes.ChipSmall,
                )
            }

            OutlinedTextField(
                value = input,
                onValueChange = { raw -> input = raw.replace(NON_DIGITS, "") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !busy,
                shape = AppShapes.Chip,
                label = { Text("投入页数") },
                suffix = { Text("页") },
                isError = validationError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )

            Text(
                text = validationError ?: "将从当前可用额度中扣除 $parsed 页，提交后不可撤销。",
                style = MaterialTheme.typography.bodySmall,
                color = if (validationError != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

/** 列表底部的加载更多 / 失败重试 / 已到底提示（统一走全局 M3 Expressive `LoadMoreRow`）。 */
@Composable
internal fun AiListFooter(
    loadingMore: Boolean,
    error: String?,
    hasMore: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (error != null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.md),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                PillButton(text = "重试", onClick = onRetry, height = Sizes.ChipSmall)
            }
        }
    } else {
        LoadMoreRow(
            loading = loadingMore,
            hasMore = hasMore,
            modifier = modifier.fillMaxWidth(),
        )
    }
}

// ---------- 内部共享零件 ----------

/** 与 `AlbumRow` / `DownloadRow` 同形的列表行壳：等高封面 + 上下舒展留白 + 底边横铺进度条。 */
@Composable
private fun AiRowCardShell(
    aid: Long,
    cover: String,
    cateName: String,
    imgDomains: List<String>,
    favorite: Boolean,
    cached: Boolean,
    queued: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    progressColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) {
    val shape = AppShapes.Card
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        Box {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                AlbumCover(
                    coverUrl = coverUrl(cover, imgDomains),
                    albumId = aid,
                    iconSize = Sizes.IconRow,
                    favorite = favorite,
                    cached = cached,
                    queued = queued,
                    badgeSize = Sizes.BadgeList,
                    topEnd = cateName.takeIf { it.isNotBlank() },
                    modifier = Modifier
                        .width(Sizes.ThumbRowTall)
                        .aspectRatio(Sizes.CoverAspect),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = Sizes.ThumbRowHeight)
                        .padding(top = Spacing.md, end = Spacing.md, bottom = Spacing.md),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    content()
                }
            }

            if (progress != null) {
                AiQuotaProgressBar(
                    progress = progress,
                    color = progressColor,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = Sizes.ThumbRowTall),
                )
            }
        }
    }
}

@Composable
private fun StatusDotLabel(
    text: String,
    color: Color,
) {
    Box(
        modifier = Modifier
            .clip(AppShapes.Chip)
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = Spacing.sm, vertical = Spacing.hairline),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
        )
    }
}

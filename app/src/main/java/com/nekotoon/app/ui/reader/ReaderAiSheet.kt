package com.nekotoon.app.ui.reader

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import com.nekotoon.app.data.prefs.MtrBg
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.prefs.MtrFont
import com.nekotoon.app.data.prefs.MtrLang
import com.nekotoon.app.data.repo.AiRepo
import com.nekotoon.app.data.repo.FontLoadState
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.ImmersiveDialogWindow
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.SecondaryButton
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.common.aiColorStyleLabel
import com.nekotoon.app.ui.common.disabledAware
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class AiSheetTab(val label: String, val icon: ImageVector) {
    TRANSLATE("AI 翻译", AiTranslateIcon),
    COLOR("AI 上色", AiColorIcon),
}

private val MTR_ON_OPTIONS = listOf(
    SegmentOption("显示", true),
    SegmentOption("隐藏(看原文)", false),
)

private val MTR_LANG_OPTIONS = MtrLang.entries.map { SegmentOption(it.label, it) }
private val MTR_FONT_OPTIONS = MtrFont.entries.map { SegmentOption(it.label, it) }
private val MTR_BG_OPTIONS = MtrBg.entries.map { SegmentOption(it.label, it) }

/**
 * 阅读器 AI 翻译 / AI 上色设置弹层。
 *
 * 与 [ReaderSettingsSheet] 共用同一套面板语言：透明遮罩（方便边看漫画边切原图/上色与译文样式）、
 * 顶部分段切段、`animateContentSize(Motion.settleSize)` 平滑过渡高度差、`GroupScroll` 兜底超屏。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderAiSheet(
    aiState: ReaderAiState,
    activeTab: AiSheetTab,
    onTabChange: (AiSheetTab) -> Unit,
    onMtrOnChange: (Boolean) -> Unit,
    onMtrLangChange: (MtrLang) -> Unit,
    onMtrFontChange: (MtrFont) -> Unit,
    onMtrBgChange: (MtrBg) -> Unit,
    onMtrScaleDown: () -> Unit,
    onMtrScaleReset: () -> Unit,
    onMtrScaleUp: () -> Unit,
    onRetryFont: () -> Unit,
    onRequestMtr: () -> Unit,
    onMcolorOnChange: (Boolean) -> Unit,
    onMcolorStyleChange: (String) -> Unit,
    onRequestMcolor: () -> Unit,
    onExchangeMcolor: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val effectiveTab = when {
        aiState.hasMtr && aiState.hasMcolor -> activeTab
        aiState.hasMtr -> AiSheetTab.TRANSLATE
        else -> AiSheetTab.COLOR
    }
    var pendingExchangeDays by remember { mutableStateOf<Int?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        scrimColor = Color.Transparent,
    ) {
        ImmersiveDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .navigationBarsPadding()
                .animateContentSize(Motion.settleSize),
        ) {
            if (aiState.hasMtr && aiState.hasMcolor) {
                CapsuleSegmentedButton(
                    options = AiSheetTab.entries.map { SegmentOption(it.label, it, icon = it.icon) },
                    selectedValue = effectiveTab,
                    onOptionSelected = onTabChange,
                    modifier = Modifier.padding(vertical = Spacing.sm),
                )
            } else {
                Text(
                    text = effectiveTab.label,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = Spacing.sm),
                )
            }

            GroupScroll {
                when (effectiveTab) {
                    AiSheetTab.TRANSLATE -> MtrSection(
                        mtr = aiState.mtr,
                        loggedIn = aiState.loggedIn,
                        onToggleOn = onMtrOnChange,
                        onLangChange = onMtrLangChange,
                        onFontChange = onMtrFontChange,
                        onBgChange = onMtrBgChange,
                        onScaleDown = onMtrScaleDown,
                        onScaleReset = onMtrScaleReset,
                        onScaleUp = onMtrScaleUp,
                        onRetryFont = onRetryFont,
                        onRequest = onRequestMtr,
                    )
                    AiSheetTab.COLOR -> McolorSection(
                        mcolor = aiState.mcolor,
                        loggedIn = aiState.loggedIn,
                        onToggleOn = onMcolorOnChange,
                        onStyleChange = onMcolorStyleChange,
                        onRequest = onRequestMcolor,
                        onAskExchange = { days -> pendingExchangeDays = days },
                    )
                }
            }
        }
    }

    pendingExchangeDays?.let { days ->
        val rate = aiState.mcolor.vipDayRate
        val gain = days * rate
        AlertDialog(
            onDismissRequest = { pendingExchangeDays = null },
            title = { Text("确认兑换上色额度") },
            text = {
                Text(
                    "将消耗 $days 天翻译月卡时长，兑换 $gain 页 AI 上色额度" +
                        "（有效期 ${aiState.mcolor.exchangeValidDays} 天）。兑换后不可撤销。",
                )
            },
            confirmButton = {
                PrimaryButton(
                    onClick = {
                        pendingExchangeDays = null
                        onExchangeMcolor(days)
                    },
                ) { Text("确认兑换") }
            },
            dismissButton = {
                AppTextButton(onClick = { pendingExchangeDays = null }) { Text("取消") }
            },
        )
    }
}

// ---------- AI 翻译段 ----------

@Composable
private fun MtrSection(
    mtr: MtrUiState,
    loggedIn: Boolean,
    onToggleOn: (Boolean) -> Unit,
    onLangChange: (MtrLang) -> Unit,
    onFontChange: (MtrFont) -> Unit,
    onBgChange: (MtrBg) -> Unit,
    onScaleDown: () -> Unit,
    onScaleReset: () -> Unit,
    onScaleUp: () -> Unit,
    onRetryFont: () -> Unit,
    onRequest: () -> Unit,
) {
    val (title, subtitle, buttonLabel) = mtrStatusText(mtr, loggedIn)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        StatusBlock(
            title = title,
            subtitle = subtitle,
            errorText = mtr.actionError,
            buttonLabel = buttonLabel,
            busy = mtr.busy,
            onAction = onRequest,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        AiSegmentedRow(
            label = "译文",
            options = MTR_ON_OPTIONS,
            selected = mtr.config.on,
            enabled = mtr.state == "done" || mtr.isReady,
            onSelect = onToggleOn,
        )
        AiSegmentedRow(
            label = "语言",
            options = MTR_LANG_OPTIONS,
            selected = mtr.config.lang,
            onSelect = onLangChange,
        )
        AiSegmentedRow(
            label = "字体",
            options = MTR_FONT_OPTIONS,
            selected = mtr.config.font,
            onSelect = onFontChange,
        )

        val fontKey = mtr.config.fontKey()
        if (fontKey.isNotEmpty() && mtr.fontState != FontLoadState.READY && mtr.fontState != FontLoadState.IDLE) {
            val sizeHint = AiRepo.FONT_SIZE_HINT[fontKey].orEmpty()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                when (mtr.fontState) {
                    FontLoadState.LOADING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(Sizes.IconInline),
                            strokeWidth = Spacing.hairline,
                        )
                        Text(
                            text = if (sizeHint.isNotEmpty()) "字体下载中（$sizeHint）…" else "字体下载中…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FontLoadState.FAILED -> {
                        Text(
                            text = "字体下载失败，当前暂用系统字体",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(text = "重试", onClick = onRetryFont, height = Sizes.ChipSmall)
                    }
                    else -> Unit
                }
            }
        }

        AiSegmentedRow(
            label = "底色",
            options = MTR_BG_OPTIONS,
            selected = mtr.config.bg,
            onSelect = onBgChange,
        )

        ScaleRow(
            scale = mtr.config.scale,
            onDown = onScaleDown,
            onReset = onScaleReset,
            onUp = onScaleUp,
        )

        val footer = buildString {
            append("机器翻译，可能有误。")
            if (mtr.limit != null && mtr.limit > 0) {
                if (mtr.quota != null) append("剩余 ${mtr.quota} / ${mtr.limit} 页")
                else append("额度上限 ${mtr.limit} 页")
                if (mtr.refill > 0) append("，每天恢复 ${mtr.refill} 页")
                append("；")
            }
            append("已翻好的作品不限次数阅读。")
        }
        Text(
            text = footer,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.xs),
        )
    }
}

// ---------- AI 上色段 ----------

@Composable
private fun McolorSection(
    mcolor: McolorUiState,
    loggedIn: Boolean,
    onToggleOn: (Boolean) -> Unit,
    onStyleChange: (String) -> Unit,
    onRequest: () -> Unit,
    onAskExchange: (Int) -> Unit,
) {
    val (title, subtitle, buttonLabel) = mcolorStatusText(mcolor, loggedIn)

    val displayOptions = remember(mcolor.state, mcolor.donePages, mcolor.pages) {
        val colorLabel = if (mcolor.donePages > 0 && mcolor.state != "done") {
            val total = max(mcolor.pages, mcolor.donePages)
            "AI 上色 (${mcolor.donePages}/$total)"
        } else {
            "AI 上色"
        }
        listOf(
            SegmentOption("原图", false),
            SegmentOption(colorLabel, true),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        StatusBlock(
            title = title,
            subtitle = subtitle,
            errorText = mcolor.actionError,
            buttonLabel = buttonLabel,
            busy = mcolor.busy,
            onAction = onRequest,
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        AiSegmentedRow(
            label = "显示",
            options = displayOptions,
            selected = mcolor.config.on,
            enabled = mcolor.hasColoredData,
            onSelect = onToggleOn,
        )

        if (mcolor.styles.size > 1) {
            val styleOptions = remember(mcolor.styles) {
                mcolor.styles.map { opt ->
                    val label = opt.name.ifBlank { aiColorStyleLabel(opt.key) }
                    SegmentOption(label, opt.key)
                }
            }
            AiSegmentedRow(
                label = "档位",
                options = styleOptions,
                selected = mcolor.style.ifBlank { "default" },
                enabled = !mcolor.busy,
                onSelect = onStyleChange,
            )
        }

        if (mcolor.state != "loading" && mcolor.state != "unavailable") {
            McolorQuotaBox(
                mcolor = mcolor,
                onAskExchange = onAskExchange,
            )
        }

        Text(
            text = "采用 GPU 云端模型逐页上色，支持与 AI 翻译叠加层同时开启。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun McolorQuotaBox(
    mcolor: McolorUiState,
    onAskExchange: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = AppShapes.Card,
            )
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "可用额度：${mcolor.total} 页",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "今日免费 ${mcolor.free} + 兑换 ${mcolor.paid}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Text(
            text = "每日免费 ${mcolor.dailyGift} 页仅限当日有效（次日 00:00 清零不累积）；原彩 / 纯字页保留原图不退额。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (mcolor.paid > 0) {
            val expireHint = when {
                mcolor.paidExpireDate.isNotBlank() && mcolor.paidDaysLeft > 0 ->
                    "兑换额度有效期至 ${mcolor.paidExpireDate}（剩余 ${mcolor.paidDaysLeft} 天）"
                mcolor.paidExpireDate.isNotBlank() ->
                    "兑换额度有效期至 ${mcolor.paidExpireDate}"
                mcolor.paidExpire == 0L ->
                    "当前额外额度为特殊补偿（永久有效）"
                else -> ""
            }
            if (expireHint.isNotEmpty()) {
                Text(
                    text = expireHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (mcolor.maint == 0 && mcolor.vipDays >= 1) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = Spacing.xs),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Text(
                text = "翻译月卡剩余 ${mcolor.vipDays} 天 · 1 天换 ${mcolor.vipDayRate} 额度（${mcolor.exchangeValidDays} 天有效）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.padding(top = Spacing.xs),
            ) {
                SecondaryButton(
                    onClick = { onAskExchange(1) },
                    enabled = !mcolor.exchanging,
                ) { Text("换 1 天 (+${mcolor.vipDayRate})") }
                if (mcolor.vipDays >= 3) {
                    SecondaryButton(
                        onClick = { onAskExchange(3) },
                        enabled = !mcolor.exchanging,
                    ) { Text("换 3 天 (+${mcolor.vipDayRate * 3})") }
                }
            }
        }
    }
}

// ---------- 共用行件 ----------

@Composable
private fun StatusBlock(
    title: String,
    subtitle: String,
    errorText: String,
    buttonLabel: String?,
    busy: Boolean,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (errorText.isNotBlank()) {
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (buttonLabel != null) {
            PrimaryButton(
                onClick = onAction,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Spacing.xs),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(Sizes.IconInline),
                        strokeWidth = Spacing.hairline,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.size(Spacing.sm))
                }
                Text(buttonLabel)
            }
        }
    }
}

@Composable
private fun <T> AiSegmentedRow(
    label: String,
    options: List<SegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            color = disabledAware(MaterialTheme.colorScheme.onSurface, enabled),
        )
        CapsuleSegmentedButton(
            options = options,
            selectedValue = selected,
            onOptionSelected = onSelect,
            enabled = enabled,
            fillWidth = false,
            modifier = Modifier.padding(start = Spacing.sm),
        )
    }
}

@Composable
private fun ScaleRow(
    scale: Float,
    onDown: () -> Unit,
    onReset: () -> Unit,
    onUp: () -> Unit,
) {
    val pct = (scale * 100f).roundToInt()
    val resetLabel = if (pct == 100) "默认" else "$pct%"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "字级",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(
                text = "A−",
                onClick = onDown,
                enabled = scale > MtrConfig.MIN_SCALE + 0.01f,
            )
            PillButton(
                text = resetLabel,
                onClick = onReset,
                enabled = pct != 100,
            )
            PillButton(
                text = "A+",
                onClick = onUp,
                enabled = scale < MtrConfig.MAX_SCALE - 0.01f,
            )
        }
    }
}

// ---------- 状态文案（对齐官方 MtrPanel） ----------

private data class AiStatusDisplay(
    val title: String,
    val subtitle: String,
    val actionLabel: String? = null,
)

private fun mtrStatusText(mtr: MtrUiState, loggedIn: Boolean): AiStatusDisplay = when (mtr.state) {
    "loading" -> AiStatusDisplay("读取中…", "")
    "done" -> AiStatusDisplay(
        title = "已翻译",
        subtitle = "译文可随时开关，点下方选项调整",
    )
    "running" -> AiStatusDisplay(
        title = if (mtr.progress.isNotBlank()) "正在翻译（${mtr.progress}）" else "正在翻译中…",
        subtitle = if (mtr.eta > 0) "预计约 ${max(1, (mtr.eta + 59) / 60)} 分钟完成" else "完成后自动显示译文",
    )
    "queued" -> AiStatusDisplay(
        title = if (mtr.ahead > 0) "排队中，前面还有 ${mtr.ahead} 本" else "排队中",
        subtitle = if (mtr.eta > 0) "预计约 ${max(1, (mtr.eta + 59) / 60)} 分钟" else "请稍候，完成后自动加载",
    )
    "pool" -> {
        val can = if (mtr.maint == 0 && mtr.quota != null) {
            min(mtr.quota, max(0, mtr.need - mtr.got))
        } else {
            0
        }
        AiStatusDisplay(
            title = "凑额度中 ${mtr.got} / ${mtr.need} 页",
            subtitle = if (mtr.days > 0) "${mtr.days} 天内凑满即自动翻译" else "凑满即开始翻译",
            actionLabel = if (can > 0) "贡献 $can 页" else null,
        )
    }
    "none", "failed" -> {
        val heading = if (mtr.state == "failed") "上次翻译失败" else "这本还没有 AI 翻译"
        when {
            mtr.maint != 0 -> AiStatusDisplay(heading, mtr.msg.ifBlank { "AI 翻译维护中，暂停提交新任务" })
            mtr.needPool -> AiStatusDisplay(
                title = heading,
                subtitle = mtr.msg.ifBlank { "额度不足，可发起凑额度共同完成" },
                actionLabel = "发起凑额度",
            )
            else -> AiStatusDisplay(
                title = heading,
                subtitle = mtr.msg.ifBlank {
                    if (mtr.pages > 0) "将消耗 ${mtr.pages} 页翻译额度，完成后全站可看" else "提交后自动排队翻译"
                },
                actionLabel = if (mtr.state == "failed") "重新翻译" else "开始翻译",
            )
        }
    }
    else -> {
        val hint = when {
            mtr.msg.isNotBlank() -> mtr.msg
            !loggedIn -> "需要登录官方账号才能使用（请前往 设置 → 账号 登录）"
            else -> "这本暂不提供 AI 翻译"
        }
        AiStatusDisplay("暂不可用", hint)
    }
}

private fun mcolorStatusText(c: McolorUiState, loggedIn: Boolean): AiStatusDisplay = when (c.state) {
    "loading" -> AiStatusDisplay("读取中…", "")
    "maint" -> AiStatusDisplay(
        title = "AI 上色维护中",
        subtitle = c.maintMsg.ifBlank { c.msg.ifBlank { "暂停提交新任务与额度兑换；已完成作品照常可看" } },
    )
    "done" -> when {
        c.coloredPages == 0 && c.skipPages > 0 -> AiStatusDisplay(
            title = "无需上色（全书为原彩或纯字页）",
            subtitle = "已自动保留全部原始页面",
        )
        c.skipPages > 0 -> {
            val total = max(c.pages, c.coloredPages + c.skipPages)
            AiStatusDisplay(
                title = "上色已完成（实色 ${c.coloredPages} / $total 页）",
                subtitle = "其中 ${c.skipPages} 页原彩 / 纯字页已保留原图，可随时切换",
            )
        }
        else -> {
            val total = max(c.pages, c.donePages)
            AiStatusDisplay(
                title = if (total > 0) "上色已完成（共 $total 页）" else "上色已完成",
                subtitle = "已开放全站免费浏览，可随时切换原图 / 上色",
            )
        }
    }
    "running" -> {
        val total = max(c.pages, c.donePages)
        AiStatusDisplay(
            title = "正在上色：第 ${c.donePages} / $total 页",
            subtitle = "已完成页面可先切换「AI 上色」抢先观看",
        )
    }
    "queued" -> {
        val title = buildString {
            append("排队中")
            if (c.ahead > 0) append("，前面还有 ${c.ahead} 本")
            if (c.prio > 0) append(" · 付费优先")
        }
        val subtitle = if (c.eta > 0) {
            "预估约 ${max(1, (c.eta + 59) / 60)} 分钟，完成逐页开放查看"
        } else {
            "完成逐页开放查看"
        }
        AiStatusDisplay(title, subtitle)
    }
    "pool" -> {
        val can = if (c.maint == 0) min(c.total, max(0, c.need - c.got)) else 0
        val sub = when {
            can > 0 -> "${c.poolDays} 天内凑满即自动上色"
            c.newAccountWait > 0 -> "新注册账号次日登录才开始每日领取 ${c.dailyGift} 页免费额度"
            else -> "当前暂无可用额度"
        }
        AiStatusDisplay(
            title = "凑额度中 ${c.got} / ${c.need} 页",
            subtitle = sub,
            actionLabel = if (can > 0) "贡献 $can 页" else null,
        )
    }
    "none", "failed" -> {
        val heading = if (c.state == "failed") "上次上色失败" else "这本还没有 AI 上色"
        val need = c.effectiveNeedPages
        when {
            c.maint != 0 -> AiStatusDisplay(heading, c.maintMsg.ifBlank { "AI 上色维护中" })
            c.total >= need && need > 0 -> AiStatusDisplay(
                title = heading,
                subtitle = "需预扣 $need 额度（原彩 / 纯字页自动保留原图不退额）",
                actionLabel = if (c.state == "failed") "重试上色" else "开始上色",
            )
            c.total == 0 -> {
                val sub = if (c.newAccountWait > 0) {
                    "新注册账号次日登录才开始每日领取 ${c.dailyGift} 页免费额度（开通 AI 翻译月卡立享）"
                } else {
                    "需要 $need 额度，目前余额 0 页（每日 00:00 重置 ${c.dailyGift} 页，亦可用翻译月卡兑换）"
                }
                AiStatusDisplay(heading, sub)
            }
            else -> AiStatusDisplay(
                title = heading,
                subtitle = "需要 $need 页，当前可用 ${c.total} 页；可先投入发起众筹上色（${c.poolDays} 天内凑满即处理）",
                actionLabel = "发起众筹上色",
            )
        }
    }
    else -> {
        val hint = when {
            c.msg.isNotBlank() -> c.msg
            !loggedIn -> "需要登录官方账号才能使用（请前往 设置 → 账号 登录）"
            else -> "这本暂不提供 AI 上色"
        }
        AiStatusDisplay("暂不可用", hint)
    }
}

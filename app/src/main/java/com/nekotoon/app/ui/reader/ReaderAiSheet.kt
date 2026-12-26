package com.nekotoon.app.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import com.nekotoon.app.data.prefs.MtrBg
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.prefs.MtrFont
import com.nekotoon.app.data.prefs.MtrLang
import com.nekotoon.app.data.repo.AiRepo
import com.nekotoon.app.data.repo.FontLoadState
import com.nekotoon.app.data.repo.parseAiProgress
import com.nekotoon.app.ui.common.AiColorIcon
import com.nekotoon.app.ui.common.AiTranslateIcon
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.AppSwitch
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.ImmersiveDialogWindow
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.common.PrimaryButton
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.settings.AiQuotaProgressBar
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalSpeedColors
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class AiSheetTab(val label: String, val icon: ImageVector) {
    TRANSLATE("AI 翻译", AiTranslateIcon),
    COLOR("AI 上色", AiColorIcon),
}

private val MTR_LANG_OPTIONS = MtrLang.entries.map { SegmentOption(it.label, it) }
private val MTR_FONT_OPTIONS = MtrFont.entries.map { SegmentOption(it.label, it) }
private val MTR_BG_OPTIONS = MtrBg.entries.map { SegmentOption(it.label, it) }

/**
 * 阅读器 AI 翻译 / AI 上色设置弹层。
 *
 * 和阅读设置共用 [ReaderPanel]，平板从右侧滑入，手机从底部展开。
 * 账号额度汇总展示在设置 → 账号页，这里只保留与当前阅读直接相关的状态与样式控制。
 */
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
    onRequestMcolor: (McolorUiState) -> Unit,
    onRetryMcolor: () -> Unit,
    onOfflineColor: (String, Boolean) -> Unit,
    onCancelOfflineColor: () -> Unit,
    onOpenAiCenter: ((mod: String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val effectiveTab = when {
        aiState.hasMtr && aiState.hasMcolor -> activeTab
        aiState.hasMtr -> AiSheetTab.TRANSLATE
        else -> AiSheetTab.COLOR
    }
    var pendingConfirm by remember { mutableStateOf<AiActionConfirm?>(null) }
    var requestedCenter by remember { mutableStateOf<String?>(null) }
    ReaderPanel(
        closeLabel = "关闭 AI 面板",
        onDismiss = {
            onDismiss()
            requestedCenter?.let { onOpenAiCenter?.invoke(it) }
        },
        header = {
            if (aiState.hasMtr && aiState.hasMcolor) {
                CapsuleSegmentedButton(
                    options = AiSheetTab.entries.map { SegmentOption(it.label, it, icon = it.icon) },
                    selectedValue = effectiveTab,
                    onOptionSelected = onTabChange,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Text(
                    text = effectiveTab.label,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
            }
        },
        action = if (onOpenAiCenter == null) null else { close ->
            PillButton(
                text = "AI 中心",
                icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                height = Sizes.ChipSmall,
                onClick = {
                    requestedCenter = if (effectiveTab == AiSheetTab.COLOR) "mcolor" else "mtr"
                    close()
                },
            )
        },
    ) {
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
                onRequest = {
                    pendingConfirm = buildMtrConfirm(aiState.mtr, onRequestMtr)
                },
            )
            AiSheetTab.COLOR -> McolorSection(
                mcolor = aiState.mcolor,
                loggedIn = aiState.loggedIn,
                onToggleOn = onMcolorOnChange,
                onStyleChange = onMcolorStyleChange,
                onRequest = {
                    pendingConfirm = buildMcolorConfirm(aiState.mcolor) { onRequestMcolor(aiState.mcolor) }
                },
                onRetry = onRetryMcolor,
                onCancelOffline = onCancelOfflineColor,
                onOffline = { remove ->
                    val c = aiState.mcolor
                    pendingConfirm = AiActionConfirm(
                        title = if (remove) "移除离线上色图" else "保存离线上色图",
                        message = if (remove) {
                            "仅移除本机「${c.styleLabel()}」的上色图片，保留原图、译文和其他风格。"
                        } else {
                            "将「${c.styleLabel()}」的 ${c.pagesMap.size} 张上色图保存到应用私有空间。保存期间请留在阅读器。"
                        },
                        confirmText = if (remove) "移除" else "保存",
                        onConfirm = { onOfflineColor(c.style, remove) },
                    )
                },
            )
        }
    }

    pendingConfirm?.let { confirm ->
        AppDialog(
            onDismissRequest = { pendingConfirm = null },
            title = confirm.title,
            confirmText = confirm.confirmText,
            onConfirm = {
                pendingConfirm = null
                confirm.onConfirm()
            },
            dismissText = "取消",
            onDismiss = { pendingConfirm = null },
        ) {
            ImmersiveDialogWindow()
            Text(
                text = confirm.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class AiActionConfirm(
    val title: String,
    val message: String,
    val confirmText: String,
    val onConfirm: () -> Unit,
)

private fun buildMtrConfirm(mtr: MtrUiState, onConfirm: () -> Unit): AiActionConfirm {
    val quota = mtr.quota
    return when {
        mtr.state == "pool" -> {
            val can = if (quota != null) min(quota, max(0, mtr.need - mtr.got)) else 0
            val msg = buildString {
                if (can > 0) append("将投入 $can 页翻译额度参与本书众筹")
                else append("将投入当前可用翻译额度参与本书众筹")
                if (mtr.need > 0) append("（当前 ${mtr.got} / ${mtr.need} 页")
                if (quota != null) {
                    append(if (mtr.need > 0) "，可用 $quota 页）" else "（可用 $quota 页）")
                } else if (mtr.need > 0) {
                    append("）")
                }
                append("，提交后不可撤销。")
            }
            AiActionConfirm(
                title = "确认参与众筹翻译",
                message = msg,
                confirmText = "确认投入",
                onConfirm = onConfirm,
            )
        }
        mtr.needPool -> {
            val msg = buildString {
                if (mtr.pages > 0) append("本书共 ${mtr.pages} 页，")
                if (quota != null) append("当前可用翻译额度 $quota 页，")
                append("将投入当前可用额度发起众筹，凑满后自动开始翻译，提交后不可撤销。")
            }
            AiActionConfirm(
                title = "确认发起众筹翻译",
                message = msg,
                confirmText = "发起众筹",
                onConfirm = onConfirm,
            )
        }
        else -> {
            val isRetry = mtr.state == "failed"
            val msg = buildString {
                if (mtr.pages > 0) append("预计消耗 ${mtr.pages} 页翻译额度")
                else append("将消耗对应页数翻译额度")
                if (quota != null) append("（当前可用 $quota 页）")
                append("，提交后进入排队队列，不可撤销。")
            }
            AiActionConfirm(
                title = if (isRetry) "确认重新翻译" else "确认开始 AI 翻译",
                message = msg,
                confirmText = if (isRetry) "重新翻译" else "开始翻译",
                onConfirm = onConfirm,
            )
        }
    }
}

private fun buildMcolorConfirm(c: McolorUiState, onConfirm: () -> Unit): AiActionConfirm {
    val need = c.effectiveNeedPages
    val styleName = c.styleLabel()
    return when {
        c.state == "pool" -> {
            val can = min(c.total, max(0, c.need - c.got))
            val msg = buildString {
                append("「$styleName」")
                if (can > 0) append("将投入 $can 页上色额度参与本书众筹")
                else append("将投入当前可用上色额度参与本书众筹")
                if (c.need > 0) append("（当前 ${c.got} / ${c.need} 页，可用 ${c.total} 页）")
                else append("（可用 ${c.total} 页）")
                append("，提交后不可撤销。")
            }
            AiActionConfirm(
                title = "确认参与众筹上色",
                message = msg,
                confirmText = "确认投入",
                onConfirm = onConfirm,
            )
        }
        c.needPool -> {
            val msg = buildString {
                if (need > 0) append("本书需要 $need 页上色额度，")
                append("当前可用 ${c.total} 页，将先投入可用额度发起众筹")
                if (c.poolDays > 0) append("（${c.poolDays} 天内凑满自动处理）")
                append("，档位：$styleName，提交后不可撤销。")
            }
            AiActionConfirm(
                title = "确认发起众筹上色",
                message = msg,
                confirmText = "发起众筹",
                onConfirm = onConfirm,
            )
        }
        else -> {
            val isRetry = c.state == "failed"
            val msg = buildString {
                if (need > 0) append("预计预扣 $need 页上色额度")
                else append("将预扣对应页数上色额度")
                append("（当前可用 ${c.total} 页，档位：$styleName，原彩或纯字页保留原图不退额），提交后不可撤销。")
            }
            AiActionConfirm(
                title = if (isRetry) "确认重试 AI 上色" else "确认开始 AI 上色",
                message = msg,
                confirmText = if (isRetry) "重试上色" else "开始上色",
                onConfirm = onConfirm,
            )
        }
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
    val status = mtrStatusDisplay(mtr, loggedIn)
    val canToggle = mtr.state == "done" || mtr.isReady

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.xs, bottom = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        StatusCard(
            display = status,
            errorText = mtr.actionError,
            busy = mtr.busy,
            onAction = onRequest,
            trailing = if (canToggle) {
                {
                    AppSwitch(
                        checked = mtr.config.on,
                        onCheckedChange = onToggleOn,
                    )
                }
            } else {
                null
            },
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = Spacing.sm),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        SegmentedRow(
            label = "语言",
            options = MTR_LANG_OPTIONS,
            selected = mtr.config.lang,
            onSelect = onLangChange,
        )
        SegmentedRow(
            label = "字体",
            options = MTR_FONT_OPTIONS,
            selected = mtr.config.font,
            onSelect = onFontChange,
        )

        val fontKey = mtr.config.fontKey()
        if (fontKey.isNotEmpty() && mtr.fontState != FontLoadState.READY && mtr.fontState != FontLoadState.IDLE) {
            FontStatusRow(
                fontState = mtr.fontState,
                sizeHint = AiRepo.FONT_SIZE_HINT[fontKey].orEmpty(),
                onRetry = onRetryFont,
            )
        }

        SegmentedRow(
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
    }
}

@Composable
private fun FontStatusRow(
    fontState: FontLoadState,
    sizeHint: String,
    onRetry: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        when (fontState) {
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
                PillButton(text = "重试", onClick = onRetry, height = Sizes.ChipSmall)
            }
            else -> Unit
        }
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
    onRetry: () -> Unit,
    onOffline: (Boolean) -> Unit,
    onCancelOffline: () -> Unit,
) {
    val status = when {
        mcolor.restricted -> AiStatusDisplay("此作品已有其他上色风格", EXTRA_STYLE_HINT, StatusTone.NEUTRAL)
        mcolor.resultFailed && mcolor.pagesMap.isEmpty() && mcolor.offlinePages.isEmpty() ->
            AiStatusDisplay("暂时无法查看${mcolor.styleLabel()}", mcolor.msg, StatusTone.ERROR)
        mcolor.resultLoading && mcolor.pagesMap.isEmpty() && mcolor.offlinePages.isEmpty() ->
            AiStatusDisplay("正在加载${mcolor.styleLabel()}上色图", "", StatusTone.WORKING)
        else -> mcolorStatusDisplay(mcolor, loggedIn)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.xs, bottom = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        StatusCard(
            display = status,
            errorText = mcolor.actionError,
            busy = mcolor.busy || mcolor.exchanging,
            onAction = onRequest,
            trailing = if (mcolor.hasColoredData) {
                {
                    AppSwitch(
                        checked = mcolor.config.on,
                        onCheckedChange = onToggleOn,
                    )
                }
            } else {
                null
            },
        )

        if (mcolor.resultFailed) {
            AppTextButton(onClick = onRetry, enabled = !mcolor.busy) { Text("重新读取上色结果") }
        }
        if (mcolor.styles.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = Spacing.sm), color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = if (mcolor.styles.size == 1) "上色风格 · ${mcolor.styleLabel()}" else "上色风格",
                style = MaterialTheme.typography.titleSmall,
            )
            if (mcolor.styles.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                mcolor.styles.forEach { option ->
                    val key = option.key
                    val task = mcolor.styleStates[key]
                    val suffix = when {
                        key in mcolor.offlineStyles -> "已离线"
                        key in mcolor.completedStyles -> "已完成"
                        task?.state == "running" -> task.progress.ifBlank { "上色中" }
                        task?.state == "queued" -> "排队中"
                        task?.state == "pool" -> "众筹中"
                        task?.state == "failed" -> "失败"
                        else -> ""
                    }
                    FilterChip(
                        selected = key == mcolor.style,
                        enabled = !mcolor.busy,
                        onClick = { onStyleChange(key) },
                        label = { Text(listOf(mcolor.styleLabel(key), suffix).filter { it.isNotBlank() }.joinToString(" · ")) },
                        shape = AppShapes.Button,
                    )
                }
            }
        }
        when {
            mcolor.offlineBusy -> Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(mcolor.offlineProgress, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                AppTextButton(onClick = onCancelOffline) { Text("取消") }
            }
            mcolor.style in mcolor.offlineStyles -> AppTextButton(onClick = { onOffline(true) }) {
                Text("移除「${mcolor.styleLabel()}」离线上色图")
            }
            mcolor.state == "done" && mcolor.pagesMap.isNotEmpty() -> {
                if (mcolor.originalsSaved) {
                    AppTextButton(
                        onClick = { onOffline(false) },
                        enabled = mcolor.originalKeys.isNotEmpty() && mcolor.originalKeys.none { it.isBlank() },
                    ) { Text("离线保存「${mcolor.styleLabel()}」") }
                } else {
                    Text("下载完整原图后可离线保存上色风格", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// ---------- 共用零件 ----------

private enum class StatusTone { READY, WORKING, NEUTRAL, ERROR }

private data class AiStatusDisplay(
    val title: String,
    val subtitle: String,
    val tone: StatusTone,
    val actionLabel: String? = null,
    val progress: Float? = null,
)

@Composable
private fun StatusCard(
    display: AiStatusDisplay,
    errorText: String,
    busy: Boolean,
    onAction: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val speedColors = LocalSpeedColors.current
    val (icon, iconTint) = when (display.tone) {
        StatusTone.READY -> Icons.Outlined.CheckCircle to speedColors.fast
        StatusTone.WORKING -> Icons.Outlined.HourglassEmpty to speedColors.medium
        StatusTone.ERROR -> Icons.Outlined.ErrorOutline to MaterialTheme.colorScheme.error
        StatusTone.NEUTRAL -> if (display.actionLabel?.contains("贡献") == true) {
            Icons.Outlined.Groups to MaterialTheme.colorScheme.primary
        } else {
            Icons.Outlined.Info to MaterialTheme.colorScheme.onSurfaceVariant
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (display.tone == StatusTone.WORKING) {
                    Box(
                        modifier = Modifier.size(Sizes.IconRow),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(Sizes.IconInline),
                            strokeWidth = Spacing.hairline,
                            color = iconTint,
                        )
                    }
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(Sizes.IconRow),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.hairline),
                ) {
                    Text(
                        text = display.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (display.subtitle.isNotBlank()) {
                        Text(
                            text = display.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (trailing != null) {
                    trailing()
                }
            }

            if (display.progress != null) {
                AiQuotaProgressBar(
                    progress = display.progress,
                    color = iconTint,
                )
            }

            if (errorText.isNotBlank()) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (display.actionLabel != null) {
                PrimaryButton(
                    onClick = onAction,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(Sizes.IconInline),
                            strokeWidth = Spacing.hairline,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.size(Spacing.sm))
                    }
                    Text(display.actionLabel)
                }
            }
        }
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
    val resetLabel = if (pct == 100) "100%" else "$pct%"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "字号",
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

// ---------- 状态文案 ----------

private fun mtrStatusDisplay(mtr: MtrUiState, loggedIn: Boolean): AiStatusDisplay = when (mtr.state) {
    "loading" -> AiStatusDisplay("读取状态中…", "", StatusTone.WORKING)
    "done" -> AiStatusDisplay(
        title = if (mtr.config.on) "译文已开启" else "译文已隐藏",
        subtitle = "机器翻译仅供参考，可随时开关",
        tone = StatusTone.READY,
    )
    "running" -> AiStatusDisplay(
        title = if (mtr.progress.isNotBlank()) "正在翻译（${mtr.progress}）" else "正在翻译中…",
        subtitle = if (mtr.eta > 0) "预计约 ${max(1, (mtr.eta + 59) / 60)} 分钟完成" else "完成后自动显示译文",
        tone = StatusTone.WORKING,
        progress = parseAiProgress(mtr.progress)?.fraction,
    )
    "queued" -> AiStatusDisplay(
        title = if (mtr.ahead > 0) "排队中 · 前面 ${mtr.ahead} 本" else "排队中",
        subtitle = if (mtr.eta > 0) "预计约 ${max(1, (mtr.eta + 59) / 60)} 分钟" else "请稍候，完成后自动加载",
        tone = StatusTone.WORKING,
    )
    "pool" -> {
        val can = if (mtr.maint == 0 && mtr.quota != null) {
            min(mtr.quota, max(0, mtr.need - mtr.got))
        } else {
            0
        }
        AiStatusDisplay(
            title = "众筹中 · ${mtr.got} / ${mtr.need} 页",
            subtitle = if (mtr.days > 0) "${mtr.days} 天内凑满自动翻译" else "凑满即开始翻译",
            tone = StatusTone.NEUTRAL,
            actionLabel = if (can > 0) "贡献 $can 页" else null,
            progress = if (mtr.need > 0) (mtr.got.toFloat() / mtr.need).coerceIn(0f, 1f) else null,
        )
    }
    "none", "failed" -> {
        val isFailed = mtr.state == "failed"
        val heading = if (isFailed) "上次翻译失败" else "尚未生成 AI 翻译"
        val tone = if (isFailed) StatusTone.ERROR else StatusTone.NEUTRAL
        when {
            mtr.maint != 0 -> AiStatusDisplay(heading, mtr.msg.ifBlank { "AI 翻译维护中，暂停提交新任务" }, StatusTone.NEUTRAL)
            mtr.needPool -> AiStatusDisplay(
                title = heading,
                subtitle = mtr.msg.ifBlank { "当前额度不足，可发起众筹共同完成" },
                tone = tone,
                actionLabel = "发起众筹",
            )
            else -> AiStatusDisplay(
                title = heading,
                subtitle = mtr.msg.ifBlank {
                    if (mtr.pages > 0) "预计消耗 ${mtr.pages} 页翻译额度" else "提交后自动排队翻译"
                },
                tone = tone,
                actionLabel = if (isFailed) "重新翻译" else "开始翻译",
            )
        }
    }
    else -> {
        val hint = when {
            mtr.msg.isNotBlank() -> mtr.msg
            !loggedIn -> "请前往 设置 → 账号 登录官方账号"
            else -> "当前作品暂不提供 AI 翻译"
        }
        AiStatusDisplay("暂不可用", hint, StatusTone.NEUTRAL)
    }
}

private fun mcolorStatusDisplay(c: McolorUiState, loggedIn: Boolean): AiStatusDisplay = when (c.state) {
    "loading" -> AiStatusDisplay("读取状态中…", "", StatusTone.WORKING)
    "maint" -> AiStatusDisplay(
        title = "AI 上色维护中",
        subtitle = c.maintMsg.ifBlank { c.msg.ifBlank { "暂停提交新任务，已完成作品照常可看" } },
        tone = StatusTone.NEUTRAL,
    )
    "done" -> when {
        c.coloredPages == 0 && c.skipPages > 0 -> AiStatusDisplay(
            title = "无需上色",
            subtitle = "全书为原彩或纯字页，已保留原图",
            tone = StatusTone.READY,
        )
        c.skipPages > 0 -> {
            val total = max(c.pages, c.coloredPages + c.skipPages)
            AiStatusDisplay(
                title = if (c.config.on) "已开启上色（${c.coloredPages}/$total 页）" else "上色已完成（${c.coloredPages}/$total 页）",
                subtitle = "${c.skipPages} 页原彩或纯字页保留原图",
                tone = StatusTone.READY,
            )
        }
        else -> {
            val total = max(c.pages, c.donePages)
            AiStatusDisplay(
                title = if (c.config.on) "已开启上色" else "上色已完成",
                subtitle = if (total > 0) "共 $total 页，可随时切换原图" else "可随时切换原图",
                tone = StatusTone.READY,
            )
        }
    }
    "running" -> {
        val total = max(c.pages, c.donePages)
        AiStatusDisplay(
            title = "正在上色 · ${c.donePages} / $total 页",
            subtitle = if (c.hasColoredData) "已完成页面可先开启抢先观看" else "逐页生成中，完成后自动更新",
            tone = StatusTone.WORKING,
            progress = if (total > 0) (c.donePages.toFloat() / total).coerceIn(0f, 1f) else null,
        )
    }
    "queued" -> {
        val title = buildString {
            append("排队中")
            if (c.ahead > 0) append(" · 前面 ${c.ahead} 本")
            if (c.prio > 0) append(" · 优先")
        }
        val subtitle = if (c.eta > 0) {
            "预估约 ${max(1, (c.eta + 59) / 60)} 分钟，完成后逐页开放"
        } else {
            "完成后逐页开放查看"
        }
        AiStatusDisplay(title, subtitle, StatusTone.WORKING)
    }
    "pool" -> {
        val can = if (c.maint == 0) min(c.total, max(0, c.need - c.got)) else 0
        val sub = when {
            can > 0 -> "${c.poolDays} 天内凑满自动上色"
            c.newAccountWait > 0 -> "新注册账号次日起可领取每日免费额度"
            else -> "当前暂无可用额度，可在 设置 → 账号 查看"
        }
        AiStatusDisplay(
            title = "众筹中 · ${c.got} / ${c.need} 页",
            subtitle = sub,
            tone = StatusTone.NEUTRAL,
            actionLabel = if (can > 0) "贡献 $can 页" else null,
            progress = if (c.need > 0) (c.got.toFloat() / c.need).coerceIn(0f, 1f) else null,
        )
    }
    "none", "failed" -> {
        val isFailed = c.state == "failed"
        val heading = if (isFailed) "上次上色失败" else "尚未生成 AI 上色"
        val tone = if (isFailed) StatusTone.ERROR else StatusTone.NEUTRAL
        val need = c.effectiveNeedPages
        when {
            c.maint != 0 -> AiStatusDisplay(heading, c.maintMsg.ifBlank { "AI 上色维护中" }, StatusTone.NEUTRAL)
            c.total >= need && need > 0 -> AiStatusDisplay(
                title = heading,
                subtitle = "预计预扣 $need 页上色额度",
                tone = tone,
                actionLabel = if (isFailed) "重试上色" else "开始上色",
            )
            c.total == 0 -> {
                val sub = if (c.newAccountWait > 0) {
                    "新注册账号次日起每日获赠 ${c.dailyGift} 页免费额度"
                } else {
                    "需要 $need 页额度，可在 设置 → 账号 查看或兑换"
                }
                AiStatusDisplay(heading, sub, tone)
            }
            else -> AiStatusDisplay(
                title = heading,
                subtitle = "需要 $need 页，当前可用 ${c.total} 页，可发起众筹",
                tone = tone,
                actionLabel = "发起众筹上色",
            )
        }
    }
    else -> {
        val hint = when {
            c.msg.isNotBlank() -> c.msg
            !loggedIn -> "请前往 设置 → 账号 登录官方账号"
            else -> "当前作品暂不提供 AI 上色"
        }
        AiStatusDisplay("暂不可用", hint, StatusTone.NEUTRAL)
    }
}

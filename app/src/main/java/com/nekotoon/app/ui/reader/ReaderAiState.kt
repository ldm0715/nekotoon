package com.nekotoon.app.ui.reader

import android.graphics.Typeface
import com.nekotoon.app.data.api.dto.McolorStyleOption
import com.nekotoon.app.data.api.dto.McolorStatusData
import com.nekotoon.app.data.api.dto.MtrPageData
import com.nekotoon.app.data.api.dto.MtrResultData
import com.nekotoon.app.data.prefs.McolorConfig
import com.nekotoon.app.data.prefs.MtrConfig
import com.nekotoon.app.data.repo.FontLoadState
import com.nekotoon.app.data.repo.McolorImage
import com.nekotoon.app.data.repo.ReaderPage
import com.nekotoon.app.data.repo.aiPageKey
import java.io.File

/** AI 翻译阅读器状态。 */
data class MtrUiState(
    val state: String = "loading",
    val maint: Int = 0,
    val ahead: Int = 0,
    val eta: Int = 0,
    val progress: String = "",
    val msg: String = "",
    val need: Int = 0,
    val got: Int = 0,
    val days: Int = 0,
    val mine: Int = 0,
    val quota: Int? = null,
    val limit: Int? = null,
    val refill: Int = 0,
    val pages: Int = 0,
    val vip: Int = 0,
    val vipUntil: Long = 0L,
    val busy: Boolean = false,
    val actionError: String = "",
    val config: MtrConfig = MtrConfig(),
    val result: MtrResultData? = null,
    val byPath: Map<String, MtrPageData> = emptyMap(),
    val fontState: FontLoadState = FontLoadState.IDLE,
    val typeface: Typeface? = null,
) {
    val isReady: Boolean get() = byPath.isNotEmpty() || (result?.pages?.isNotEmpty() == true)
    val isWorking: Boolean get() = state == "queued" || state == "running"
    val needPool: Boolean get() = state == "pool" || (quota != null && pages > 0 && quota < pages)
}

data class RepairedPage(val url: String, val taskId: Long, val version: Int)

/** AI 上色阅读器状态。 */
data class McolorUiState(
    val state: String = "loading",
    val donePages: Int = 0,
    val coloredPages: Int = 0,
    val skipPages: Int = 0,
    val pages: Int = 0,
    val needPages: Int = 0,
    val ahead: Int = 0,
    val eta: Int = 0,
    val prio: Int = 0,
    val progress: String = "",
    val msg: String = "",
    val maint: Int = 0,
    val maintMsg: String = "",
    val need: Int = 0,
    val got: Int = 0,
    val days: Int = 0,
    val mine: Int = 0,
    val hasPaid: Int = 0,
    val style: String = "default",
    val styles: List<McolorStyleOption> = emptyList(),
    val resultVer: Int = 0,
    val styleStates: Map<String, McolorStatusData> = emptyMap(),
    val completedStyles: Set<String> = emptySet(),
    val isPaidUser: Boolean = false,
    val hasOtherStyle: Boolean = false,
    val canRequest: Boolean = true,
    val resultLoading: Boolean = false,
    val resultFailed: Boolean = false,
    val offlineStyles: Set<String> = emptySet(),
    val offlinePages: Map<Int, File> = emptyMap(),
    val repairedPages: Map<String, Map<Int, RepairedPage>> = emptyMap(),
    val originalKeys: List<String> = emptyList(),
    val originalsSaved: Boolean = false,
    val offlineBusy: Boolean = false,
    val offlineProgress: String = "",
    // 额度字段（默认值对齐官方 applyQuota）
    val free: Int = 0,
    val paid: Int = 0,
    val total: Int = 0,
    val eligible: Int = 0,
    val newAccountWait: Int = 0,
    val dailyGift: Int = 2,
    val vipActive: Int = 0,
    val vipDays: Int = 0,
    val vipUntil: Long = 0L,
    val vipDayRate: Int = 10,
    val paidExpire: Long = 0L,
    val paidExpireDate: String = "",
    val paidDaysLeft: Int = 0,
    val exchangeValidDays: Int = 7,
    val poolDays: Int = 3,
    val busy: Boolean = false,
    val exchanging: Boolean = false,
    val actionError: String = "",
    val config: McolorConfig = McolorConfig(),
    /** 归一化 `pageKey` → 已补全绝对地址的上色图 URL。 */
    val pagesMap: Map<String, String> = emptyMap(),
) {
    val hasColoredData: Boolean get() = coloredPages > 0 || pagesMap.isNotEmpty() ||
        offlinePages.isNotEmpty() || !repairedPages[style].isNullOrEmpty()
    private val requestableState: Boolean get() = state == "none" || state == "failed" || state == "pool"
    val restricted: Boolean get() = hasOtherStyle && !canRequest && requestableState
    val canSubmit: Boolean get() = !busy && !exchanging && !restricted && maint == 0 && requestableState

    internal fun matchesConfirmation(confirmed: McolorUiState): Boolean =
        canSubmit && confirmed.canSubmit && style == confirmed.style && state == confirmed.state &&
            effectiveNeedPages == confirmed.effectiveNeedPages && total == confirmed.total &&
            need == confirmed.need && got == confirmed.got

    val hasActiveTask: Boolean get() = isWorking || styleStates.values.any { it.state == "running" || it.state == "queued" }
    val effectiveNeedPages: Int get() = if (needPages > 0) needPages else pages
    val needPool: Boolean get() = state == "pool" || total < effectiveNeedPages
    val isWorking: Boolean get() = state == "queued" || state == "running"
}

/** 阅读器内 AI 翻译与 AI 上色的聚合状态，单独作为一条 `StateFlow` 避免牵连无关重组。 */
data class ReaderAiState(
    val hasMtr: Boolean = false,
    val hasMcolor: Boolean = false,
    val loggedIn: Boolean = false,
    val mtr: MtrUiState = MtrUiState(),
    val mcolor: McolorUiState = McolorUiState(),
) {
    val visible: Boolean get() = hasMtr || hasMcolor
    val mtrActive: Boolean get() = hasMtr && mtr.isReady && mtr.config.on
    val colorActive: Boolean get() = hasMcolor && mcolor.hasColoredData && mcolor.config.on
    val anyWorking: Boolean get() = (hasMtr && mtr.isWorking) || (hasMcolor && mcolor.hasActiveTask)
    val anyReadyInactive: Boolean
        get() = !anyWorking && (
            (hasMtr && mtr.state == "done" && !mtr.config.on) ||
                (hasMcolor && mcolor.hasColoredData && !mcolor.config.on)
            )

    /** 查某一页的译文数据（先按归一化路径，离线/路径不匹配时若总页数一致则按页序号兜底）。 */
    fun mtrPageFor(page: ReaderPage, totalPages: Int): MtrPageData? {
        if (!mtrActive) return null
        val key = page.pageKey.ifBlank { aiPageKey(page.url) }
        if (key.isNotEmpty()) {
            mtr.byPath[key]?.let { return it }
        }
        val list = mtr.result?.pages ?: return null
        return if (totalPages == list.size) list.getOrNull(page.index) else null
    }

    fun colorUrlFor(page: ReaderPage): String? {
        if (!colorActive) return null
        val key = page.pageKey.ifBlank { aiPageKey(page.url) }.ifBlank { mcolor.originalKeys.getOrNull(page.index).orEmpty() }
        return mcolor.pagesMap[key]?.takeIf { it.isNotBlank() }
    }

    fun colorDataFor(page: ReaderPage): Any? {
        if (!colorActive) return null
        mcolor.repairedPages[mcolor.style]?.get(page.index)?.let {
            return McolorImage(it.url, "repair:${it.taskId}:${mcolor.style}", it.version)
        }
        return mcolor.offlinePages[page.index] ?: colorUrlFor(page)?.let { McolorImage(it, mcolor.style, mcolor.resultVer) }
    }
}

/** 丢弃登录前的任务和额度信息，保留阅读设置与已加载的译文。 */
internal fun ReaderAiState.refreshingAfterLogin(supportMtr: Boolean, supportMcolor: Boolean) = copy(
    mtr = if (supportMtr) {
        MtrUiState(
            state = if (mtr.isReady) "done" else "loading",
            config = mtr.config,
            result = mtr.result,
            byPath = mtr.byPath,
            fontState = mtr.fontState,
            typeface = mtr.typeface,
        )
    } else mtr,
    mcolor = if (supportMcolor) {
        McolorUiState(
            config = mcolor.config,
            style = mcolor.style,
            originalsSaved = mcolor.originalsSaved,
            originalKeys = mcolor.originalKeys,
            offlineBusy = mcolor.offlineBusy,
            offlineProgress = mcolor.offlineProgress,
        )
    } else mcolor,
)

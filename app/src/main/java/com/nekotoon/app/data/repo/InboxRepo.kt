package com.nekotoon.app.data.repo

import android.os.SystemClock
import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.SixinMessageDto
import com.nekotoon.app.data.api.dto.SixinThreadDto
import com.nekotoon.app.data.api.unwrap
import com.nekotoon.app.data.net.LineManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val MENTIONED_AID_PATTERN = Regex(
    """(?:#|aid\s*[=:\-]\s*|photos-index-aid-|/manga/|/reader/|編號\s*[:：]?\s*|编号\s*[:：]?\s*)(\d{4,10})\b""",
    RegexOption.IGNORE_CASE,
)

/** 仅保留系统通知会话（官方以 `partner_uid == 0` 判定系统通知）。 */
fun filterSystemThreads(threads: List<SixinThreadDto>): List<SixinThreadDto> =
    threads.filter { it.partner_uid == 0L && it.repid > 0L }

/** 计算系统通知未读总数。 */
fun systemUnreadTotal(threads: List<SixinThreadDto>): Int =
    filterSystemThreads(threads).sumOf { it.unread.coerceAtLeast(0) }

/** 从系统通知正文中提取作品编号（用于快捷跳转详情页），按出现顺序去重。 */
fun extractMentionedAids(content: String): List<Long> {
    if (content.isBlank()) return emptyList()
    val seen = LinkedHashSet<Long>()
    MENTIONED_AID_PATTERN.findAll(content).forEach { match ->
        match.groupValues[1].toLongOrNull()?.takeIf { it > 0L }?.let(seen::add)
    }
    return seen.toList()
}

/**
 * 系统通知（只读收件箱）仓库：只处理 `partner_uid == 0` 的系统通知与未读计数。
 * 内存保存 `unreadCount` 供首页、AI 中心与设置页三处共享订阅。
 */
class InboxRepo(
    private val service: WnacgService,
    private val lines: LineManager,
    private val accountRepo: AccountRepo,
) {
    private val _unreadCount = MutableStateFlow(0)
    val unreadCount: StateFlow<Int> = _unreadCount.asStateFlow()

    private val refreshMutex = Mutex()
    private var lastRefreshElapsedMs: Long = 0L

    /** 拉取第 [page] 页系统通知会话；第 1 页同时同步全局系统未读数。 */
    suspend fun listSystemThreads(page: Int = 1): List<SixinThreadDto> = withAuthRetry {
        val data = lines.withLine { base ->
            service.sixinList(apiUrl(base, "sixin", mapOf("page" to page.toString()))).unwrap()
        }
        val sys = filterSystemThreads(data.list)
        if (page == 1) {
            _unreadCount.value = sys.sumOf { it.unread.coerceAtLeast(0) }
            lastRefreshElapsedMs = SystemClock.elapsedRealtime()
        }
        sys
    }

    /** 拉取某系统通知会话的消息列表（服务端会自动清掉该会话未读）。 */
    suspend fun dialogMessages(repid: Long): List<SixinMessageDto> = withAuthRetry {
        val data = lines.withLine { base ->
            service.sixinDialog(apiUrl(base, "sixin_dialog", mapOf("repid" to repid.toString()))).unwrap()
        }
        data.list
    }

    /** 静默刷新系统通知未读数；默认带 30 秒冷却，避免切页频繁打接口。 */
    suspend fun refreshUnread(force: Boolean = false): Int = refreshMutex.withLock {
        val now = SystemClock.elapsedRealtime()
        if (!force && lastRefreshElapsedMs > 0L && now - lastRefreshElapsedMs < REFRESH_COOLDOWN_MS) {
            return@withLock _unreadCount.value
        }
        try {
            val sys = listSystemThreads(page = 1)
            sys.sumOf { it.unread.coerceAtLeast(0) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _unreadCount.value
        }
    }

    /** 某系统通知会话已读后在本地立刻扣减未读数。 */
    fun setLocalUnread(count: Int) {
        _unreadCount.value = count.coerceAtLeast(0)
    }

    /** 退出登录时清空未读态与冷却时间。 */
    fun reset() {
        _unreadCount.value = 0
        lastRefreshElapsedMs = 0L
    }

    private suspend fun <T> withAuthRetry(block: suspend () -> T): T {
        return try {
            block()
        } catch (e: ApiException) {
            if (e.code == UNAUTHORIZED && accountRepo.reloginOnce()) block() else throw e
        }
    }

    companion object {
        private const val UNAUTHORIZED = 401
        private const val REFRESH_COOLDOWN_MS = 30_000L
    }
}

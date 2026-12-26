package com.nekotoon.app.ui.reader

import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.api.dto.McolorStatusData
import com.nekotoon.app.data.api.dto.McolorStyleOption
import com.nekotoon.app.data.repo.OfflineColor
import com.nekotoon.app.data.repo.aiPageKey
import com.nekotoon.app.ui.common.aiColorStyleLabel

internal const val EXTRA_STYLE_HINT = "追加风格、重试或参与众筹需 AI 翻译月卡或兑换额度。已完成的风格可免费切换。"

internal fun McolorUiState.styleLabel(key: String = style): String =
    styles.firstOrNull { it.key == key }?.name?.takeIf { it.isNotBlank() } ?: aiColorStyleLabel(key)

internal fun chooseColorStyle(
    preference: String,
    keys: List<String>,
    states: Map<String, McolorStatusData>,
    local: Set<String>,
): String {
    fun ready(key: String) = key in local || states[key]?.state == "done"
    fun started(key: String) = states[key]?.state in listOf("running", "queued", "pool")
    if (preference in keys && (ready(preference) || started(preference))) return preference
    return keys.firstOrNull(::ready) ?: keys.firstOrNull(::started)
        ?: preference.takeIf { it in keys } ?: "default".takeIf { it in keys }
        ?: keys.firstOrNull() ?: "default"
}

internal data class ColorResult(
    val version: Int,
    val done: Int,
    val colored: Int,
    val skipped: Int,
    val complete: Boolean,
    val pages: Map<String, String>,
)

internal fun McolorStatusData.hasResult() = state == "done" || done_pages > 0 || (colored_pages ?: 0) > 0

/** 一个阅读会话只对应一个作品。切换时按风格投影状态，绝不沿用前一风格的页表。 */
internal class McolorStyles {
    private val states = linkedMapOf<String, McolorStatusData>()
    private val options = linkedMapOf<String, McolorStyleOption>()
    private val results = mutableMapOf<String, ColorResult>()
    var offline: Map<String, OfflineColor> = emptyMap()
    var selected = "default"
        private set
    private var explicit = false
    private var initial = true
    private var hint = ""
    private var remote = false
    private var multiple = false
    private var detailStyles = emptyList<String>()
    val selectedStatus get() = states[selected]
    val working get() = states.values.any { it.state == "running" || it.state == "queued" }
    val running get() = states.values.any { it.state == "running" }
    val queryStyle get() = if (explicit) selected else ""
    val pollingStyle: String get() {
        if (multiple) return queryStyle
        return states.entries.firstOrNull { it.value.state in listOf("running", "queued") }?.key ?: queryStyle
    }

    fun reset() {
        states.clear()
        results.clear()
        options.clear()
        remote = false
        multiple = false
        initial = true
    }

    fun detail(style: String, completed: List<String>) {
        hint = style.trim()
        detailStyles = completed
    }

    private fun keys(): List<String> = (options.keys + states.keys + offline.keys + detailStyles).toList()

    fun select(style: String) {
        explicit = true
        selected = style
    }

    fun accept(data: McolorStatusData, requested: String, preference: String) {
        val key = data.style.trim().ifBlank { requested.ifBlank { hint.ifBlank { "default" } } }
        val snapshot = data.copy(style = key, style_states = emptyMap(), styles = null)
        multiple = data.style_states.isNotEmpty()
        if (multiple) {
            states.clear()
            states.putAll(data.style_states)
            if (key !in states && (data.style.isNotBlank() || requested.isNotBlank())) states[key] = snapshot
        } else {
            states[key] = snapshot
        }
        if (initial && data.completed_styles.isEmpty()) {
            detailStyles.forEach { style -> states.putIfAbsent(style, McolorStatusData(style = style, state = "done")) }
        }
        for (style in data.completed_styles) {
            val current = states[style]
            if (current == null || current.state == "none") {
                states[style] = (current ?: McolorStatusData()).copy(style = style, state = "done")
            }
        }
        data.styles?.forEach { option ->
            val name = option.key.trim()
            if (name.isNotEmpty()) options[name] = option.copy(key = name)
        }
        remote = true
        if (!explicit && initial) {
            selected = chooseColorStyle(preference.ifBlank { hint.ifBlank { key } }, keys(), states, offline.keys)
        }
        initial = false
    }

    fun invalidate(style: String) {
        results.remove(style)
    }

    fun needsResult(): Boolean {
        val status = selectedStatus ?: return false
        if (!status.hasResult()) return false
        val local = offline[selected]
        if (local != null && local.version >= status.result_ver) return false
        val cached = results[selected] ?: return true
        return (status.result_ver > cached.version) ||
            status.done_pages > cached.done || (status.colored_pages ?: 0) > cached.colored ||
            (status.state == "done" && !cached.complete)
    }

    fun result(key: String, status: McolorStatusData, data: McolorResultData): Boolean {
        if (key != selected || data.style.isNotBlank() && data.style.trim() != key) return false
        if (data.ver > 0 && status.result_ver > data.ver) return false
        val pages = buildMap {
            data.pages.forEach { (path, entry) ->
                val normalized = aiPageKey(path)
                if (normalized.isNotEmpty() && entry.url.isNotBlank()) put(normalized, entry.url)
            }
        }
        val skipped = maxOf(status.skip_pages, data.skip_pages)
        if (pages.isEmpty() && (skipped == 0 || (data.colored_pages ?: status.colored_pages ?: 0) > 0)) return false
        results[key] = ColorResult(
            version = data.ver.takeIf { it > 0 } ?: status.result_ver,
            done = maxOf(data.done_pages ?: 0, status.done_pages, pages.size),
            colored = maxOf(data.colored_pages ?: 0, pages.size),
            skipped = skipped,
            complete = status.state == "done",
            pages = pages,
        )
        data.completed_styles.forEach { style ->
            if (states[style]?.state in listOf(null, "none")) {
                states[style] = McolorStatusData(style = style, state = "done")
            }
        }
        return true
    }

    fun project(current: McolorUiState): McolorUiState {
        if (!remote && !explicit && offline.isNotEmpty()) {
            selected = current.config.preferredStyle.takeIf { it in offline } ?: offline.keys.first()
        }
        val key = selected
        val local = offline[key]
        val status = states[key] ?: McolorStatusData(state = "loading")
        val cache = results[key]?.takeIf {
            status.hasResult() && (status.result_ver <= 0 || it.version >= status.result_ver)
        }
        val offlinePages = local?.pages.orEmpty().takeUnless {
            cache != null && local != null && cache.version > local.version
        }.orEmpty()
        val available = keys()
        val active = if (local != null && !status.hasResult()) "done" else status.state
        return current.copy(
            style = key,
            styles = available.map { options[it] ?: McolorStyleOption(it) },
            styleStates = states.toMap(),
            completedStyles = states.filterValues { it.state == "done" }.keys + offline.keys,
            offlineStyles = offline.keys,
            offlinePages = offlinePages,
            state = active,
            msg = status.msg.ifBlank { status.err_msg },
            pagesMap = cache?.pages.orEmpty(),
            resultVer = maxOf(status.result_ver, cache?.version ?: 0, local?.version ?: 0),
            donePages = maxOf(status.done_pages, cache?.done ?: 0, offlinePages.size),
            coloredPages = maxOf(
                status.colored_pages ?: (status.done_pages - status.skip_pages).coerceAtLeast(0),
                cache?.colored ?: 0,
                offlinePages.size,
            ),
            skipPages = maxOf(status.skip_pages, cache?.skipped ?: 0),
            needPages = status.need_pages ?: 0,
            ahead = status.ahead,
            eta = status.eta,
            prio = status.prio,
            progress = status.progress,
            need = status.need,
            got = status.got,
            days = status.days,
            mine = status.mine,
            hasPaid = status.has_paid,
            hasOtherStyle = status.has_other_style,
            canRequest = status.can_request,
        )
    }
}

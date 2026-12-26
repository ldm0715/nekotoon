package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.RepairCheck
import com.nekotoon.app.data.api.dto.RepairTask
import com.nekotoon.app.data.api.unwrap
import okhttp3.HttpUrl.Companion.toHttpUrl

internal const val REPAIR_PAGE_SIZE = 30

internal data class RepairTarget(val aid: Long, val style: String, val page: Int) {
    init {
        require(aid > 0 && style.isNotBlank() && page > 0)
    }

    fun fields() = mapOf("aid" to aid.toString(), "style" to style, "page" to page.toString())
}

internal data class RepairOptions(val hair: String = "", val skin: String = "") {
    fun fields(target: RepairTarget?, id: Long?): Map<String, String> = buildMap {
        if (id != null) {
            require(id > 0)
            put("id", id.toString())
        } else {
            putAll(requireNotNull(target).fields())
        }
        if (hair.isNotBlank()) put("hair", hair)
        if (skin.isNotBlank()) put("skin", skin)
    }
}

internal interface RepairApi {
    suspend fun check(target: RepairTarget): RepairCheck
    suspend fun create(target: RepairTarget?, id: Long?, options: RepairOptions): Long
    suspend fun detail(id: Long): RepairTask
    suspend fun apply(id: Long, version: Int)
    suspend fun history(page: Int): List<RepairTask>
}

internal suspend fun WnacgService.repairDetail(base: String, id: Long): RepairTask {
    val task = mcolorRepairDetail(apiUrl(base, "mcolor_repair_detail", mapOf("id" to id.toString()))).unwrap()
    require(task.id == id && id > 0)
    fun absolute(url: String): String = url.trim().takeIf { it.isNotEmpty() }
        ?.let { base.toHttpUrl().resolve(it)?.toString() }.orEmpty()
    return task.copy(
        current_url = absolute(task.current_url),
        orig_url = absolute(task.orig_url),
        versions = task.versions.map { it.copy(url = absolute(it.url)) }
            .filter { it.ver > 0 && it.url.isNotEmpty() }.distinctBy { it.ver },
    )
}

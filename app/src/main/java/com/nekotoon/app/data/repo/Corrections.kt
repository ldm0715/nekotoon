package com.nekotoon.app.data.repo

import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.CorrectionResult
import com.nekotoon.app.data.api.dto.TagStatusData
import com.nekotoon.app.data.api.unwrap

internal enum class ReportReason(val code: String) {
    MISMATCH("mismatch"), AD("ad"), MALICIOUS("malicious"),
}

internal sealed interface Correction {
    data class Add(val tags: List<String>) : Correction
    data class Report(val tag: String, val reason: ReportReason, val note: String) : Correction
    data class Rename(val title: String, val reason: String) : Correction
}

internal interface CorrectionApi {
    suspend fun suggest(keyword: String): List<String>
    suspend fun status(uid: Long, aid: Long): TagStatusData
    suspend fun submit(uid: Long, aid: Long, correction: Correction): CorrectionResult
}

internal suspend fun WnacgService.suggestTags(base: String, keyword: String): List<String> {
    val url = apiUrl(base, "tag_suggest", mapOf("kw" to keyword, "limit" to "14"))
    return tagSuggest(url).unwrap().list.map { it.name.trim() }
        .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
}

internal suspend fun WnacgService.correctionStatus(base: String, aid: Long): TagStatusData =
    tagStatus(apiUrl(base, "tag_status", mapOf("aid" to aid.toString()))).unwrap()

internal suspend fun WnacgService.submitCorrection(base: String, aid: Long, correction: Correction): CorrectionResult {
    val response = when (correction) {
        is Correction.Add -> tagSubmit(apiUrl(base, "tag_submit"), aid, correction.tags.joinToString(","))
        is Correction.Report -> tagReport(
            apiUrl(base, "tag_report"), aid, correction.tag, correction.reason.code, correction.note,
        )
        is Correction.Rename -> titleSuggest(apiUrl(base, "title_suggest"), aid, correction.title, correction.reason)
    }
    if (response.code != 0) {
        val message = response.msg?.takeIf { it.isNotBlank() }
            ?: response.data?.msg?.takeIf { it.isNotBlank() }
            ?: "提交失败，请稍后重试"
        throw ApiException(response.code, message)
    }
    return response.data ?: CorrectionResult()
}

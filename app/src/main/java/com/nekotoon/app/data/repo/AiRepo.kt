package com.nekotoon.app.data.repo

import android.content.Context
import android.util.Log
import com.nekotoon.app.data.api.ApiException
import com.nekotoon.app.data.api.WnacgService
import com.nekotoon.app.data.api.apiUrl
import com.nekotoon.app.data.api.dto.AiCenterSummaryData
import com.nekotoon.app.data.api.dto.AiCrowdContribData
import com.nekotoon.app.data.api.dto.AiCrowdData
import com.nekotoon.app.data.api.dto.AiHallData
import com.nekotoon.app.data.api.dto.AiHallWatchData
import com.nekotoon.app.data.api.dto.AiMyTasksData
import com.nekotoon.app.data.api.dto.ApiEnvelope
import com.nekotoon.app.data.api.dto.McolorExchangeData
import com.nekotoon.app.data.api.dto.McolorResultData
import com.nekotoon.app.data.api.dto.McolorStatusData
import com.nekotoon.app.data.api.dto.MtrResultData
import com.nekotoon.app.data.api.dto.MtrStatusData
import com.nekotoon.app.data.api.unwrap
import com.nekotoon.app.data.net.LineManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** 字体下载状态。 */
enum class FontLoadState { IDLE, LOADING, READY, FAILED }

/**
 * AI 翻译与 AI 上色数据仓库：接口调用、译文 JSON 本地缓存、按需字体缓存。
 *
 * 遇 `code == 401` 且本地存有凭据时自动静默重登一次（对齐官方 `tryReloginOnce`）。
 */
class AiRepo(
    private val appContext: Context,
    private val service: WnacgService,
    private val lines: LineManager,
    private val accountRepo: AccountRepo,
    private val downloadClient: OkHttpClient,
    private val json: Json,
) {
    internal val offlineColors = McolorOfflineStore(File(appContext.noBackupFilesDir, "mcolor"), downloadClient)
    internal val downloads = DownloadAssets(
        File(appContext.noBackupFilesDir, "mtr"), offlineColors, ::mtrResult, ::mcolorResult,
    )
    private val mtrCacheDir: File get() = File(appContext.filesDir, MTR_CACHE_DIR)
    private val mtrFontsDir: File get() = File(appContext.filesDir, MTR_FONTS_DIR)

    // ---------- AI 翻译接口 ----------

    suspend fun mtrStatus(aid: Long): MtrStatusData = withAuthRetry {
        lines.withLine { base ->
            service.mtrStatus(apiUrl(base, "mtr_status", mapOf("aid" to aid.toString()))).unwrap()
        }
    }

    /** 提交翻译 / 众筹；返回原始信封以便展示服务端文案（`code != 0` 不抛异常）。 */
    suspend fun mtrRequest(aid: Long, pool: Int): ApiEnvelope<MtrStatusData> = withAuthRetryEnvelope {
        lines.withLine { base ->
            service.mtrRequest(apiUrl(base, "mtr_request"), aid.toString(), pool)
        }
    }

    /** 拉取整本译文 JSON。HTTP 404 返回 `null`（对齐官方 `rMtrResult`）。 */
    suspend fun mtrResult(aid: Long): MtrResultData? = withAuthRetry {
        lines.withLine { base ->
            val resp = service.mtrResult(apiUrl(base, "mtr_result", mapOf("aid" to aid.toString())))
            if (resp.code() == 404) return@withLine null
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code()}")
            val raw = resp.body()?.string() ?: throw IOException("空响应")
            parseMtrResultJson(raw, json)
        }
    }

    // ---------- AI 上色接口 ----------

    suspend fun mcolorStatus(aid: Long, style: String = ""): McolorStatusData = withAuthRetry {
        lines.withLine { base ->
            service.mcolorStatus(apiUrl(base, "mcolor_status", mcolorQuery(aid, style))).unwrap()
        }
    }

    /** 提交上色 / 众筹；返回原始信封。 */
    suspend fun mcolorRequest(
        aid: Long,
        pool: Int,
        contrib: Int = 0,
        style: String = "",
    ): ApiEnvelope<McolorStatusData> = withAuthRetryEnvelope {
        lines.withLine { base ->
            service.mcolorRequest(
                apiUrl(base, "mcolor_request"),
                mcolorRequestFields(aid, pool, contrib, style),
            )
        }
    }

    /** 拉取已完成页的上色图 URL 映射表，同时补全相对地址。 */
    suspend fun mcolorResult(aid: Long, style: String = ""): McolorResultData = withAuthRetry {
        lines.withLine { base ->
            val data = service.mcolorResult(
                apiUrl(base, "mcolor_result", mcolorQuery(aid, style)),
            ).unwrap()
            val resolved = data.pages.mapValues { (_, entry) ->
                entry.copy(url = resolveAiColorUrl(base, entry.url))
            }
            data.copy(pages = resolved)
        }
    }

    internal val repairs = object : RepairApi {
        override suspend fun check(target: RepairTarget) = withAuthRetry {
            lines.withLine { base ->
                val response = service.mcolorRepairCheck(apiUrl(base, "mcolor_repair_check", target.fields()))
                val data = response.unwrap()
                data.copy(msg = data.msg.ifBlank { response.msg.orEmpty() })
            }
        }

        override suspend fun history(page: Int) = withAuthRetry {
            lines.withLine { base ->
                val query = mapOf("page" to page.toString(), "size" to REPAIR_PAGE_SIZE.toString())
                service.mcolorRepairList(apiUrl(base, "mcolor_repair_list", query)).unwrap().list
            }
        }

        override suspend fun detail(id: Long) = withAuthRetry {
            lines.withLine { service.repairDetail(it, id) }
        }

        // 涉及额度和全站替换的操作只在用户确认后提交，不自动重发。
        override suspend fun create(target: RepairTarget?, id: Long?, options: RepairOptions): Long =
            lines.withLine { base ->
                val response = service.mcolorRepairCreate(apiUrl(base, "mcolor_repair_create"), options.fields(target, id))
                response.unwrap().id.takeIf { it > 0 } ?: id ?: throw ApiException(0, "未返回任务编号，请查看修复记录")
            }

        override suspend fun apply(id: Long, version: Int) {
            lines.withLine { base ->
                val response = service.mcolorRepairApply(apiUrl(base, "mcolor_repair_apply"), id, version)
                if (response.code != 0) throw ApiException(response.code, response.msg)
            }
        }
    }

    /** 用翻译月卡天数兑换上色额度。 */
    suspend fun mcolorExchange(days: Int): ApiEnvelope<McolorExchangeData> = withAuthRetryEnvelope {
        lines.withLine { base ->
            service.mcolorExchange(apiUrl(base, "mcolor_exchange"), days)
        }
    }

    /** 查询当前登录账号的 AI 翻译与 AI 上色额度及大厅概览。 */
    suspend fun aiCenterSummary(mod: String = "mtr"): AiCenterSummaryData = withAuthRetry {
        lines.withLine { base ->
            service.aiCenterSummary(apiUrl(base, "ai_center_summary", mapOf("mod" to mod))).unwrap()
        }
    }

    /** 查询「我的任务」分页列表。 */
    suspend fun aiMyTasks(mod: String, tab: String, page: Int = 1): AiMyTasksData = withAuthRetry {
        lines.withLine { base ->
            val data = service.aiMyTasks(
                apiUrl(
                    base,
                    "ai_my_tasks",
                    mapOf("mod" to mod, "tab" to tab, "page" to page.toString()),
                ),
            ).unwrap()
            data.copy(rows = data.rows.map { it.copy(cover = resolveAiCoverUrl(base, it.cover)) })
        }
    }

    /** 查询「任务大厅」（`view = queue | done`）。 */
    suspend fun aiHall(mod: String, view: String, page: Int = 1): AiHallData = withAuthRetry {
        lines.withLine { base ->
            val data = service.aiHall(
                apiUrl(
                    base,
                    "ai_hall",
                    mapOf("mod" to mod, "view" to view, "page" to page.toString()),
                ),
            ).unwrap()
            data.copy(rows = data.rows.map { it.copy(cover = resolveAiCoverUrl(base, it.cover)) })
        }
    }

    /** 订阅排队中任务的完成提醒；返回原始信封以便展示服务端文案。 */
    suspend fun aiHallWatch(mod: String, aid: Long): ApiEnvelope<AiHallWatchData> = withAuthRetryEnvelope {
        lines.withLine { base ->
            service.aiHallWatch(apiUrl(base, "ai_hall_watch"), mod, aid.toString())
        }
    }

    /** 查询「众筹翻译 / 众筹上色」分页列表（`sort = near | new | expiring`）。 */
    suspend fun aiCrowd(mod: String, sort: String, page: Int = 1): AiCrowdData = withAuthRetry {
        lines.withLine { base ->
            val data = service.aiCrowd(
                apiUrl(
                    base,
                    "ai_crowd",
                    mapOf("mod" to mod, "sort" to sort, "page" to page.toString()),
                ),
            ).unwrap()
            data.copy(rows = data.rows.map { it.copy(cover = resolveAiCoverUrl(base, it.cover)) })
        }
    }

    /** 向众筹项目投入指定页数额度；返回原始信封。 */
    suspend fun aiCrowdContrib(
        mod: String,
        aid: Long,
        pages: Int,
    ): ApiEnvelope<AiCrowdContribData> = withAuthRetryEnvelope {
        lines.withLine { base ->
            service.aiCrowdContrib(apiUrl(base, "ai_crowd_contrib"), mod, aid.toString(), pages)
        }
    }

    // ---------- 译文 JSON 本地缓存（对齐官方 mtr-cache/{aid}.json） ----------

    suspend fun readMtrCache(aid: Long): MtrResultData? = withContext(Dispatchers.IO) {
        val file = File(mtrCacheDir, "$aid.json")
        if (!file.isFile) return@withContext null
        runCatching {
            val parsed = json.decodeFromString<MtrResultData>(file.readText())
            parsed.takeIf { it.pages.isNotEmpty() }
        }.onFailure {
            Log.w(TAG, "读取译文缓存失败 aid=$aid: ${it.message}")
        }.getOrNull()
    }

    suspend fun saveMtrCache(aid: Long, data: MtrResultData) = withContext(Dispatchers.IO) {
        if (aid <= 0L || data.pages.isEmpty()) return@withContext
        runCatching {
            mtrCacheDir.mkdirs()
            val target = File(mtrCacheDir, "$aid.json")
            val tmp = File(mtrCacheDir, "$aid.json.tmp")
            tmp.writeText(json.encodeToString(MtrResultData.serializer(), data))
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure {
            Log.w(TAG, "写入译文缓存失败 aid=$aid: ${it.message}")
        }
    }

    // ---------- 字体按需下载缓存（对齐官方 mtr-fonts/{key}.v1.ttf） ----------

    /** 返回已缓存的字体文件；未下载返回 `null`。 */
    fun cachedFontFile(fontKey: String): File? {
        if (fontKey.isBlank()) return null
        val file = File(mtrFontsDir, "$fontKey.$FONT_VER.ttf")
        return file.takeIf { it.isFile && it.length() > 0L }
    }

    /** 确保字体就位；已存在直接返回，否则按官方路径原子下载。 */
    suspend fun ensureFont(fontKey: String): File? = withContext(Dispatchers.IO) {
        if (fontKey.isBlank()) return@withContext null
        cachedFontFile(fontKey)?.let { return@withContext it }

        val base = lines.withLine { it }.trimEnd('/')
        val url = "$base/themes/weitu/mtr-fonts/$fontKey.$FONT_VER.ttf"
        mtrFontsDir.mkdirs()
        val target = File(mtrFontsDir, "$fontKey.$FONT_VER.ttf")
        val part = File(mtrFontsDir, "$fontKey.$FONT_VER.ttf.part")
        try {
            val req = Request.Builder().url(url).get().build()
            downloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val body = resp.body
                part.outputStream().use { out -> body.byteStream().copyTo(out) }
            }
            if (part.length() <= 0L) {
                part.delete()
                return@withContext null
            }
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            target
        } catch (e: CancellationException) {
            part.delete()
            throw e
        } catch (e: Exception) {
            part.delete()
            Log.w(TAG, "下载译文字体失败 key=$fontKey: ${e.message}")
            null
        }
    }

    // ---------- 401 静默重登重试 ----------

    private suspend fun <T> withAuthRetry(block: suspend () -> T): T {
        return try {
            block()
        } catch (e: ApiException) {
            if (e.code == UNAUTHORIZED && accountRepo.reloginOnce()) block() else throw e
        }
    }

    private suspend fun <T> withAuthRetryEnvelope(block: suspend () -> ApiEnvelope<T>): ApiEnvelope<T> {
        val first = block()
        if (first.code == UNAUTHORIZED && accountRepo.reloginOnce()) return block()
        return first
    }

    companion object {
        private const val TAG = "AiRepo"
        private const val UNAUTHORIZED = 401
        private const val MTR_CACHE_DIR = "mtr-cache"
        private const val MTR_FONTS_DIR = "mtr-fonts"
        private const val FONT_VER = "v1"

        val FONT_SIZE_HINT: Map<String, String> = mapOf(
            "serif-tc" to "7.2MB",
            "serif-sc" to "3.5MB",
            "round" to "3.8MB",
        )
    }
}

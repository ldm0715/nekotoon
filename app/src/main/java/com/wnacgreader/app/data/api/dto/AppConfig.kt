package com.wnacgreader.app.data.api.dto

import kotlinx.serialization.Serializable

/** `app_config` 的 `payload` 二次解析后的结构。 */
@Serializable
data class AppConfigPayload(
    val version: VersionInfo? = null,
    val ota_enabled: Int = 0,
    val domains: Domains = Domains(),
    val env: String = "prod",
    val ts: Long = 0,
)

@Serializable
data class VersionInfo(
    val name: String = "",
    val code: Int = 0,
    val apk_url: String = "",
    /** 是否强制更新 */
    val force: Int = 0,
    val log: String = "",
)

/**
 * 域名池。
 *
 * ⚠️ 两个列表**格式不同**：
 * - [api] **带** `https://` 前缀，可直接作为 base 使用
 * - [img] 是**裸域名**（如 `qy0.ru`），且**不能直接当 host 用** ——
 *   必须与原 URL 的 subdomain 拼成 `{sub}.{img}`，见 `ImageHostMapper`
 */
@Serializable
data class Domains(
    val api: List<String> = emptyList(),
    val img: List<String> = emptyList(),
    val ota: List<String> = emptyList(),
)

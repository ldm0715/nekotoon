package com.wnacgreader.app.data.api

/**
 * API 业务错误 —— 服务端返回了合法响应，但 body 的 `code != 0`。
 *
 * **故意不继承 `IOException`**：线路切换逻辑靠捕获 `IOException` 来判定「这条线路坏了」，
 * 而业务错误换线路也没用，不该触发切换。
 */
class ApiException(
    val code: Int,
    val serverMsg: String?,
) : Exception("API 错误 code=$code${if (serverMsg.isNullOrBlank()) "" else " msg=$serverMsg"}") {

    /** `404` = 作品不存在（与 HTTP 404「action 不存在」是两回事）。 */
    val isNotFound: Boolean get() = code == 404
}

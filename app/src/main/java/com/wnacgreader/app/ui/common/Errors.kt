package com.wnacgreader.app.ui.common

import com.wnacgreader.app.data.api.ApiException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import retrofit2.HttpException

/**
 * 把异常翻成人话。
 *
 * ⚠️ 注意区分两种 404：
 * - [ApiException] 的 `404` = **作品不存在**（服务端返回了合法 JSON）
 * - [HttpException] 的 `404` = **action 不存在**，是 openresty 的 HTML 404，
 *   几乎总是因为**参数名写错**（最典型的是把 `kw` 写成 `q`）
 */
fun Throwable.friendlyMessage(): String = when (this) {
    is ApiException -> when {
        isNotFound -> "作品不存在"
        code == 1 -> "参数错误"
        else -> "接口返回错误（code=$code）"
    }
    is HttpException -> when (code()) {
        404 -> "接口不存在 —— 多半是参数名写错了（搜索参数是 kw 不是 q）"
        in 500..599 -> "服务端错误（HTTP ${code()}）"
        else -> "请求被拒绝（HTTP ${code()}）"
    }
    is UnknownHostException -> "线路域名解析失败，已尝试切换线路"
    is SocketTimeoutException -> "网络超时，请检查线路"
    is IOException -> "网络不可用"
    else -> message ?: this::class.simpleName ?: "未知错误"
}

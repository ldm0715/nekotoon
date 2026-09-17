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
        // ⚠️ 服务端自己给的 msg 要带上。以前这里直接丢了它，只显示 code ——
        // 但「为什么」往往就写在那句话里（比如限速的具体原因 / 要等多久）。
        // 排障时看不到它，只能靠猜。
        !serverMsg.isNullOrBlank() -> "接口返回错误（code=$code）：$serverMsg"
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

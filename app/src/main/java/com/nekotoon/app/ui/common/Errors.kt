package com.nekotoon.app.ui.common

import com.nekotoon.app.data.api.ApiException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import retrofit2.HttpException

/**
 * 错误的两层表述。**两个字段都必要，别合成一句。**
 *
 * - [message]：给用户看的一句人话，**不出现 `code=`、HTTP 状态码、异常类名**。
 *   它显示在错误态的主句上。
 * - [detail]：给排障看的原始判据（`HTTP 429`、`code=1：xxx`）。默认收起，
 *   用户点「详情」才展开 —— 平时不该拿这些字去打扰他。
 */
data class UiError(val message: String, val detail: String? = null)

/**
 * 排障用的原始判据：没有 `message`（或只有空白）就退回类名。
 *
 * ⚠️ 不能只写 `message ?: simpleName` —— 有些异常带的是**空串**，那样界面上会是
 * 「这份备份读不出来：」后面一片空白，一个字的线索都没有。
 */
fun Throwable.brief(): String =
    message?.takeIf { it.isNotBlank() } ?: this::class.simpleName ?: javaClass.name

/**
 * 把异常翻成人话 + 原文。
 *
 * ⚠️ 注意区分两种 404：
 * - [ApiException] 的 `404` = **作品不存在**（服务端返回了合法 JSON）
 * - [HttpException] 的 `404` = **action 不存在**，是 openresty 的 HTML 404，
 *   几乎总是因为**参数名写错**（最典型的是把 `kw` 写成 `q`）
 */
fun Throwable.toUiError(): UiError = when (this) {
    is ApiException -> when {
        isNotFound -> UiError("作品不存在", "接口返回 code=404")

        code == 1 -> UiError("请求参数不对", "接口返回 code=1")

        // ⚠️ 服务端自己给的 msg 要留在详情里。以前这里直接丢了它、只显示 code ——
        // 但「为什么」往往就写在那句话里（比如限速的具体原因 / 要等多久）。
        // 排障时看不到它，只能靠猜。
        !serverMsg.isNullOrBlank() -> UiError("接口拒绝了这次请求", "code=$code：$serverMsg")

        else -> UiError("接口拒绝了这次请求", "code=$code")
    }

    is HttpException -> when (code()) {
        404 -> UiError("接口不存在", "HTTP 404 —— 多半是参数名写错了（搜索参数是 kw 不是 q）")

        // 限速是这个项目最常见的失败，单独给它一句人话：用户看到「429」只会以为坏了
        429 -> UiError("请求太频繁了", "HTTP 429 —— 接口限速中，不是线路问题，过一会儿再试")

        in 500..599 -> UiError("服务端出错了", "HTTP ${code()}")

        else -> UiError("请求被拒绝", "HTTP ${code()}")
    }

    is UnknownHostException -> UiError("连不上线路", "域名解析失败（系统 DNS 与 DoH 均无结果）")

    // 没有可展开的判据 —— 界面上就不出现「详情」。别为了凑一层硬编一句废话
    is SocketTimeoutException -> UiError("网络超时")

    is IOException -> UiError("网络不可用", this::class.simpleName)

    else -> UiError("出了点问题", brief())
}

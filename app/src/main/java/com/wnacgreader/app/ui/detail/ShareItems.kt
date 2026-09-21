package com.wnacgreader.app.ui.detail

import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.ui.common.maskedTitle

/**
 * 站点域名。**与 API 线路是两套东西** —— `api.wnacgapp*.date` 那些是给客户端调的，
 * 分享出去要的是人点得开的网页。
 */
private const val SITE_ORIGIN = "https://www.wnacg.com"

/** 分享面板里的一项：一个标签 + 一段可复制的文本。 */
internal data class ShareItem(val label: String, val text: String)

/**
 * 作品在站内的页面地址。
 *
 * 形状出自 `docs/api.md` §2.11.2 的 URL 一览：`/photos-index-aid-{aid}.html`，
 * 实测样本 `aid=385414` → `https://www.wnacg.com/photos-index-aid-385414.html`。
 */
internal fun albumPageUrl(aid: Long): String = "$SITE_ORIGIN/photos-index-aid-$aid.html"

/**
 * 分享面板里的可复制项。**纯函数**，所以能进 JVM 单测。
 *
 * ⚠️ 标题必须过 [maskedTitle]：面板里显示的就是将要复制出去的内容，
 * 隐蔽模式下把真标题放进去等于开了个绕过点 —— `WorkSafeGuardTest` 守的就是这类事。
 */
internal fun shareItems(title: String, aid: Long, mode: WorkMode): List<ShareItem> {
    val shown = maskedTitle(title, aid, mode)
    val url = albumPageUrl(aid)
    return listOf(
        ShareItem("标题", shown),
        ShareItem("编号", aid.toString()),
        ShareItem("官网链接", url),
        // 「标题 - 链接」：直接粘进聊天窗口的那一种形态
        ShareItem("标题 + 链接", "$shown - $url"),
    )
}

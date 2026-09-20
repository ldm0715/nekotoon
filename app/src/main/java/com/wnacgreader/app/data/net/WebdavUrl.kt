package com.wnacgreader.app.data.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * 用户填的 WebDAV 地址，规范化之后的三种结果。
 *
 * ## 为什么默认只认 https
 *
 * Basic 认证是 `base64(user:password)` —— **Base64 不是加密**，同一条网络上的任何人
 * 都能还原出密码。所以 `http://` 不能是「悄悄接受」，必须是用户**明确选择**的一件事。
 *
 * 但也不能一刀切禁掉：家用 NAS 的 WebDAV 十有八九就是 `http://192.168.x.x:5005`，
 * 局域网里那段明文本来就是用户自己划的安全边界。所以 [InsecureHttp] 是一个
 * **合法但需要二次确认**的状态，界面据此出一条常驻的红色风险说明。
 */
sealed interface BaseUrl {
    data class Https(val value: String) : BaseUrl

    data class InsecureHttp(val value: String) : BaseUrl

    /** [reason] 是可以直接显示给用户的整句。 */
    data class Invalid(val reason: String) : BaseUrl
}

/** 规范化之后的地址（末尾不带 `/`）。[BaseUrl.Invalid] 没有地址。 */
fun BaseUrl.urlOrNull(): String? = when (this) {
    is BaseUrl.Https -> value
    is BaseUrl.InsecureHttp -> value
    is BaseUrl.Invalid -> null
}

/** 连到哪台服务器、用谁的凭据、落在哪个文件夹。 */
data class WebdavConfig(
    val base: String,
    val user: String,
    val password: String,
)

private const val HTTPS_SCHEME = "https://"
private const val HTTP_SCHEME = "http://"

/**
 * 规范化用户填的地址。
 *
 * 接受「填到文件夹」的两种写法（末尾带不带 `/` 都行），**不接受**填到文件。
 * 规则都收在这里，[webdavFileUrl] 只负责拼接 —— 这样「什么样的地址算合法」
 * 只有一处判断，也只有一个地方要测。
 *
 * 挡掉的东西：
 * - 空 / 非 `http(s)`（`ftp:`、`file:`、漏了协议头）
 * - 带 `?` 或 `#` —— 我们的请求是要拼路径的，带这俩拼出来的东西不是用户想要的
 * - 带空格
 * - 带 userinfo（`user:pass@host`）—— 认证走我们自己的 `Authorization` 头，
 *   地址里再写一遍只会打架，而且那种写法会把它拼进请求行、更容易出岔子
 */
fun normalizeBase(raw: String): BaseUrl {
    val text = raw.trim()
    if (text.isEmpty()) return BaseUrl.Invalid("地址不能为空")

    val scheme = when {
        text.startsWith(HTTPS_SCHEME, ignoreCase = true) -> HTTPS_SCHEME
        text.startsWith(HTTP_SCHEME, ignoreCase = true) -> HTTP_SCHEME
        else -> return BaseUrl.Invalid("地址要以 https:// 或 http:// 开头")
    }

    val rest = text.substring(scheme.length)
    if (rest.isBlank()) return BaseUrl.Invalid("地址里没有主机名")
    if (rest.any { it.isWhitespace() }) return BaseUrl.Invalid("地址里不能有空格")
    if (rest.contains('?') || rest.contains('#')) {
        return BaseUrl.Invalid("地址里不要带 ? 或 #，填到文件夹就行")
    }
    // ⚠️ `https:///dav` 这种 OkHttp **是收的**（主机名空着），所以这一条得我们自己挡。
    // `@` 出现在第一个 `/` 之前就是 userinfo。`/` 之后的 `@` 是合法路径字符，不能误伤。
    val authority = rest.substringBefore('/')
    if (authority.isEmpty()) return BaseUrl.Invalid("地址里没有主机名")
    if (authority.contains('@')) {
        return BaseUrl.Invalid("地址里不要写用户名和密码，填在下面两行")
    }

    val canonical = scheme + rest.trimEnd('/')
    // 最后交给 OkHttp 自己判一次：主机名、端口、非法字符它比我们严
    if (canonical.toHttpUrlOrNull() == null) return BaseUrl.Invalid("这个地址解析不了")

    return if (scheme == HTTPS_SCHEME) BaseUrl.Https(canonical) else BaseUrl.InsecureHttp(canonical)
}

/**
 * 把备份文件名拼到目录地址后面。
 *
 * ⚠️ **不要用 `HttpUrl.resolve()` 或 `HttpUrl.newBuilder().addPathSegment()` 之外的任何
 * 「聪明」解析。** 尤其不能用 `base.toHttpUrl().resolve(name)`：用户填 `…/dav/wnacg`
 * （末尾没斜杠）时，`resolve` 会把最后一段 `wnacg` 当成**文件**，
 * 解析成 `…/dav/2026-09-20.json` —— **凭空丢掉一层目录**，备份就写到别人的文件夹里去了。
 *
 * 统一按「用户填的是文件夹」处理，就是一次字符串拼接。
 */
fun webdavFileUrl(base: String, name: String): String? {
    if (base.isBlank() || name.isBlank()) return null
    return "${base.trimEnd('/')}/$name"
}

/**
 * 入口地址 + 用户**选中的**相对文件夹 → 实际用的基址。
 *
 * ## 为什么要分成两段存
 *
 * 「服务器地址」和「文件夹」之间**没有通用的切分点**：坚果云的 WebDAV 入口是
 * `https://dav.jianguoyun.com/dav/`（`/dav` 是服务商的固定前缀，不是用户的文件夹），
 * Nextcloud 是 `https://host/remote.php/dav/files/<用户名>/`。所以入口那一段必须由用户
 * 填 / 粘贴（服务商就是这么给的），而他**自己建的文件夹**由浏览页点出来。
 *
 * ⚠️ 两段都是**相对**的：[folder] 里的中文不需要在这里编码 —— `HttpUrl` 在发请求时
 * 会按 UTF-8 做 percent-encoding，我们自己编一遍反而会二次编码。
 *
 * ⚠️ 挡掉 `.` / `..` 段。浏览页里点不出这两个，但手改 DataStore 或者以后加了
 * 「粘贴路径」的入口都可能带进来 —— 那是往用户服务器上别处写的路。
 *
 * [folder] 为空就是直接用入口地址（**老配置就是这个形状**：地址里已经带了文件夹，
 * 不需要任何迁移）。
 */
fun joinBase(url: String, folder: String): String? {
    if (url.isBlank()) return null
    val base = url.trimEnd('/')
    val path = folder.trim().trim('/')
    if (path.isEmpty()) return base
    if (path.split('/').any { it == ".." || it == "." || it.isEmpty() }) return null
    return "$base/$path"
}

/**
 * 目录地址 —— **末尾一定要有 `/`**。
 *
 * ## ⚠️ 这条不是格式洁癖，它决定了「能不能连上」
 *
 * WebDAV 的约定是：目录的 URL 以 `/` 结尾。对 `https://host/dav`（没有斜杠）发起
 * PROPFIND，**绝大多数服务端会回 301 跳到 `https://host/dav/`** —— mod_dav、SabreDAV
 * （Nextcloud / 坚果云那类）都是这个行为。
 *
 * 而我们**刻意关掉了重定向跟随**（§`HttpClients.webdav`：静默跟随会把备份 PUT 到别处）。
 * 两条加在一起就是：用户填的地址是对的、账号密码也是对的，但**每一个请求都 301**，
 * 于是整件事直接失败 —— 而别的 App 因为跟随重定向所以「都没问题」。
 *
 * 所以凡是 **PROPFIND 一个目录**的地方，地址都必须先过这里。
 * 文件（`GET` / `PUT` / `MOVE` 的目标）不走这条 —— 它们由 [webdavFileUrl] 拼出来，
 * 本来就不该有末尾斜杠。
 */
fun collectionUrl(raw: String): String? {
    if (raw.isBlank()) return null
    val url = raw.toHttpUrlOrNull() ?: return null
    if (url.encodedPath.endsWith("/")) return url.toString()
    return url.newBuilder().encodedPath(url.encodedPath + "/").build().toString()
}

/**
 * 父目录 + 一个名字 → 子目录的地址。**名字交给 OkHttp 编码**（中文 / 空格 / `#` 都行）。
 *
 * ⚠️ 拼之前先把父地址的末尾斜杠**去掉**再 `addPathSegment`。带着它拼出来的会是
 * `/dav//新建文件夹` —— `addPathSegment` 是在路径段列表后面追加，而末尾斜杠
 * 本身就是一个**空段**，于是中间多出一个斜杠。有些服务端忍，有些不忍。
 */
fun childUrl(parentUrl: String, name: String): String? {
    if (name.isBlank()) return null
    val parent = collectionUrl(parentUrl)?.trimEnd('/')?.toHttpUrlOrNull() ?: return null
    return runCatching {
        parent.newBuilder().addPathSegment(name).build().toString()
    }.getOrNull()
}

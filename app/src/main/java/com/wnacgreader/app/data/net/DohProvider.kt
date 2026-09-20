package com.wnacgreader.app.data.net

/**
 * DoH 服务商。五项固定单选，不可增删。
 *
 * 前三项取自 AVBox `OkGoHelper.dnsConfigJson`，第四项是本项目原有的 Cloudflare 端点。
 * 界面只显示厂商名不显示域名。
 *
 * 「关」= 取消系统 DNS 失败后的兜底（见 [DohDns]），不是换回明文 DNS。
 *
 * [DEFAULT] 取 [ALI] 而非 [OFF]：这是原兜底顺序「阿里 → 腾讯 → 360 → 1.1.1.1」的首选，
 * 取 [OFF] 会让老用户升级后静默丢掉一个本来可用的兜底。
 */
enum class DohProvider(val label: String, val endpoint: String?) {
    OFF("关", null),
    TENCENT("腾讯", "https://doh.pub/dns-query"),
    ALI("阿里", "https://dns.alidns.com/dns-query"),
    Q360("360", "https://doh.360.cn/dns-query"),
    CLOUDFLARE("Cloudflare", "https://1.1.1.1/dns-query"),
    ;

    companion object {
        val DEFAULT: DohProvider = ALI

        /** 按端点地址反查服务商，用于迁移旧版本存下来的端点列表。 */
        fun ofEndpoint(url: String): DohProvider? = entries.firstOrNull { it.endpoint == url }
    }
}

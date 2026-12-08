package com.nekotoon.app.ui.settings

/**
 * 设置页的二级页。
 *
 * 每一项对应一个独立页面：设置主页只保留「标题 + 当前值 + 右尖括号」的入口行。
 *
 * [id] 参与路由，修改属于破坏性变更 —— 旧的路由字符串将无法匹配，
 * `fromId()` 返回 `null` 导致页面留白。
 */
enum class SettingsSection(val id: String, val title: String) {
    /** 深浅模式、配色来源、种子色、字体与底栏交互。 */
    THEME("theme", "外观"),

    /** 官方站点账号详情与额度管理。 */
    ACCOUNT("account", "账号"),

    /** 编辑官方账号个人资料（头像、昵称、签名、性别）。 */
    EDIT_PROFILE("edit-profile", "编辑资料"),

    /** 阅读默认值、默认打开页面与搜索历史保留条数。 */
    READER("reader", "阅读与浏览"),

    /** 启动密码。从「隐私与安全」进入。 */
    APP_LOCK("app-lock", "启动密码"),

    /** 启动时的代理检测门禁。从「隐私与安全」进入。 */
    PROXY_GUARD("proxy-guard", "代理检测"),

    /** 显示级别、最近任务隐藏、禁止截图，以及启动密码与代理检测入口。 */
    PRIVACY("privacy", "隐私与安全"),

    /** 关于：应用标识与版本、更新入口、项目链接。 */
    ABOUT("about", "关于"),

    /** DoH、接口线路与图片线路。 */
    LINES("lines", "网络与线路"),

    /** 存储占用、缓存上限、清除缓存、下载位置入口与下载进度通知。 */
    STORAGE("storage", "存储与下载"),

    /** 下载内容的存放位置。 */
    DOWNLOAD_LOCATION("download-location", "下载位置"),

    /** 将收藏、分组与作品元数据备份到用户自建的 WebDAV 服务器。 */
    WEBDAV("webdav", "WebDAV 备份"),

    /**
     * 从服务器选择一份备份恢复。
     *
     * ⚠️ 不提供「恢复最新一份」的快捷路径。恢复会向本地写入数据，不应由误触触发，
     * 选择权必须留给用户。
     */
    WEBDAV_RESTORE("webdav-restore", "选择备份"),

    /**
     * 在服务器上选择存放备份的文件夹。
     *
     * 属独立路由，但界面上只能从备份页进入：入口地址与文件夹之间不存在通用切分点，
     * 用户的文件夹得从服务器上点出来，而点选前需先有一个可连接的入口地址。
     *
     * ⚠️ **只列入口地址下的第一层**，不做逐层下钻 —— 本页存进 `folder` 的就是一个
     * 单层目录名（或空串 = 直接用入口地址）。
     */
    WEBDAV_FOLDER("webdav-folder", "选择文件夹"),

    /**
     * 开源许可：本应用自己的协议，加上内置字体与全部第三方组件的授权说明。
     *
     * 字体是 OFL 1.1 授权下的**修改版**（子集 + 改名），OFL 要求随分发保留版权声明
     * 与协议全文；依赖那批是 Apache-2.0 / MIT，同样要求随二进制附上许可副本 ——
     * 而 `app/build.gradle.kts` 把 `META-INF/LICENSE*` 排除在 APK 之外，所以这一页
     * 是唯一的出口。字体从哪来、为什么改名，见 `artwork/build_font.py`。
     */
    LICENSE("license", "开源许可"),

    /** 崩溃与严重错误的本地记录。写入点在 `data/log/ErrorLog`。 */
    ERROR_LOG("error-log", "错误日志"),
    ;

    companion object {
        fun fromId(id: String?): SettingsSection? = entries.firstOrNull { it.id == id }
    }
}

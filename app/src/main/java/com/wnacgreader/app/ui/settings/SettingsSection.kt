package com.wnacgreader.app.ui.settings

/**
 * 设置页的二级页。
 *
 * 每一项都对应一个独立页面 —— 主页面只留「标题 + 当前值 + 右尖括号」的入口行。
 * 之前五项全部裸露在一串长滚动里，既看不出有哪些设置，也不知道当前选的是什么。
 *
 * [id] 用在路由里，所以**改了就是破坏性变更**（旧的路由字符串会对不上）。
 */
enum class SettingsSection(val id: String, val title: String) {
    THEME("theme", "配色"),
    WORK_MODE("work-mode", "显示级别"),
    PRIVACY("privacy", "隐私"),
    /**
     * 启动密码。
     *
     * ⚠️ 它是「隐私」**组**里的一个**一级入口**，和 [PRIVACY] 平级 ——
     * 不塞在隐私页里面。隐私页现在只有「隐藏内容于最近任务」一项，
     * 而设置主页那组的语义是「按主题分组」，不是「一个二级页只能有一个成员」。
     */
    APP_LOCK("app-lock", "启动密码"),
    /**
     * 启动时的代理检测门禁。
     *
     * 和 [APP_LOCK] 一样是「隐私」**组**里的一个一级入口，不塞进 [PRIVACY] 页里 ——
     * 同一条理由：主页那一组是按主题分组，不是「一个二级页只能有一个成员」。
     */
    PROXY_GUARD("proxy-guard", "代理检测"),
    /**
     * 接口线路 + 图片线路合成的一页。
     *
     * ⚠️ 原来它们是 `api-lines` / `img-lines` 两个 id，**已经删掉**。
     * `id` 进路由，旧 id 会让 `fromId()` 返回 null（页面留白）—— 但那只影响导航栈里的
     * 瞬时值，不持久化，所以没有实际破坏。
     */
    LINES("lines", "切换线路"),
    DOH("doh", "DoH 端点"),
    /** 存储占用、缓存上限、清缓存。归在设置主页的「存储」组里，独占一组。 */
    STORAGE("storage", "存储管理"),
    /**
     * 下载内容存哪儿。
     *
     * ⚠️ 和 [STORAGE] 同属设置主页的「存储」**组**，但**不是**它的二级页 ——
     * 存储管理是只读诊断页，而这里要在运行中改路径、要弹确认框、要显示一个
     * 可能失败要重试的迁移。同一组可以有两个成员，同 [APP_LOCK] / [PROXY_GUARD]。
     *
     * 排序上放在 [STORAGE] **之前**：「内容存在哪」比「缓存上限多少」更靠前。
     */
    DOWNLOAD_LOCATION("download-location", "下载位置"),
    ;

    companion object {
        fun fromId(id: String?): SettingsSection? = entries.firstOrNull { it.id == id }
    }
}

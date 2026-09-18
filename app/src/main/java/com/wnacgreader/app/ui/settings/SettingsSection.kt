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
    API_LINES("api-lines", "接口线路"),
    IMG_LINES("img-lines", "图片线路"),
    DOH("doh", "DoH 端点"),
    ;

    companion object {
        fun fromId(id: String?): SettingsSection? = entries.firstOrNull { it.id == id }
    }
}

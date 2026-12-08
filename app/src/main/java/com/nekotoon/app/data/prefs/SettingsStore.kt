package com.nekotoon.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nekotoon.app.data.net.CnDirectPrefs
import com.nekotoon.app.data.net.CnDirectSnapshot
import com.nekotoon.app.data.net.DohProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * 图片磁盘缓存的默认上限。
 *
 * ⚠️ **这个数字不许改**：它等于 [SettingsStore] 之前那个硬编码常量
 * （`AppContainer.DISK_CACHE_BYTES = 256 MiB`）。改小会让已经在用的人下次启动时
 * 被无声地砍掉一部分缓存，改大则让所有没动过设置的人凭空多占空间 ——
 * 两种都不是"改个默认值"该有的效果。要调就加档位，不要动这个默认。
 */
internal const val MIN_CACHE_LIMIT_MB = 128
internal const val DEFAULT_CACHE_LIMIT_MB = 256
internal const val MAX_CACHE_LIMIT_MB = 1024

/**
 * 阅读模式。三种模式**共享同一个页索引**，切换时位置保持。
 *
 * 三段和官方一致 —— 它的分段控件就是
 * `['vertical','下拉'] ['single','單頁'] ['double','雙頁']`。
 */
enum class ReaderMode {
    /** 上下连续滚动。 */
    VERTICAL,

    /** 左右翻页，一屏一页。 */
    SINGLE,

    /**
     * 左右翻页，一屏两页（跨页）。
     *
     * ⚠️ **首屏独占**：第 1 页单独一屏（当封面用），之后才是 2-3、4-5…
     * 换算见 `ui/reader/PageSpread.kt`。
     */
    DOUBLE,
}

/**
 * 存量的模式字符串 → [ReaderMode]。
 *
 * ⚠️ `HORIZONTAL` 是**旧名字**（那时只有上下滚动 / 左右翻页两态）。改名成 `SINGLE`
 * 之后，直接 `runCatching { valueOf(raw) }.getOrDefault(VERTICAL)` 会把老用户的
 * 偏好**静默重置成上下滚动** —— 用户没动过设置，阅读方式却变了。所以显式迁移。
 *
 * 抽成纯函数是为了能在 JVM 单测里钉住这条迁移（`SettingsStore` 本身要 Context，测不了）。
 */
fun parseReaderMode(raw: String?): ReaderMode = when (raw) {
    ReaderMode.VERTICAL.name -> ReaderMode.VERTICAL
    ReaderMode.SINGLE.name -> ReaderMode.SINGLE
    ReaderMode.DOUBLE.name -> ReaderMode.DOUBLE
    // 旧值。**不要删** —— 存量设备上就是这个字符串。
    "HORIZONTAL" -> ReaderMode.SINGLE
    else -> ReaderMode.VERTICAL
}

/**
 * 左右翻页的方向。[LTR] 从左往右（默认），[RTL] 从右往左 —— 日漫的读法。
 *
 * 只对 [ReaderMode.SINGLE] / [ReaderMode.DOUBLE] 有意义：上下滚动没有左右之分。
 */
enum class ReaderDirection { LTR, RTL }

/** [ReaderDirection] 的字符串还原。读不回来一律落 [ReaderDirection.LTR]。 */
fun parseReaderDirection(raw: String?): ReaderDirection =
    if (raw == ReaderDirection.RTL.name) ReaderDirection.RTL else ReaderDirection.LTR

/**
 * 自动模式的速度。单位是**秒 / 屏** —— 纵向模式一屏 = 一个视口，单页 / 双页一屏 = 一页。
 *
 * 用「秒」而不是「像素 / 秒」：前者与屏幕尺寸、密度、图幅都无关，换台设备手感一致，
 * 也才可能在 JVM 单测里钉住。
 */
enum class AutoSpeed(val label: String, val secondsPerScreen: Int) {
    SLOW("慢", 20),
    NORMAL("中", 12),
    FAST("快", 8),
}

/** [AutoSpeed] 的字符串还原。读不回来一律落 [AutoSpeed.NORMAL]。 */
fun parseAutoSpeed(raw: String?): AutoSpeed =
    AutoSpeed.entries.firstOrNull { it.name == raw } ?: AutoSpeed.NORMAL

/**
 * 冷启动时默认打开的那一页。
 *
 * ⚠️ [key] 必须与 `ui/nav/AppNav.kt` 里 `TABS` 元素的 `key` 一致 —— 那边是靠它把
 * 设置项映射回 pager 下标的。刻意**不含「设置」**：把设置页当启动页没有意义。
 */
enum class StartTab(val key: String, val label: String) {
    HOME("home", "首页"),
    SHELF("shelf", "书架"),
    DOWNLOADS("downloads", "下载"),
}

/** [StartTab] 的字符串还原。读不回来一律落 [StartTab.HOME]。 */
fun parseStartTab(raw: String?): StartTab =
    StartTab.entries.firstOrNull { it.key == raw } ?: StartTab.HOME

/**
 * 作品列表的呈现方式。
 *
 * [GRID] = 封面网格（默认），[LIST] = 一行一条的详细列表。
 * 两者数据完全一样，只是信息密度不同 —— 列表行能多塞页数 / 评论 / 收藏 / 时间。
 */
enum class AlbumViewMode { GRID, LIST }

/**
 * 配色模式。
 *
 * ⚠️ [LIGHT] / [DARK] 是**应用内覆盖**，会盖掉系统设置。
 * 所以状态栏图标的明暗也要跟着手动翻，否则会出现「深色界面配深色图标」
 * 看不见的情况 —— 见 `MainActivity` 里的 `enableEdgeToEdge`。
 */
enum class ThemeMode { SYSTEM, DARK, LIGHT }

/**
 * 配色的**来源**。
 *
 * ⚠️ 与 [ThemeMode]（深浅）是两件正交的事：来源决定「色相从哪来」，
 * 模式决定「用明还是暗」，两者可任意组合。
 */
enum class ThemeSource {
    /**
     * 跟随系统取色（Material You，取自壁纸）。
     *
     * ⚠️ **仅 Android 12（API 31）及以上存在**。以下版本回落到 [DEFAULT_THEME_SEED_ARGB]，
     * 不回落到 M3 的紫色基线 —— 那会让低版本机器上的 App 变成一个和本项目毫无关系的颜色。
     */
    SYSTEM,

    /** 用户自选种子色 + 配色风格。**默认值**，保证 App 的辨识度不被壁纸接管。 */
    CUSTOM,
}

/** 色彩规范版本，映射到 MaterialKolor 的 `ColorSpec.SpecVersion`。 */
enum class ThemeColorSpec(val label: String) {
    SPEC_2021("2021 经典"),
    SPEC_2025("2025 现代"),
}

/** [ThemeColorSpec] 的字符串还原。默认 [ThemeColorSpec.SPEC_2025]。 */
fun parseThemeColorSpec(raw: String?): ThemeColorSpec =
    ThemeColorSpec.entries.firstOrNull { it.name == raw } ?: ThemeColorSpec.SPEC_2025

/**
 * 默认种子色 `#528AD2`。改造前那个固定强调色，保证「没动过设置」的观感不变。
 *
 * ⚠️ 全项目只此一份（`ui/theme/Palette.kt` 的 `DefaultSeedArgb` 引用它）。
 */
const val DEFAULT_THEME_SEED_ARGB: Int = 0xFF528AD2.toInt()

/** 默认配色风格，对应 `PaletteStyle.TonalSpot`。存的是枚举的 `name`。 */
const val DEFAULT_THEME_STYLE: String = "TonalSpot"

/**
 * 液态玻璃的两个强度默认值与取值范围。**照抄 AVBox 的 `LiquidGlassState`**，
 * 不自己调 —— 那两个数字（以及 0~40 / 0~30 这两条范围）是参照实现调出来的手感。
 *
 * 开关本身默认**关**：玻璃每帧要离屏录制源层并跑一遍 AGSL 折射 shader，
 * 代价只应该由愿意承担的用户付。
 */
const val DEFAULT_GLASS_BLUR_DP: Float = 20f
const val DEFAULT_GLASS_DISTORTION_DP: Float = 30f
val GLASS_BLUR_RANGE: ClosedFloatingPointRange<Float> = 0f..40f
val GLASS_DISTORTION_RANGE: ClosedFloatingPointRange<Float> = 0f..30f

/**
 * 通透度：玻璃**体**的浓淡。`0.5` 是**数学恒等点** —— AVBox 有单测锁死这一点，
 * 所以加上这一维之后，默认档的观感逐像素不变。
 *
 * ⚠️ 与上面那两个「调出来的手感」不同：AVBox 自己的文档承认它的两个补偿系数
 * （亮度 0.24、对比 0.5）**没有实测依据**（见 `AVBox/skill/history/features.md`）。
 * 只是有出处而已，别按「参照实现调好的数字」对待。
 */
const val DEFAULT_GLASS_TRANSLUCENCY: Float = 0.5f
val GLASS_TRANSLUCENCY_RANGE: ClosedFloatingPointRange<Float> = 0f..1f

/**
 * 方向性高光的**作用范围**。两档都是**开关型的语义**，但两边的名字必须都写出来 ——
 * 「关」到底等于什么（回到上下对称）光看一个开关读不出来。
 *
 * 高光的强度与角度是按 **≥48dp** 的面调的（AVBox 的原值），而本项目的玻璃壳普遍 32dp ——
 * 那里环宽只剩约 1px、受光段只占环上约 1/4 周，方向读不出来，只会比别处亮一点。
 * 所以默认（[LARGE_ONLY]）只给有源层，它们恰好都 ≥48dp。
 *
 * @param label 分段控件上的那段字。
 * @param hint 设置行下方的说明。**跟着当前选中的档走** —— 两档的差别光看 `label`
 *   读不出来（尤其「大面」是个简写），所以每一档各写一句「选了它会怎样」。
 */
enum class GlassHighlight(val label: String, val hint: String) {
    /** 全 App 上下**对称**的高光（方向光进来之前的样子）。 */
    SYMMETRIC("对称", "上下对称，读起来是一圈镶边"),

    /** 只给有源层（底栏与阅读器两条栏），小件仍对称。**默认**。 */
    LARGE_ONLY("仅大面", "只有底栏与阅读器两条栏有方向光"),
}

/** [GlassHighlight] 的字符串还原。读不回来一律落 [GlassHighlight.LARGE_ONLY]。 */
fun parseGlassHighlight(raw: String?): GlassHighlight =
    GlassHighlight.entries.firstOrNull { it.name == raw } ?: GlassHighlight.LARGE_ONLY

/**
 * 旧版「预设色板 id」→（种子色, 风格名）。
 *
 * ⚠️ **不要删**。改造前主题只有 7 套固定色板，存量设备的 DataStore 里存的是
 * `blue` / `teal` / … 这样的 id；新版存的是种子色。不做这层映射的话，老用户升级后
 * 会被静默拉回默认蓝 —— 他没动过设置，颜色却变了。
 *
 * 色值与风格逐条取自改造前的 `AppPalettes.All`，不得改动。
 * ⚠️ 「中性」必须带 `Neutral` 风格：用 `TonalSpot` 会把彩度归一化，派生出的 primary
 * 与默认蓝几乎一致（#31628D vs #3C608F），用户会以为切换没生效。
 */
internal val LEGACY_PALETTE_SEEDS: Map<String, Pair<Int, String>> = mapOf(
    "blue" to (0xFF528AD2.toInt() to "TonalSpot"),
    "teal" to (0xFF3F8F86.toInt() to "TonalSpot"),
    "green" to (0xFF4E8348.toInt() to "TonalSpot"),
    "purple" to (0xFF7A5FA8.toInt() to "TonalSpot"),
    "pink" to (0xFFB0527E.toInt() to "TonalSpot"),
    "orange" to (0xFFB26638.toInt() to "TonalSpot"),
    "graphite" to (0xFF5A6068.toInt() to "Neutral"),
)

/**
 * 解析种子色：**新键优先，其次旧色板 id，最后默认值**。
 *
 * 抽成纯函数是为了能在 JVM 单测里钉住这条迁移（`SettingsStore` 本身要 Context，测不了），
 * 与 [parseReaderMode] 同一做法。
 *
 * @param stored `THEME_SEED` 的值；`null` = 从未存过（旧版本或全新安装）。
 * @param legacyPaletteId `THEME_PALETTE` 的值，改造前的色板 id。
 */
fun resolveThemeSeed(stored: Int?, legacyPaletteId: String?): Int =
    stored ?: LEGACY_PALETTE_SEEDS[legacyPaletteId]?.first ?: DEFAULT_THEME_SEED_ARGB

/** 解析配色风格名。规则同 [resolveThemeSeed]。 */
fun resolveThemeStyle(stored: String?, legacyPaletteId: String?): String =
    stored?.takeIf { it.isNotBlank() }
        ?: LEGACY_PALETTE_SEEDS[legacyPaletteId]?.second
        ?: DEFAULT_THEME_STYLE

/**
 * 工作场合模式 —— 防止在工位等公共场合暴露 18+ 内容。
 *
 * ⚠️ [MOSAIC] 只糊**渲染结果**，原图**仍然会被下载并写进 Coil 的磁盘缓存**。
 * 如果顾虑是「这台设备上不该留下这类内容」，必须用 [NO_IMAGES]。
 */
enum class WorkMode {
    /** 正常显示 */
    OFF,

    /** 图片解码到极小尺寸再放大 —— 信息被真正销毁，不可逆；标题脱敏 */
    MOSAIC,

    /** 完全不发图片请求，只显示页码占位；标题脱敏。最安全 */
    NO_IMAGES,
}

/**
 * 用 DataStore 而不是 Room 存设置 —— 这里全是标量，
 * Room 会拖进 KSP 注解处理，等 Phase 4 真正需要书架时再引入。
 */
class SettingsStore(
    private val context: Context,
    private val json: Json,
) {

    private object Keys {
        val SELECTED_LINE = stringPreferencesKey("selected_line")
        val KNOWN_LINES = stringPreferencesKey("known_lines")
        val IMG_DOMAINS = stringPreferencesKey("img_domains")
        val PINNED_IMG_DOMAIN = stringPreferencesKey("pinned_img_domain")
        val LAST_COVER_SAMPLE = stringPreferencesKey("last_cover_sample")
        val API_DEVICE_ID = stringPreferencesKey("api_device_id_v1")
        val DOH_ENDPOINTS = stringPreferencesKey("doh_endpoints")
        val DOH_PROVIDER = stringPreferencesKey("doh_provider")
        val READER_MODE = stringPreferencesKey("reader_mode")
        val READER_DIRECTION = stringPreferencesKey("reader_direction")
        val READER_AUTO_SPEED = stringPreferencesKey("reader_auto_speed")
        val START_TAB = stringPreferencesKey("start_tab")
        val IMAGE_ADJUST = stringPreferencesKey("reader_image_adjust")
        val MTR_CONFIG = stringPreferencesKey("mtr_cfg")
        val MCOLOR_CONFIG = booleanPreferencesKey("mcolor_cfg_on")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val THEME_SOURCE = stringPreferencesKey("theme_source")
        val THEME_SEED = intPreferencesKey("theme_seed")
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val THEME_COLOR_SPEC = stringPreferencesKey("theme_color_spec")
        val THEME_CUSTOM_SEEDS = stringPreferencesKey("theme_custom_seeds")
        val LIQUID_GLASS = booleanPreferencesKey("liquid_glass")
        val LIQUID_GLASS_BLUR = floatPreferencesKey("liquid_glass_blur")
        val LIQUID_GLASS_DISTORTION = floatPreferencesKey("liquid_glass_distortion")
        val LIQUID_GLASS_TRANSLUCENCY = floatPreferencesKey("liquid_glass_translucency")
        val LIQUID_GLASS_HIGHLIGHT = stringPreferencesKey("liquid_glass_highlight")
        val LIQUID_GLASS_DISPERSION = booleanPreferencesKey("liquid_glass_dispersion")
        val HIGH_SPEED = booleanPreferencesKey("high_speed")
        val READER_ZOOM = booleanPreferencesKey("reader_zoom")
        val READER_VOLUME_KEY = booleanPreferencesKey("reader_volume_key")
        val WORK_MODE = stringPreferencesKey("work_mode")
        val WORK_MODE_ASKED = booleanPreferencesKey("work_mode_asked")
        val BROWSE_VIEW_MODE = stringPreferencesKey("browse_view_mode")
        val RANKING_VIEW_MODE = stringPreferencesKey("ranking_view_mode")
        val SEARCH_VIEW_MODE = stringPreferencesKey("search_view_mode")
        val SHELF_VIEW_MODE = stringPreferencesKey("shelf_view_mode")
        val UPLOADER_VIEW_MODE = stringPreferencesKey("uploader_view_mode")
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
        val SEARCH_HISTORY_LIMIT = stringPreferencesKey("search_history_limit")
        val HIDE_RECENTS = booleanPreferencesKey("hide_recents")
        val BLOCK_SCREENSHOTS = booleanPreferencesKey("block_screenshots")
        val PROXY_GUARD = booleanPreferencesKey("proxy_guard")
        val BUNDLED_FONT = booleanPreferencesKey("bundled_font")
        val CHROME_AUTO_HIDE = booleanPreferencesKey("chrome_auto_hide")
        val IMMERSIVE_VIEW = booleanPreferencesKey("immersive_view")
        val CACHE_LIMIT_MB = intPreferencesKey("cache_limit_mb")
        val DOWNLOAD_TREE_URI = stringPreferencesKey("download_tree_uri")
        val DOWNLOAD_MIGRATION = stringPreferencesKey("download_migration")
        val UPDATE_AUTO_CHECK = booleanPreferencesKey("update_auto_check")
        val UPDATE_SNOOZE_UNTIL = longPreferencesKey("update_snooze_until")
        val UPDATE_SKIPPED_VERSION = stringPreferencesKey("update_skipped_version")
        val CN_DIRECT_PREFS = stringPreferencesKey("cn_direct_prefs")
        val CN_DIRECT_SNAPSHOT = stringPreferencesKey("cn_direct_snapshot")
    }

    /** 探测过的线路（含 RTT），按快慢排序。 */
    @Serializable
    data class LineRecord(val baseUrl: String, val rttMs: Long? = null)

    /**
     * 用户**手动固定**的线路；`null` = 自动择优。
     *
     * ⚠️ 与 [knownLines] 里记的 RTT 不同，这是**用户意图**，不该被自动探测覆盖 ——
     * `LineManager.refresh()` 只在固定线路确实不可达时才清掉它。
     */
    val selectedLine: Flow<String?> =
        context.dataStore.data.map { it[Keys.SELECTED_LINE] }

    val knownLines: Flow<List<LineRecord>> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.KNOWN_LINES]?.let { raw ->
                runCatching { json.decodeFromString<List<LineRecord>>(raw) }.getOrNull()
            }.orEmpty()
        }

    val imgDomains: Flow<List<String>> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.IMG_DOMAINS]?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        }

    /** 用户手动固定的图片裸域名；`null` = 按延迟自动排序。 */
    val pinnedImgDomain: Flow<String?> =
        context.dataStore.data.map { it[Keys.PINNED_IMG_DOMAIN] }

    /**
     * 最近一次见到的**原始**封面 URL（`//img*.wnacg.download/...`，不含 verify）。
     *
     * 用途只有一个：给图片域名测速提供样本 —— `domains.img` 是裸域名，
     * 必须拼 `{sub}.{裸域名}` 才是可用 host，而 subdomain 只能从真实图片 URL 得知。
     * ⚠️ 它**不是**用来加载图片的（那是 NXDOMAIN），别拿去喂 Coil。
     */
    val lastCoverSample: Flow<String?> =
        context.dataStore.data.map { it[Keys.LAST_COVER_SAMPLE] }

    /**
     * 接口签名用的设备号（沿用官方存储 key `api_device_id_v1`）。
     *
     * 握手签名里必须带它，换了它 token 就换一套。**只由 [com.nekotoon.app.data.net.ApiSigner]
     * 在首次请求时生成并读取一次**，界面上没有入口。
     */
    val apiDeviceId: Flow<String?> =
        context.dataStore.data.map { it[Keys.API_DEVICE_ID] }

    suspend fun setApiDeviceId(id: String) = edit { it[Keys.API_DEVICE_ID] = id }

    /**
     * DoH 服务商。五项固定单选，见 [DohProvider]。
     *
     * ⚠️ 没存过时回落到 [DohProvider.DEFAULT]。「没读过」和「选了关」必须由这里区分，
     * 否则界面会先显示「关」再跳到默认值。
     *
     * 旧版本存的是 `dohEndpoints`（逗号拼接、可增删）。读到旧 key 时按第一条地址反查服务商，
     * 反查不到（用户当年手敲的）就落回默认值；写入新值时清掉旧 key。
     */
    val dohProvider: Flow<DohProvider> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.DOH_PROVIDER]
                ?.let { name -> DohProvider.entries.firstOrNull { it.name == name } }
                ?: prefs[Keys.DOH_ENDPOINTS]
                    ?.substringBefore(',')
                    ?.takeIf { it.isNotBlank() }
                    ?.let { DohProvider.ofEndpoint(it) }
                ?: DohProvider.DEFAULT
        }

    /**
     * 阅读方式的**默认值**。写入者只有设置页。
     *
     * ⚠️ 阅读器弹层里改的那一次**只在本次阅读内有效**，不写回这里 —— 用户要永久改，
     * 得去「设置 → 阅读设置」。
     */
    val readerMode: Flow<ReaderMode> =
        context.dataStore.data.map { prefs -> parseReaderMode(prefs[Keys.READER_MODE]) }

    /** 左右翻页方向的**默认值**。同 [readerMode]，阅读器内的改动不写回。 */
    val readerDirection: Flow<ReaderDirection> =
        context.dataStore.data.map { prefs -> parseReaderDirection(prefs[Keys.READER_DIRECTION]) }

    /** 自动滚动速度的**默认值**。同 [readerMode]，阅读器内的改动不写回。 */
    val readerAutoSpeed: Flow<AutoSpeed> =
        context.dataStore.data.map { prefs -> parseAutoSpeed(prefs[Keys.READER_AUTO_SPEED]) }

    /** 冷启动默认打开的 tab。同 [readerMode]，改它只影响下一次冷启动。 */
    val startTab: Flow<StartTab> =
        context.dataStore.data.map { prefs -> parseStartTab(prefs[Keys.START_TAB]) }

    /**
     * 阅读器的画面调节（灰度 / 饱和度 / 亮度 / 对比度）。
     *
     * 一条 JSON 而不是四个 `floatPreferencesKey`：「重置」是一次整体回到默认，
     * 存成一个整体才不会有「改了灰度、重置时漏掉饱和度」这类状态。
     * 解码失败退回默认值 —— 默认值是不施加任何滤镜，安全的一侧。
     */
    val imageAdjust: Flow<ImageAdjust> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.IMAGE_ADJUST]
                ?.let { raw -> runCatching { json.decodeFromString<ImageAdjust>(raw) }.getOrNull() }
                ?: ImageAdjust()
        }

    /** AI 翻译配置（对齐官方 `mtr_cfg`）。解码失败回落默认配置。 */
    val mtrConfig: Flow<MtrConfig> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.MTR_CONFIG]
                ?.let { raw -> runCatching { json.decodeFromString<MtrConfig>(raw).clamped() }.getOrNull() }
                ?: MtrConfig()
        }

    suspend fun setMtrConfig(config: MtrConfig) = edit { prefs ->
        val clean = config.clamped()
        if (clean.isDefault) {
            prefs.remove(Keys.MTR_CONFIG)
        } else {
            prefs[Keys.MTR_CONFIG] = json.encodeToString(clean)
        }
    }

    /** AI 上色开关（对齐官方 `mcolor_cfg`，仅落盘开关，默认关）。 */
    val mcolorConfig: Flow<McolorConfig> =
        context.dataStore.data.map { prefs ->
            McolorConfig(on = prefs[Keys.MCOLOR_CONFIG] ?: false)
        }

    suspend fun setMcolorOn(enabled: Boolean) = edit { prefs ->
        if (!enabled) prefs.remove(Keys.MCOLOR_CONFIG) else prefs[Keys.MCOLOR_CONFIG] = true
    }

    /** 配色模式，默认跟随系统。 */
    val themeMode: Flow<ThemeMode> =
        context.dataStore.data.map { prefs ->
            runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE].orEmpty()) }
                .getOrDefault(ThemeMode.SYSTEM)
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        mirror(mode = mode.name)
        edit { it[Keys.THEME_MODE] = mode.name }
    }

    /** 配色来源。默认 [ThemeSource.SYSTEM]（自动取色 / 莫奈取色）。 */
    val themeSource: Flow<ThemeSource> =
        context.dataStore.data.map { prefs ->
            runCatching { ThemeSource.valueOf(prefs[Keys.THEME_SOURCE].orEmpty()) }
                .getOrDefault(ThemeSource.SYSTEM)
        }

    suspend fun setThemeSource(source: ThemeSource) {
        mirror(source = source.name)
        edit { it[Keys.THEME_SOURCE] = source.name }
    }

    /**
     * 自定义配色的种子色（ARGB）。
     *
     * ⚠️ 读取时会**就地迁移**改造前的色板 id（见 [resolveThemeSeed]）：不写回，
     * 每次读都算一遍。这样老用户即使一直不进主题页，颜色也不会变。
     */
    val themeSeed: Flow<Int> =
        context.dataStore.data.map { prefs ->
            resolveThemeSeed(prefs[Keys.THEME_SEED], prefs[Keys.THEME_PALETTE])
        }

    suspend fun setThemeSeed(argb: Int) {
        mirror(seed = argb)
        edit { it[Keys.THEME_SEED] = argb }
    }

    /** 配色风格名（`PaletteStyle.name`）。迁移规则同 [themeSeed]。 */
    val themeStyle: Flow<String> =
        context.dataStore.data.map { prefs ->
            resolveThemeStyle(prefs[Keys.THEME_STYLE], prefs[Keys.THEME_PALETTE])
        }

    suspend fun setThemeStyle(name: String) {
        mirror(style = name)
        edit { it[Keys.THEME_STYLE] = name }
    }

    /** 色彩规范版本。默认 [ThemeColorSpec.SPEC_2025]。 */
    val themeColorSpec: Flow<ThemeColorSpec> =
        context.dataStore.data.map { prefs -> parseThemeColorSpec(prefs[Keys.THEME_COLOR_SPEC]) }

    suspend fun setThemeColorSpec(spec: ThemeColorSpec) {
        mirror(colorSpec = spec.name)
        edit {
            if (spec == ThemeColorSpec.SPEC_2025) {
                it.remove(Keys.THEME_COLOR_SPEC)
            } else {
                it[Keys.THEME_COLOR_SPEC] = spec.name
            }
        }
    }

    /** 用户通过「+」添加的自定义颜色预设列表（ARGB 列表）。 */
    val customThemeSeeds: Flow<List<Int>> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.THEME_CUSTOM_SEEDS]
                ?.split(',')
                ?.mapNotNull { it.toIntOrNull() }
                ?.distinct()
                .orEmpty()
        }

    suspend fun addCustomThemeSeed(argb: Int) {
        edit { prefs ->
            val current = prefs[Keys.THEME_CUSTOM_SEEDS]
                ?.split(',')
                ?.mapNotNull { it.toIntOrNull() }
                .orEmpty()
            val updated = (current + argb).distinct()
            prefs[Keys.THEME_CUSTOM_SEEDS] = updated.joinToString(",")
        }
    }

    suspend fun removeCustomThemeSeed(argb: Int) {
        edit { prefs ->
            val current = prefs[Keys.THEME_CUSTOM_SEEDS]
                ?.split(',')
                ?.mapNotNull { it.toIntOrNull() }
                .orEmpty()
            val updated = current.filterNot { it == argb }
            if (updated.isEmpty()) {
                prefs.remove(Keys.THEME_CUSTOM_SEEDS)
            } else {
                prefs[Keys.THEME_CUSTOM_SEEDS] = updated.joinToString(",")
            }
        }
    }

    // ---------- 液态玻璃 ----------

    /** 液态玻璃默认开启（薄晶默认参数）。 */
    val liquidGlass: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.LIQUID_GLASS] ?: true }

    suspend fun setLiquidGlass(enabled: Boolean) {
        mirror(glass = enabled)
        edit { it[Keys.LIQUID_GLASS] = enabled }
    }

    /** 模糊强度（dp）。越界值在读取时夹回范围，界面上只有滑杆一个写入口。 */
    val glassBlur: Flow<Float> =
        context.dataStore.data.map { prefs ->
            (prefs[Keys.LIQUID_GLASS_BLUR] ?: DEFAULT_GLASS_BLUR_DP)
                .coerceIn(GLASS_BLUR_RANGE)
        }

    suspend fun setGlassBlur(dp: Float) {
        mirror(glassBlur = dp)
        edit { it[Keys.LIQUID_GLASS_BLUR] = dp.coerceIn(GLASS_BLUR_RANGE) }
    }

    /** 折射强度（dp）。Android 13 以下没有折射，取值仍照存，升上去就能看到。 */
    val glassDistortion: Flow<Float> =
        context.dataStore.data.map { prefs ->
            (prefs[Keys.LIQUID_GLASS_DISTORTION] ?: DEFAULT_GLASS_DISTORTION_DP)
                .coerceIn(GLASS_DISTORTION_RANGE)
        }

    suspend fun setGlassDistortion(dp: Float) {
        mirror(glassDistortion = dp)
        edit { it[Keys.LIQUID_GLASS_DISTORTION] = dp.coerceIn(GLASS_DISTORTION_RANGE) }
    }

    /** 通透度（0~1）。`0.5` 是恒等点，见 [DEFAULT_GLASS_TRANSLUCENCY]。 */
    val glassTranslucency: Flow<Float> =
        context.dataStore.data.map { prefs ->
            (prefs[Keys.LIQUID_GLASS_TRANSLUCENCY] ?: DEFAULT_GLASS_TRANSLUCENCY)
                .coerceIn(GLASS_TRANSLUCENCY_RANGE)
        }

    suspend fun setGlassTranslucency(value: Float) {
        mirror(glassTranslucency = value)
        edit { it[Keys.LIQUID_GLASS_TRANSLUCENCY] = value.coerceIn(GLASS_TRANSLUCENCY_RANGE) }
    }

    /** 方向性高光的作用范围。见 [GlassHighlight] 的说明。 */
    val glassHighlight: Flow<GlassHighlight> =
        context.dataStore.data.map { prefs ->
            parseGlassHighlight(prefs[Keys.LIQUID_GLASS_HIGHLIGHT])
        }

    suspend fun setGlassHighlight(value: GlassHighlight) {
        mirror(glassHighlight = value)
        edit { it[Keys.LIQUID_GLASS_HIGHLIGHT] = value.name }
    }

    /**
     * 玻璃边缘的色散（彩色描边），默认**关**。
     *
     * AVBox 那边默认**开**，本项目取反：它是整条效果链里最贵的一处 —— 相对普通折射是
     * 7 倍纹理采样，而且用的是**另一个 shader key**（首次绘制要现场编译），收益只是边缘
     * 一道很淡的色边。按本项目「代价只应该由主动打开它的用户付」那条，这一档得自己开。
     */
    val glassDispersion: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.LIQUID_GLASS_DISPERSION] ?: false }

    suspend fun setGlassDispersion(enabled: Boolean) {
        mirror(glassDispersion = enabled)
        edit { it[Keys.LIQUID_GLASS_DISPERSION] = enabled }
    }

    /** 三个强度一次回到默认值（主题页的「恢复默认」）。不动总开关，也不动色散那个开关。 */
    suspend fun resetGlassStrength() {
        mirror(
            glassBlur = DEFAULT_GLASS_BLUR_DP,
            glassDistortion = DEFAULT_GLASS_DISTORTION_DP,
            glassTranslucency = DEFAULT_GLASS_TRANSLUCENCY,
        )
        edit {
            it[Keys.LIQUID_GLASS_BLUR] = DEFAULT_GLASS_BLUR_DP
            it[Keys.LIQUID_GLASS_DISTORTION] = DEFAULT_GLASS_DISTORTION_DP
            it[Keys.LIQUID_GLASS_TRANSLUCENCY] = DEFAULT_GLASS_TRANSLUCENCY
        }
    }

    // ---------- 内置字体 ----------

    /**
     * 界面是否用**打包进来的字体**，默认 `true`。
     *
     * 默认开是有意的：内置字体让版面不受用户装的第三方字体（拼音体那类）影响，
     * 而这正是把它打进来的全部理由。但它**不是**安全侧的强制项 ——
     * 关掉即跟随系统字体，选择权仍在用户手里。
     *
     * ⚠️ 与 [liquidGlass] 同样进同步镜像（见 [mirroredBundledFont]）：它决定冷启动
     * 第一帧用哪套字形，异步读会让关掉它的用户先看到一帧内置字体再跳走。
     */
    val bundledFont: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.BUNDLED_FONT] ?: true }

    suspend fun setBundledFont(enabled: Boolean) {
        mirror(bundledFont = enabled)
        edit { it[Keys.BUNDLED_FONT] = enabled }
    }

    /**
     * 主底栏是否**随滚动收起**，默认 `false`。
     *
     * 关着时行为与加这个功能之前完全一致。默认关的理由同 [liquidGlass] 与边缘色散 ——
     * 代价只由主动打开它的用户付：底栏是切 tab 的**唯一入口**，它藏起来时得先往回拉一下
     * 才能切。
     *
     * ⚠️ **不进同步镜像**。镜像只服务冷启动第一帧，而这一项在那时无所谓 ——
     * 首帧列表都在顶部，底栏本来就该显示，异步读到 `true` 也不会闪。
     */
    val chromeAutoHide: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.CHROME_AUTO_HIDE] ?: false }

    suspend fun setChromeAutoHide(enabled: Boolean) {
        edit { it[Keys.CHROME_AUTO_HIDE] = enabled }
    }

    /** 沉浸式视图（首页精选轮播 + 详情页全幅头图），默认关闭。写入同步镜像避免首帧跳变。 */
    val immersiveView: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.IMMERSIVE_VIEW] ?: false }

    suspend fun setImmersiveView(enabled: Boolean) {
        mirror(immersiveView = enabled)
        edit { it[Keys.IMMERSIVE_VIEW] = enabled }
    }

    // ---------- 主题的同步镜像 ----------

    /**
     * 主题相关选择的**同步**镜像，只为冷启动的**第一帧**服务 ——
     * 目前有三个消费者：窗口底色、液态玻璃、内置字体。
     *
     * ## 为什么需要它
     *
     * 窗口底色必须在 `setContent` **之前**设好（`Activity` 窗口创建 → Compose 画第一帧
     * 之间那几帧会露出 `windowBackground`）。而 DataStore 是异步 + Flow 的，
     * `onCreate` 里拿不到值 —— 用 `collectAsStateWithLifecycle(initialValue = 默认值)`
     * 的后果是：改过配色的用户，每次冷启动都会先闪一帧默认色再跳过去。
     *
     * `SharedPreferences` 的读取是同步的、且首次加载后由框架缓存在进程内存里，
     * 在 `onCreate` 里读的代价可以忽略。
     *
     * ## 为什么不做「读 DataStore 时回填镜像」
     *
     * 不需要：主题只能在本 App 内改，而每个 setter 都写了镜像（见 [mirror]），
     * 所以镜像在任何一次改动之后都是最新的。
     *
     * ⚠️ 首装 / 刚升级时镜像为空 —— 此时 [mirroredTheme] 会回落到**旧色板 id 的迁移结果**，
     * 与 [themeSeed] 同一套规则，所以不会闪错色。
     */
    private val themeMirror: android.content.SharedPreferences by lazy {
        context.getSharedPreferences("theme_mirror", Context.MODE_PRIVATE)
    }

    private fun mirror(
        mode: String? = null,
        source: String? = null,
        seed: Int? = null,
        style: String? = null,
        colorSpec: String? = null,
        glass: Boolean? = null,
        glassBlur: Float? = null,
        glassDistortion: Float? = null,
        glassTranslucency: Float? = null,
        glassHighlight: GlassHighlight? = null,
        glassDispersion: Boolean? = null,
        bundledFont: Boolean? = null,
        blockScreenshots: Boolean? = null,
        immersiveView: Boolean? = null,
    ) {
        themeMirror.edit().apply {
            mode?.let { putString(MIRROR_MODE, it) }
            source?.let { putString(MIRROR_SOURCE, it) }
            seed?.let { putInt(MIRROR_SEED, it) }
            style?.let { putString(MIRROR_STYLE, it) }
            colorSpec?.let { putString(MIRROR_COLOR_SPEC, it) }
            glass?.let { putBoolean(MIRROR_GLASS, it) }
            glassBlur?.let { putFloat(MIRROR_GLASS_BLUR, it) }
            glassDistortion?.let { putFloat(MIRROR_GLASS_DISTORTION, it) }
            glassTranslucency?.let { putFloat(MIRROR_GLASS_TRANSLUCENCY, it) }
            glassHighlight?.let { putString(MIRROR_GLASS_HIGHLIGHT, it.name) }
            glassDispersion?.let { putBoolean(MIRROR_GLASS_DISPERSION, it) }
            bundledFont?.let { putBoolean(MIRROR_BUNDLED_FONT, it) }
            blockScreenshots?.let { putBoolean(MIRROR_BLOCK_SCREENSHOTS, it) }
            immersiveView?.let { putBoolean(MIRROR_IMMERSIVE_VIEW, it) }
        }.apply()
    }

    /** 冷启动时同步读回的主题配置。 */
    data class MirroredTheme(
        val mode: ThemeMode,
        val source: ThemeSource,
        val seedArgb: Int,
        val styleName: String,
        val colorSpec: ThemeColorSpec,
    )

    fun mirroredTheme(): MirroredTheme {
        val mode = runCatching {
            ThemeMode.valueOf(themeMirror.getString(MIRROR_MODE, null).orEmpty())
        }.getOrDefault(ThemeMode.SYSTEM)

        val source = runCatching {
            ThemeSource.valueOf(themeMirror.getString(MIRROR_SOURCE, null).orEmpty())
        }.getOrDefault(ThemeSource.SYSTEM)

        val legacyId = themeMirror.getString(MIRROR_LEGACY_PALETTE, null)
        val seed = themeMirror.getInt(MIRROR_SEED, 0)
            .takeIf { it != 0 }
            .let { resolveThemeSeed(it, legacyId) }
        val style = resolveThemeStyle(themeMirror.getString(MIRROR_STYLE, null), legacyId)

        return MirroredTheme(
            mode = mode,
            source = source,
            seedArgb = seed,
            styleName = style,
            colorSpec = parseThemeColorSpec(themeMirror.getString(MIRROR_COLOR_SPEC, null)),
        )
    }

    /** 冷启动时同步读回的液态玻璃六元组。理由见 [liquidGlass] 的说明。 */
    data class MirroredGlass(
        val enabled: Boolean,
        val blurDp: Float,
        val distortionDp: Float,
        val translucency: Float,
        val highlight: GlassHighlight,
        val dispersion: Boolean,
    )

    fun mirroredGlass(): MirroredGlass = MirroredGlass(
        enabled = themeMirror.getBoolean(MIRROR_GLASS, true),
        blurDp = themeMirror.getFloat(MIRROR_GLASS_BLUR, DEFAULT_GLASS_BLUR_DP)
            .coerceIn(GLASS_BLUR_RANGE),
        distortionDp = themeMirror.getFloat(MIRROR_GLASS_DISTORTION, DEFAULT_GLASS_DISTORTION_DP)
            .coerceIn(GLASS_DISTORTION_RANGE),
        translucency = themeMirror.getFloat(MIRROR_GLASS_TRANSLUCENCY, DEFAULT_GLASS_TRANSLUCENCY)
            .coerceIn(GLASS_TRANSLUCENCY_RANGE),
        highlight = parseGlassHighlight(themeMirror.getString(MIRROR_GLASS_HIGHLIGHT, null)),
        dispersion = themeMirror.getBoolean(MIRROR_GLASS_DISPERSION, false),
    )

    /**
     * 同步读回「应用内置字体」。与 [mirroredGlass] 同一角色：它决定冷启动第一帧的字形，
     * 关掉它的用户异步读的话会先看到一帧内置字体再跳走。镜像为空时就是默认值（开）。
     */
    fun mirroredBundledFont(): Boolean = themeMirror.getBoolean(MIRROR_BUNDLED_FONT, true)

    /**
     * 同步读回「禁止截图」。与 [mirroredBundledFont] 同一角色，但理由更硬：`FLAG_SECURE`
     * 必须在窗口画出来**之前**挂上，而异步读会留下「起来后到 DataStore 发出值」这一小段
     * 不设防的窗口。镜像为空时就是默认值（关）。
     */
    fun mirroredBlockScreenshots(): Boolean = themeMirror.getBoolean(MIRROR_BLOCK_SCREENSHOTS, false)

    /** 同步读回「沉浸式视图」，避免冷启动首页首帧闪回默认布局。 */
    fun mirroredImmersiveView(): Boolean = themeMirror.getBoolean(MIRROR_IMMERSIVE_VIEW, false)

    private companion object {
        const val MIRROR_MODE = "mode"
        const val MIRROR_SOURCE = "source"
        const val MIRROR_SEED = "seed"
        const val MIRROR_STYLE = "style"
        const val MIRROR_COLOR_SPEC = "color_spec"
        const val MIRROR_GLASS = "glass"
        const val MIRROR_GLASS_BLUR = "glass_blur"
        const val MIRROR_GLASS_DISTORTION = "glass_distortion"
        const val MIRROR_GLASS_TRANSLUCENCY = "glass_translucency"
        const val MIRROR_GLASS_HIGHLIGHT = "glass_highlight"
        const val MIRROR_GLASS_DISPERSION = "glass_dispersion"
        const val MIRROR_BUNDLED_FONT = "bundled_font"
        const val MIRROR_BLOCK_SCREENSHOTS = "block_screenshots"
        const val MIRROR_IMMERSIVE_VIEW = "immersive_view"

        /** 旧版镜像里的色板 id 键。**不要改名** —— 存量设备上就是这个字符串。 */
        const val MIRROR_LEGACY_PALETTE = "palette"
    }

    /** 高速模式的**默认值**。同 [readerMode]，阅读器内的改动不写回。 */
    val highSpeed: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.HIGH_SPEED] ?: false }

    /**
     * 阅读器是否允许**手势缩放**（双指捏合 / 双击）。
     *
     * 默认 `true` —— 缩放是阅读器的常规能力，关掉它是给「总误触」的人留的出口。
     * 关掉之后那一页只剩滚动 / 翻页，点击分区（收起菜单）照常。
     */
    val readerZoom: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.READER_ZOOM] ?: true }

    suspend fun setReaderZoom(enabled: Boolean) = edit { it[Keys.READER_ZOOM] = enabled }

    /**
     * 阅读器里**音量键翻页**。
     *
     * 默认 `false` —— 开了之后音量键在阅读器内不再调音量，属「代价项」，同液态玻璃那一类默认关。
     * 幅度不给用户调：由阅读方式决定（上下滚动推一屏、单页翻一页、双页翻一屏）。
     */
    val readerVolumeKey: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.READER_VOLUME_KEY] ?: false }

    suspend fun setReaderVolumeKey(enabled: Boolean) = edit { it[Keys.READER_VOLUME_KEY] = enabled }

    /**
     * 当前工作场合模式。
     *
     * ⚠️ 读不到时**默认 [WorkMode.MOSAIC]** —— 宁可在私人场合糊一点，
     * 也不要在工位上先亮出一屏原图。
     */
    val workMode: Flow<WorkMode> =
        context.dataStore.data.map { prefs ->
            runCatching { WorkMode.valueOf(prefs[Keys.WORK_MODE].orEmpty()) }
                .getOrDefault(WorkMode.MOSAIC)
        }

    /** 首次启动的「是否在工作场合」是否已经问过。 */
    val workModeAsked: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.WORK_MODE_ASKED] ?: false }

    /**
     * 在「最近任务」（任务切换器）里隐藏本应用的内容。
     *
     * ⚠️ **读不到时默认 `true`** —— 和 [workMode] 默认 MOSAIC 是同一条原则：
     * 宁可多糊一层，也不要在用户没表态之前先把内容亮出去。
     *
     * 实现见 `MainActivity` —— 只有 **Android 13（API 33）及以上**才真的生效
     * （`Activity.setRecentsScreenshotEnabled`）。13 以下**刻意不做兜底**：
     * 唯一的手段是 `FLAG_SECURE`，而它会让用户连主动截屏都用不了。
     *
     * ⚠️ 与 [workMode] 是**两件事**，不要合并：workMode 管的是「App 在前台时渲染什么」，
     * 这个管的是「App 退到后台后系统那张快照里有什么」。workMode = NO_IMAGES 时
     * 后台卡片仍可能拍到标题和界面骨架。
     */
    val hideRecents: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.HIDE_RECENTS] ?: true }

    suspend fun setHideRecents(enabled: Boolean) = edit { it[Keys.HIDE_RECENTS] = enabled }

    /**
     * 禁止截图。开启后挂上 `FLAG_SECURE`，系统截屏、录屏与投屏一律拿到黑屏。
     *
     * ⚠️ **读不到时默认 `false`**，与 [hideRecents] 默认 `true` 相反 —— 这一项是**代价项**：
     * 开启后连用户自己按截屏键也拍不到画面（本应用的「保存图片 / 分享」不受影响，
     * 那是应用自己写文件，不走系统截屏）。同 [proxyGuard]，不替用户默认接受这份代价。
     *
     * ⚠️ 没有 API 门槛，全版本生效；Android 13 以下顺带把「最近任务」快照也变空白
     * （见 [hideRecents] 那条为什么刻意不做这个兜底）。实现见 `MainActivity`。
     */
    val blockScreenshots: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.BLOCK_SCREENSHOTS] ?: false }

    suspend fun setBlockScreenshots(enabled: Boolean) {
        mirror(blockScreenshots = enabled)
        edit { it[Keys.BLOCK_SCREENSHOTS] = enabled }
    }

    /**
     * 启动时检查系统有没有开代理 / VPN，没开就拦一道提醒。
     *
     * ⚠️ **读不到时默认 `false`（关闭）—— 这个默认值刻意【不是】安全侧**，
     * 和 [workMode] 默认 MOSAIC、[hideRecents] 默认 `true` 那条规矩相反。
     *
     * 理由是这是**用户明确选的 opt-in**：它是「提醒」而不是「内容遮盖」，
     * 拦下来会挡住整个应用，对不用代理的人是纯粹的打扰。后来者不要"顺手改成安全侧"——
     * 那会让升级上来的用户全部被一个他们没要求过的全屏提醒挡住。
     */
    val proxyGuard: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.PROXY_GUARD] ?: false }

    suspend fun setProxyGuard(enabled: Boolean) = edit { it[Keys.PROXY_GUARD] = enabled }

    // ---------- 检查更新 ----------

    /**
     * 冷启动时自动查一次 GitHub Releases。
     *
     * ⚠️ **默认 `true`**，这是**刻意偏离**上面 [proxyGuard] 那条「提醒类 opt-in 默认 false」
     * 的规矩。两条理由：更新提示对这个 App 是刚需（用户装的是一份手动下载的 APK，
     * 没有商店帮忙推），而这条请求**只打本项目自己的仓库**，不向任何第三方上报。
     * 后来者不要"顺手改成 false"——那会让绝大多数人永远看不到新版。
     */
    val autoCheckUpdate: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.UPDATE_AUTO_CHECK] ?: true }

    suspend fun setAutoCheckUpdate(enabled: Boolean) = edit { it[Keys.UPDATE_AUTO_CHECK] = enabled }

    /**
     * 「今日不再提醒」的抑制截止时间（本地时间戳，0 = 没抑制）。
     *
     * ⚠️ 它压的是**弹层**，不是**检查** —— 到了点仍然会去查，只是不弹。
     * 两者分开是有意的：「别打扰我」和「别发请求」是两回事。
     */
    val updateSnoozeUntil: Flow<Long> =
        context.dataStore.data.map { it[Keys.UPDATE_SNOOZE_UNTIL] ?: 0L }

    suspend fun setUpdateSnoozeUntil(at: Long) = edit { it[Keys.UPDATE_SNOOZE_UNTIL] = at }

    /**
     * 「跳过此版本」记下的版本号（空串 = 没跳过）。
     *
     * ⚠️ 只压制**自动**弹出的那一档；用户手动点版本号查到的结果**照常显示** ——
     * 他是主动问的，再拿旧的跳过记录把答案吞掉就成了骗人。
     */
    val updateSkippedVersion: Flow<String> =
        context.dataStore.data.map { it[Keys.UPDATE_SKIPPED_VERSION] ?: "" }

    suspend fun setUpdateSkippedVersion(version: String) =
        edit { it[Keys.UPDATE_SKIPPED_VERSION] = version }

    /**
     * 图片磁盘缓存的上限（MB）。
     *
     * ⚠️ **改了下次启动才生效。** Coil 的 `DiskCache.maxSize` 是 `val`、
     * 底层 `DiskLruCache.maxSize` 是 `private val`，运行时改不了；而 `ImageLoader`
     * 在 `AppContainer` 构造时就建好了（见那边的 `runBlocking`）。
     * **界面上必须写明这一点** —— 不写的话用户会以为设了没生效。
     */
    val cacheLimitMb: Flow<Int> =
        context.dataStore.data.map {
            (it[Keys.CACHE_LIMIT_MB] ?: DEFAULT_CACHE_LIMIT_MB)
                .coerceIn(MIN_CACHE_LIMIT_MB, MAX_CACHE_LIMIT_MB)
        }

    suspend fun setCacheLimitMb(mb: Int) = edit {
        it[Keys.CACHE_LIMIT_MB] = mb.coerceIn(MIN_CACHE_LIMIT_MB, MAX_CACHE_LIMIT_MB)
    }

    // ---- 下载位置 ----
    //
    // ⚠️ **两个值必须一起读**，所以合成一个 Flow。分两条流的话，界面会先看到
    // 「目录已经换过去了」再看到「迁移还在跑」—— 中间那一帧是在撒谎。

    /**
     * 下载内容存哪儿。
     *
     * - [treeUri] = `null` → 应用私有目录（**默认**）
     * - [treeUri] = 用户选的 SAF 目录树的 uri
     * - [migration] 非空 → 有一次迁移还没跑完（[treeUri] 这时**仍然是旧的**，见下）
     */
    data class DownloadLocationState(
        val treeUri: String? = null,
        val migration: PendingMigration? = null,
    )

    /**
     * 一次挂着（或跑着）的迁移。
     *
     * ⚠️ **`from`/`to` 必须一起读写**，所以存成**一条 JSON** 而不是两个 key ——
     * 「改了目标但忘了清源」那种中间态是没法从两个独立 key 里恢复的。
     */
    @Serializable
    data class PendingMigration(
        /** `null` = 源是应用私有目录。 */
        val fromTreeUri: String?,
        /** `null` = 目标是应用私有目录（用户点了「恢复默认」）。 */
        val toTreeUri: String?,
    )

    /**
     * ⚠️ **迁移成功之前 [DownloadLocationState.treeUri] 一个字都不改。**
     * 它必须是「当前实际在用的那个目录」—— 提前改掉的话，迁移中途一旦出问题，
     * 数据就在两个地方各一半，而应用以为自己只该看新的那个。
     *
     * ⚠️ 它在**应用数据**里，会跟着 Auto Backup 走到新机；而 SAF 的授权是按设备的，
     * 新机上会读到一个「有路径、没权限」的 uri。所以启动时必须校验一遍，
     * 不合法就回落私有目录。见 `DownloadLocation.seed`。
     */
    val downloadLocation: Flow<DownloadLocationState> =
        context.dataStore.data.map { prefs ->
            val migration = prefs[Keys.DOWNLOAD_MIGRATION]?.let { raw ->
                runCatching { json.decodeFromString<PendingMigration>(raw) }.getOrNull()
            }
            DownloadLocationState(treeUri = prefs[Keys.DOWNLOAD_TREE_URI], migration = migration)
        }

    /** `null` = 恢复默认（应用私有目录）。 */
    suspend fun setDownloadTreeUri(uri: String?) = edit {
        if (uri.isNullOrBlank()) it.remove(Keys.DOWNLOAD_TREE_URI) else it[Keys.DOWNLOAD_TREE_URI] = uri
    }

    suspend fun setPendingMigration(migration: PendingMigration) = edit {
        it[Keys.DOWNLOAD_MIGRATION] = json.encodeToString(migration)
    }

    /** 清 = **删 key**，同 [clearSearchHistory]。 */
    suspend fun clearPendingMigration() = edit { it.remove(Keys.DOWNLOAD_MIGRATION) }

    suspend fun setWorkMode(mode: WorkMode) = edit {
        it[Keys.WORK_MODE] = mode.name
        it[Keys.WORK_MODE_ASKED] = true
    }

    suspend fun setSelectedLine(baseUrl: String) = edit { it[Keys.SELECTED_LINE] = baseUrl }

    /** 解除固定，回到自动择优。 */
    suspend fun clearSelectedLine() = edit { it.remove(Keys.SELECTED_LINE) }

    suspend fun setPinnedImgDomain(domain: String?) = edit {
        if (domain.isNullOrBlank()) it.remove(Keys.PINNED_IMG_DOMAIN) else it[Keys.PINNED_IMG_DOMAIN] = domain
    }

    suspend fun setLastCoverSample(raw: String) = edit { it[Keys.LAST_COVER_SAMPLE] = raw }

    suspend fun setKnownLines(lines: List<LineRecord>) = edit {
        it[Keys.KNOWN_LINES] = json.encodeToString(lines)
    }

    suspend fun setImgDomains(domains: List<String>) = edit {
        it[Keys.IMG_DOMAINS] = domains.joinToString(",")
    }

    suspend fun setDohProvider(provider: DohProvider) = edit { prefs ->
        prefs[Keys.DOH_PROVIDER] = provider.name
        // 旧版本的端点列表随这次写入作废，见 `dohProvider` 的 KDoc。
        prefs.remove(Keys.DOH_ENDPOINTS)
    }

    suspend fun setReaderMode(mode: ReaderMode) = edit { it[Keys.READER_MODE] = mode.name }

    suspend fun setReaderDirection(direction: ReaderDirection) =
        edit { it[Keys.READER_DIRECTION] = direction.name }

    /** ⚠️ [AutoSpeed.NORMAL] 时**删 key**，理由同 [setStartTab]。 */
    suspend fun setReaderAutoSpeed(speed: AutoSpeed) = edit { prefs ->
        if (speed == AutoSpeed.NORMAL) {
            prefs.remove(Keys.READER_AUTO_SPEED)
        } else {
            prefs[Keys.READER_AUTO_SPEED] = speed.name
        }
    }

    /**
     * ⚠️ [StartTab.HOME] 时**删 key** 而不是写 `"home"` —— 同 [setImageAdjust] 那条原则：
     * 「没存过」和「存了个默认值」不该是两种状态，否则以后改默认启动页时，
     * 没动过这项的老设备会永远停在旧默认。
     */
    suspend fun setStartTab(tab: StartTab) = edit { prefs ->
        if (tab == StartTab.HOME) prefs.remove(Keys.START_TAB) else prefs[Keys.START_TAB] = tab.key
    }

    /**
     * ⚠️ 默认值 = **删 key**，不是写一份默认 JSON。
     * 和 [clearSearchHistory] 同一条原则：「没存过」和「存了个默认值」不该是两种状态，
     * 否则以后改默认值时，老设备上会永远停在旧默认值。
     */
    suspend fun setImageAdjust(adjust: ImageAdjust) = edit { prefs ->
        if (adjust.isDefault) {
            prefs.remove(Keys.IMAGE_ADJUST)
        } else {
            prefs[Keys.IMAGE_ADJUST] = json.encodeToString(adjust)
        }
    }

    suspend fun setHighSpeed(enabled: Boolean) = edit { it[Keys.HIGH_SPEED] = enabled }

    // ---------- 列表视图模式 ----------
    //
    // **各页面各记各的**，不是一个全局开关 —— 前四个的粒度对齐参考实现逆向出的
    // `cate_view_v1` / `rank_view_v1` / `search_view_v1` / `shelf_view_v1`
    // （见 `docs/api.md` §4）；投稿者页是本项目新增，沿用同一条粒度。
    // 分类页的列表模式下切到排行页，排行页仍按它自己记住的模式渲染。

    val browseViewMode: Flow<AlbumViewMode> = viewMode(Keys.BROWSE_VIEW_MODE)
    val rankingViewMode: Flow<AlbumViewMode> = viewMode(Keys.RANKING_VIEW_MODE)
    val searchViewMode: Flow<AlbumViewMode> = viewMode(Keys.SEARCH_VIEW_MODE)
    val shelfViewMode: Flow<AlbumViewMode> = viewMode(Keys.SHELF_VIEW_MODE)
    val uploaderViewMode: Flow<AlbumViewMode> = viewMode(Keys.UPLOADER_VIEW_MODE)

    suspend fun setBrowseViewMode(mode: AlbumViewMode) =
        edit { it[Keys.BROWSE_VIEW_MODE] = mode.name }

    suspend fun setRankingViewMode(mode: AlbumViewMode) =
        edit { it[Keys.RANKING_VIEW_MODE] = mode.name }

    suspend fun setSearchViewMode(mode: AlbumViewMode) =
        edit { it[Keys.SEARCH_VIEW_MODE] = mode.name }

    suspend fun setShelfViewMode(mode: AlbumViewMode) =
        edit { it[Keys.SHELF_VIEW_MODE] = mode.name }

    suspend fun setUploaderViewMode(mode: AlbumViewMode) =
        edit { it[Keys.UPLOADER_VIEW_MODE] = mode.name }

    /** 读不到时回落 [AlbumViewMode.GRID] —— 网格是改造前唯一存在过的形态。 */
    private fun viewMode(key: Preferences.Key<String>): Flow<AlbumViewMode> =
        context.dataStore.data.map { prefs ->
            runCatching { AlbumViewMode.valueOf(prefs[key].orEmpty()) }
                .getOrDefault(AlbumViewMode.GRID)
        }

    // ---------- 搜索历史 ----------
    //
    // **存 JSON 列表，不用逗号拼接**（`imgDomains` 那种做法）。
    // 搜索词里带逗号是常态（「護士, 制服」），拼起来再 split 会把一条撕成两条 ——
    // 这是硬伤不是风格问题，`SearchHistoryTest` 里有一条专门的用例钉着它。
    //
    // 也**不存带时间戳的 record**：顺序已经由列表顺序表达（index 0 最新），
    // 界面上不显示时间。`LineRecord` 之所以是 record 是因为 `rttMs` 是真实数据，
    // 历史没有对应的东西。

    /**
     * 搜索历史保留档位。**默认档 = 删 key**，同 [setImageAdjust] ——
     * 以后改默认档时，没动过这一项的设备才会跟着走。
     */
    val searchHistoryLimit: Flow<SearchHistoryLimit> =
        context.dataStore.data.map { prefs -> parseSearchHistoryLimit(prefs[Keys.SEARCH_HISTORY_LIMIT]) }

    /** 搜索历史，index 0 最新，最多 [searchHistoryLimit] 那一档的条数。解码失败退回空列表。 */
    val searchHistory: Flow<List<String>> =
        context.dataStore.data.map { decodeSearchHistory(json, it[Keys.SEARCH_HISTORY]) }

    /**
     * ⚠️ 合并必须在 [edit] 的 lambda **内部**基于最新快照算。
     *
     * 先读后写会丢更新：调用方读到的 `searchHistory` 是 `stateIn` 出来的，
     * 比 DataStore 的落盘状态晚一个收集周期。「长按删 A」和「搜 B」挨得够近时，
     * B 的那次写入会被 A 的删除结果整个盖掉 —— 表现为刚搜过的词没进历史，
     * 且只在快机器上偶发。和 `docs/changes/stateflow-stale-snapshot-clobber.md`
     * 是同一类味道。
     *
     * ⚠️ 反过来也不能在一个 `edit {}` 里调任何 store 方法（包括 `.first()`）——
     * DataStore 的 actor 不可重入，会死锁。这里调的 `decodeSearchHistory` /
     * `mergeSearchHistory` 都是纯函数，安全。
     */
    suspend fun addSearchHistory(term: String) = edit { prefs ->
        // 档位在**同一个** `edit` 块里读，理由同上：另起一次读会与这次写入不同步。
        val cap = parseSearchHistoryLimit(prefs[Keys.SEARCH_HISTORY_LIMIT]).count
        prefs[Keys.SEARCH_HISTORY] = encodeSearchHistory(
            json,
            mergeSearchHistory(decodeSearchHistory(json, prefs[Keys.SEARCH_HISTORY]), term, cap),
        )
    }

    suspend fun removeSearchHistory(term: String) = edit { prefs ->
        prefs[Keys.SEARCH_HISTORY] = encodeSearchHistory(
            json,
            removeFromSearchHistory(decodeSearchHistory(json, prefs[Keys.SEARCH_HISTORY]), term),
        )
    }

    /** 清空 = **删 key**，不是写 `"[]"` ——「没存过」和「存了个空列表」不该是两种状态。 */
    suspend fun clearSearchHistory() = edit { it.remove(Keys.SEARCH_HISTORY) }

    /** 中国直连加速用户偏好（总开关与分场景开关）。 */
    val cnDirectPrefs: Flow<CnDirectPrefs> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.CN_DIRECT_PREFS]?.let { raw ->
                runCatching { json.decodeFromString<CnDirectPrefs>(raw) }.getOrNull()
            } ?: CnDirectPrefs()
        }

    suspend fun setCnDirectPrefs(value: CnDirectPrefs) = edit {
        it[Keys.CN_DIRECT_PREFS] = json.encodeToString(value)
    }

    /** 上次同步到的直连状态快照（不含令牌），用于避免未开通账号重复发请求。 */
    val cnDirectSnapshot: Flow<CnDirectSnapshot?> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.CN_DIRECT_SNAPSHOT]?.let { raw ->
                runCatching { json.decodeFromString<CnDirectSnapshot>(raw) }.getOrNull()
            }
        }

    suspend fun setCnDirectSnapshot(snapshot: CnDirectSnapshot?) = edit {
        if (snapshot == null) it.remove(Keys.CN_DIRECT_SNAPSHOT)
        else it[Keys.CN_DIRECT_SNAPSHOT] = json.encodeToString(snapshot)
    }

    /**
     * 改保留档位。
     *
     * ⚠️ **改小就地把超出的裁掉**：只记档位不裁的话，选完「20 条」搜索页上还挂着 50 条，
     * 这一项看起来没生效。裁掉的是最早搜过的那些（[trimSearchHistory]）。
     * 没裁到东西时不动那个 key，免得把「没存过」写成「存了个空列表」。
     */
    suspend fun setSearchHistoryLimit(limit: SearchHistoryLimit) = edit { prefs ->
        if (limit == SearchHistoryLimit.DEFAULT) {
            prefs.remove(Keys.SEARCH_HISTORY_LIMIT)
        } else {
            prefs[Keys.SEARCH_HISTORY_LIMIT] = limit.name
        }

        val old = decodeSearchHistory(json, prefs[Keys.SEARCH_HISTORY])
        val kept = trimSearchHistory(old, limit.count)
        if (kept.size < old.size) prefs[Keys.SEARCH_HISTORY] = encodeSearchHistory(json, kept)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }
}

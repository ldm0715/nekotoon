package com.wnacgreader.app.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.prefs.AppLockState
import com.wnacgreader.app.data.prefs.LockMethod
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.ui.common.SettingSection
import com.wnacgreader.app.ui.common.SettingsNavRow
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置主页：**只放入口，不放具体设置**。
 *
 * ## 为什么改成二级菜单
 *
 * 之前五项设置全部裸露在一串长滚动里（两组 chip + 三串长列表 + DoH 输入框），
 * 一屏根本看不全有哪些设置，而且「当前选的是哪一条」要逐行扫才知道。
 * 现在每一项都是一行入口，**当前值直接写在这一行右侧**，
 * 不进去也知道现在的状态；具体的选择动作进二级页做。
 *
 * ## 层次
 *
 * 和其他 tab 页一致：页面标题坐在 `surfaceContainerLow`（卡片面）上，
 * 内容留在页面底色上，中间一条分割线。见 [com.wnacgreader.app.ui.shelf.ShelfScreen]。
 *
 * ⚠️ `LazyColumn` 必须带 `Modifier.weight(1f)`。`Column` 给非 weighted 子项的
 * 高度约束是「剩余高度之外的全部」，`fillMaxSize` 的列表会溢出到屏幕外。
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val workMode by viewModel.workMode.collectAsStateWithLifecycle()
    val hideRecents by viewModel.hideRecents.collectAsStateWithLifecycle()
    val lockState by viewModel.lockState.collectAsStateWithLifecycle()
    val proxyGuard by viewModel.proxyGuard.collectAsStateWithLifecycle()
    val cacheLimitMb by viewModel.cacheLimitMb.collectAsStateWithLifecycle()
    val dohEndpoints by viewModel.dohEndpoints.collectAsStateWithLifecycle()
    val downloadLocation by viewModel.downloadLocation.collectAsStateWithLifecycle()
    val downloadLocationLabel by viewModel.downloadLocationLabel.collectAsStateWithLifecycle()
    val webdavSettings by viewModel.webdavSettings.collectAsStateWithLifecycle()
    val lastBackup by viewModel.lastBackup.collectAsStateWithLifecycle()
    val version = rememberAppVersion()
    val uriHandler = LocalUriHandler.current

    Column(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Text(
                text = "设置",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.lg,
                    bottom = Spacing.md,
                ),
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xl),
        ) {
            item("appearance") {
                SettingSection(title = "外观") {
                    SettingsNavRow(
                        title = "配色",
                        icon = Icons.Outlined.Palette,
                        summary = themeMode.summary(),
                        onClick = { onOpenSection(SettingsSection.THEME) },
                        showDivider = true,
                    )
                    SettingsNavRow(
                        title = "显示级别",
                        icon = Icons.Outlined.Visibility,
                        summary = workMode.summary(),
                        onClick = { onOpenSection(SettingsSection.WORK_MODE) },
                    )
                }
            }

            item("privacy") {
                SettingSection(title = "隐私") {
                    SettingsNavRow(
                        title = "启动密码",
                        icon = Icons.Outlined.Password,
                        summary = lockState.summary(),
                        onClick = { onOpenSection(SettingsSection.APP_LOCK) },
                        showDivider = true,
                    )
                    // 排在这里而不是「网络」组里：它拦的是「你在裸奔」，是隐私问题，
                    // 不是「线路快不快」。和启动密码同属一组，用户找起来也顺。
                    SettingsNavRow(
                        title = "代理检测",
                        icon = Icons.Outlined.Shield,
                        summary = if (proxyGuard) "已开启" else "已关闭",
                        onClick = { onOpenSection(SettingsSection.PROXY_GUARD) },
                        showDivider = true,
                    )
                    SettingsNavRow(
                        title = "隐藏内容于最近任务",
                        icon = Icons.Outlined.Lock,
                        summary = when {
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ->
                                "需要 Android 13"
                            hideRecents -> "已隐藏"
                            else -> "显示"
                        },
                        onClick = { onOpenSection(SettingsSection.PRIVACY) },
                        enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                    )
                }
            }

            item("network") {
                SettingSection(title = "网络") {
                    // 接口线路和图片线路合成了一行 —— 它们是同一件事的两半。
                    // ⚠️ **不给 summary**：`host · 裸域名` 那个组合太长，会把这一行撑变形。
                    // 一级菜单只当入口用，具体当前值进去看（进去之后选中的那一条有竖条）。
                    SettingsNavRow(
                        title = "切换线路",
                        icon = Icons.Outlined.Dns,
                        onClick = { onOpenSection(SettingsSection.LINES) },
                        showDivider = true,
                    )
                    SettingsNavRow(
                        title = "DoH 端点",
                        icon = Icons.Outlined.Security,
                        summary = "${dohEndpoints.size} 个",
                        onClick = { onOpenSection(SettingsSection.DOH) },
                    )
                }
            }

            item("storage") {
                SettingSection(title = "存储") {
                    SettingsNavRow(
                        title = "下载位置",
                        icon = Icons.Outlined.FolderOpen,
                        // 只报"在哪"和"是不是正在搬"，**不报实际占用** ——
                        // 量一遍要遍历整个下载目录（SAF 下还是一串 IPC），
                        // 不该每次进设置页都跑。实际占用在「存储管理」里量。
                        summary = if (downloadLocation.migration != null) "迁移中…" else downloadLocationLabel,
                        onClick = { onOpenSection(SettingsSection.DOWNLOAD_LOCATION) },
                        showDivider = true,
                    )
                    SettingsNavRow(
                        title = "存储管理",
                        icon = Icons.Outlined.Storage,
                        // ⚠️ 这里只报**上限**，不报实际占用：那要递归扫目录，
                        // 不该每次进设置页都跑一遍。实际占用在二级页里量。
                        summary = "缓存上限 ${cacheLimitMb} MB",
                        onClick = { onOpenSection(SettingsSection.STORAGE) },
                    )
                }
            }

            item("backup") {
                SettingSection(title = "备份") {
                    SettingsNavRow(
                        title = "WebDAV 备份",
                        icon = Icons.Outlined.CloudSync,
                        // 这一行就是「状态行提醒」：用户唯一会无意中看见备份状态的地方，
                        // 所以哪怕短，失败也必须说出来。开关和具体配置都在二级页里 ——
                        // 主页只放入口行（`SettingsNavRow` 的宽度分配很紧，塞不下 Switch）。
                        summary = webdavSummary(webdavSettings, lastBackup, System.currentTimeMillis()),
                        onClick = { onOpenSection(SettingsSection.WEBDAV) },
                    )
                }
            }

            if (version.isNotBlank()) {
                item("about") {
                    SettingSection(title = "关于") {
                        SettingsNavRow(
                            title = "版本",
                            icon = Icons.Outlined.Info,
                            summary = version,
                            onClick = {},
                            enabled = false,
                            showDivider = true,
                        )
                        // 跳外部浏览器。**摘要只写 `owner/repo`**，不写整条 URL ——
                        // `SettingsNavRow` 的摘要那一格带 `weight(1f)` 且末尾省略，
                        // 放整条 URL 会被截成 `https://github.com/ldm0715/wnacg…`。
                        SettingsNavRow(
                            title = "GitHub 仓库",
                            icon = Icons.Outlined.Code,
                            summary = GITHUB_REPO,
                            // ⚠️ 必须接住异常：`AndroidUriHandler.openUri` 是直接
                            // `startActivity`、**不先 resolve**，设备上一个浏览器都没有时
                            // 抛 `ActivityNotFoundException` —— 不接就是点一下崩一次。
                            // 这里没有 snackbar 宿主，静默吞掉：点了没反应，用户会再点或放弃。
                            onClick = { runCatching { uriHandler.openUri(GITHUB_URL) } },
                        )
                    }
                }
            }
        }
    }
}

private fun ThemeMode.summary(): String = when (this) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.DARK -> "暗色"
    ThemeMode.LIGHT -> "亮色"
}

/**
 * ⚠️ [AppLockState.Unknown]（DataStore 还没读回来）不能写成「未设置」——
 * 会先显示一个错的值再跳一下。用一个不会误读的占位。
 */
private fun AppLockState.summary(): String = when (this) {
    AppLockState.Unknown -> "…"
    AppLockState.Off -> "未设置"
    is AppLockState.On -> when (credential.lockMethod) {
        LockMethod.PATTERN -> "手势密码"
        LockMethod.PIN -> "数字密码"
    }
}

private fun WorkMode.summary(): String = when (this) {
    WorkMode.OFF -> "正常"
    WorkMode.MOSAIC -> "马赛克"
    WorkMode.NO_IMAGES -> "不出图"
}

/** 从 PackageManager 取 versionName。取不到就返回空串，那一行整个不显示。 */
@Composable
private fun rememberAppVersion(): String {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }.getOrDefault("")
    }
}

/**
 * 项目仓库。「关于」那一行的跳转目标。
 *
 * ⚠️ **这个值没有第二个来源** —— `BuildConfig` 里没有仓库字段，`git remote` 也进不了
 * 运行期。改仓库地址时只有这里要动。
 */
private const val GITHUB_URL = "https://github.com/ldm0715/wnacgReader"

/**
 * 行摘要里显示的 `owner/repo`。
 *
 * 从 [GITHUB_URL] 上截而不是另写一个字面量 —— 两个各写一遍，改一处漏一处。
 */
private val GITHUB_REPO = GITHUB_URL.removePrefix("https://github.com/")

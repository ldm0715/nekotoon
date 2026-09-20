package com.wnacgreader.app.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.prefs.AppLockState
import com.wnacgreader.app.data.prefs.LockMethod
import com.wnacgreader.app.data.prefs.ThemeMode
import com.wnacgreader.app.data.prefs.ThemeSource
import com.wnacgreader.app.data.prefs.WorkMode
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsOption
import com.wnacgreader.app.ui.common.SettingsOptionSheet
import com.wnacgreader.app.ui.common.SettingsRow
import com.wnacgreader.app.ui.common.SettingsSwitchRow
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing

/**
 * 设置主页。**可原地完成的设置不再开设二级页**：布尔项用内联开关，互斥选项用抽屉，
 * 页面内另有控件（色板、向导、输入框）时才开设二级页。
 *
 * ⚠️ 不绘制组标题，分组仅由「组间 [Spacing.xxl] 28dp 与组内 2dp」这一对间距表达，
 * 两者均不得修改；卡片的 `FIRST` / `MIDDLE` / `LAST` 由调用方指定，插入或删除行时
 * 必须同步调整相邻行，遗漏一处会导致该组圆角异常。
 *
 * ⚠️ `LazyColumn` 必须带 `Modifier.weight(1f)`，否则 `fillMaxSize` 的列表会溢出到屏幕外。
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val themeSource by viewModel.themeSource.collectAsStateWithLifecycle()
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

    // 「显示级别」抽屉的显示状态
    var workModeSheet by remember { mutableStateOf(false) }

    val recentsAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    Column(modifier.fillMaxSize()) {
        // 无返回键：设置 tab 无上级页面。
        AppTopBar(title = "设置")

        LazyColumn(
            modifier = Modifier.weight(1f),
            // ⚠️ 左右 16dp 由**页面**提供，`SettingsCard` 不自带边距。
            contentPadding = PaddingValues(
                start = Spacing.lg,
                end = Spacing.lg,
                bottom = Spacing.xl,
            ),
            // 组间 28dp，与组内 2dp 缝隙共同构成分组的唯一间距信号。
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            item("app") { AppInfoCard(version) }

            item("appearance") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "主题",
                            icon = Icons.Outlined.Palette,
                            subtitle = "深浅模式与配色",
                            valueText = themeSummary(themeSource, themeMode),
                            onClick = { onOpenSection(SettingsSection.THEME) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        // 三个互斥选项使用抽屉；解释性文字见 `workModeOptions`
                        SettingsRow(
                            title = "显示级别",
                            icon = Icons.Outlined.Visibility,
                            subtitle = "公共场合遮住封面",
                            valueText = workMode.summary(),
                            onClick = { workModeSheet = true },
                        )
                    }
                }
            }

            item("privacy") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "启动密码",
                            icon = Icons.Outlined.Password,
                            subtitle = "打开应用时验证身份",
                            valueText = lockState.summary(),
                            onClick = { onOpenSection(SettingsSection.APP_LOCK) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        // ⚠️ **保留二级页，不内联为开关**：页面内还有 VPN / HTTP 代理的
                        // 实时读数与「重新检测」按钮，以及一段必须存在的说明
                        // （「路由器上做的转发此处检测不到」）—— 缺少该说明会导致用户
                        // 将「未开启」误判为「未使用代理」。
                        SettingsRow(
                            title = "代理检测",
                            icon = Icons.Outlined.Shield,
                            subtitle = "启动时检查 VPN 与代理",
                            valueText = if (proxyGuard) "已开启" else "已关闭",
                            onClick = { onOpenSection(SettingsSection.PROXY_GUARD) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsSwitchRow(
                            title = "最近任务里隐藏",
                            icon = Icons.Outlined.Lock,
                            // 开关本身已表达状态，仅在不可用时说明原因
                            subtitle = if (recentsAvailable) null else "需要 Android 13",
                            checked = hideRecents,
                            onCheckedChange = viewModel::setHideRecents,
                            enabled = recentsAvailable,
                        )
                    }
                }
            }

            item("network") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        // ⚠️ **不传 `valueText`**：`host · 裸域名` 组合过长，会使该行布局变形。
                        SettingsRow(
                            title = "切换线路",
                            icon = Icons.Outlined.Dns,
                            subtitle = "接口与图片的访问线路",
                            onClick = { onOpenSection(SettingsSection.LINES) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = "DoH 端点",
                            icon = Icons.Outlined.Security,
                            subtitle = "加密 DNS 解析",
                            valueText = "${dohEndpoints.size} 个",
                            onClick = { onOpenSection(SettingsSection.DOH) },
                        )
                    }
                }
            }

            item("storage") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsRow(
                            title = "下载位置",
                            icon = Icons.Outlined.FolderOpen,
                            subtitle = "作品下载到哪里",
                            // 仅报告「位置」与「是否正在迁移」，**不报告实际占用**：统计需
                            // 遍历整个下载目录（SAF 下为多次 IPC），不得在每次进入设置页时执行。
                            valueText = if (downloadLocation.migration != null) {
                                "迁移中…"
                            } else {
                                downloadLocationLabel
                            },
                            onClick = { onOpenSection(SettingsSection.DOWNLOAD_LOCATION) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = "存储管理",
                            icon = Icons.Outlined.Storage,
                            subtitle = "缓存占用与清理",
                            // ⚠️ 仅报告**上限**，不报告实际占用：统计需递归扫描目录，在二级页内执行。
                            valueText = "上限 ${cacheLimitMb} MB",
                            onClick = { onOpenSection(SettingsSection.STORAGE) },
                        )
                    }
                }
            }

            item("backup") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.SINGLE) {
                        SettingsRow(
                            title = "WebDAV 备份",
                            icon = Icons.Outlined.CloudSync,
                            subtitle = "备份到自己的服务器",
                            // 该行是备份状态的唯一无意可见入口，因此失败信息必须显示，
                            // 即使文案较短。
                            valueText = webdavSummary(
                                webdavSettings,
                                lastBackup,
                                System.currentTimeMillis(),
                            ),
                            onClick = { onOpenSection(SettingsSection.WEBDAV) },
                        )
                    }
                }
            }

            item("about") {
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.SINGLE) {
                        // 跳转外部浏览器。**摘要仅写 `owner/repo`**，不写完整 URL：摘要格
                        // 末尾省略，完整 URL 将被截断为 `https://github.com/ldm0715/wnacg…`，
                        // 截去的正是仓库名。
                        SettingsRow(
                            title = "GitHub 仓库",
                            icon = Icons.Outlined.Code,
                            subtitle = "查看源代码",
                            valueText = GITHUB_REPO,
                            // ⚠️ 必须捕获异常：`AndroidUriHandler.openUri` 直接调用
                            // `startActivity`、**不预先 resolve**，设备无浏览器时抛出
                            // `ActivityNotFoundException`。
                            onClick = { runCatching { uriHandler.openUri(GITHUB_URL) } },
                        )
                    }
                }
            }
        }
    }

    if (workModeSheet) {
        SettingsOptionSheet(
            title = "显示级别",
            options = workModeOptions(),
            selectedIndex = WorkMode.entries.indexOf(workMode),
            onSelect = { viewModel.setWorkMode(WorkMode.entries[it]) },
            onDismiss = { workModeSheet = false },
        )
    }
}

/**
 * 顶部**渐变信息卡**：应用名 + 一句话定位 + 版本号药丸。**取自 AVBox**。
 *
 * ⚠️ 圆角必须与相邻分组卡同值（[AppShapes.GroupCard]），圆角不一致会在同屏产生冲突；
 * 文字色必须使用 `onPrimaryContainer`，使用 `onSurface` 在浅色主题下对比度不足。
 *
 * AVBox 右侧的 84dp 大图标本项目无法补齐：`res/` 下无任何图标资产，未自造。
 *
 * @param version 取不到时版本药丸整块不绘制，其余内容照常绘制。
 */
@Composable
private fun AppInfoCard(version: String) {
    val scheme = MaterialTheme.colorScheme

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 左右 16dp 已由页面提供，此处不自带。
            .clip(AppShapes.GroupCard)
            .background(
                Brush.linearGradient(
                    colors = listOf(scheme.primaryContainer, scheme.tertiaryContainer),
                ),
            )
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column {
            Text(
                text = "wnacgReader",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onPrimaryContainer,
            )
            Text(
                text = "无广告的 wnacg 客户端",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onPrimaryContainer.copy(alpha = 0.75f),
                modifier = Modifier.padding(top = 2.dp),
            )
            if (version.isNotBlank()) {
                Surface(
                    shape = CircleShape,
                    color = scheme.onPrimaryContainer,
                    contentColor = scheme.primaryContainer,
                    modifier = Modifier.padding(top = Spacing.sm),
                ) {
                    Text(
                        text = "v$version",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(
                            horizontal = Spacing.md,
                            vertical = Spacing.xs,
                        ),
                    )
                }
            }
        }
    }
}

/**
 * 「显示级别」的选项。
 *
 * ⚠️ 「马赛克」那条说明不得删：原图仍会下载并写入磁盘缓存，这从名字上看不出来，
 * 而它正是「马赛克」与「不出图」的区别 —— 顾虑是「这台机器上不能留东西」的人得选后者。
 */
private fun workModeOptions(): List<SettingsOption> = listOf(
    SettingsOption(label = WorkMode.OFF.summary()),
    SettingsOption(
        label = WorkMode.MOSAIC.summary(),
        description = "封面打码、标题脱敏。原图仍会下载到缓存。",
    ),
    SettingsOption(
        label = WorkMode.NO_IMAGES.summary(),
        description = "不下载任何图片。",
    ),
)

/**
 * 主题行的当前值。
 *
 * 跟随系统取色时**不报深浅档**：那时颜色由壁纸决定，报「跟随系统」更贴近用户认知；
 * 自定义配色时报深浅档，因为那是用户在这一页唯一能直接看到结果的选择。
 */
private fun themeSummary(source: ThemeSource, mode: ThemeMode): String = when (source) {
    ThemeSource.SYSTEM -> "跟随系统"
    ThemeSource.CUSTOM -> mode.summary()
}

private fun ThemeMode.summary(): String = when (this) {
    ThemeMode.SYSTEM -> "跟随系统"
    ThemeMode.DARK -> "暗色"
    ThemeMode.LIGHT -> "亮色"
}

/**
 * ⚠️ [AppLockState.Unknown]（DataStore 尚未读取完成）不得写作「未设置」：
 * 会先显示错误值再跳变，应使用不会误读的占位符。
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

/** 从 `PackageManager` 获取 `versionName`。取不到时返回空串，对应区块不绘制。 */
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
 * 项目仓库，「关于」行的跳转目标。
 *
 * ⚠️ 该值没有第二个来源（`BuildConfig` 无仓库字段，`git remote` 无法进入运行期），
 * 修改仓库地址时只需修改此处。
 */
private const val GITHUB_URL = "https://github.com/ldm0715/wnacgReader"

/** 行摘要中显示的 `owner/repo`，由 [GITHUB_URL] 截取，避免两处字面量不一致。 */
private val GITHUB_REPO = GITHUB_URL.removePrefix("https://github.com/")

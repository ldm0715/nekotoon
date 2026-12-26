package com.nekotoon.app.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.download.needsNotificationAsk
import com.nekotoon.app.data.download.openNotificationSettings
import com.nekotoon.app.data.prefs.MAX_CACHE_LIMIT_MB
import com.nekotoon.app.data.prefs.MIN_CACHE_LIMIT_MB
import com.nekotoon.app.data.storage.StorageItem
import com.nekotoon.app.data.storage.StorageKind
import com.nekotoon.app.data.storage.StorageUsage
import com.nekotoon.app.data.storage.measureStorage
import com.nekotoon.app.data.storage.percentText
import com.nekotoon.app.data.storage.shareOf
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.SettingsTopBar
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.common.SettingsActionRow
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.SettingsSliderRow
import com.nekotoon.app.ui.common.SettingsValueBadge
import com.nekotoon.app.ui.common.formatBytes
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 缓存上限滑杆的取值域与档距：128MB 起、128MB 一档、到 1GB，
 * [DEFAULT_CACHE_LIMIT_MB] 正好落在档位上。
 */
private const val CACHE_MIN_MB = MIN_CACHE_LIMIT_MB
private const val CACHE_MAX_MB = MAX_CACHE_LIMIT_MB
private const val CACHE_STEP_MB = 128
private val CACHE_RANGE_MB = CACHE_MIN_MB.toFloat()..CACHE_MAX_MB.toFloat()

/** M3 的 `steps` 数的是「两个端点**之间**」的档数，(7 段 - 1) = 6。 */
private const val CACHE_STEPS = (CACHE_MAX_MB - CACHE_MIN_MB) / CACHE_STEP_MB - 1

/**
 * 把滑杆的浮点位置吸附到 128MB 的整档上。
 *
 * ⚠️ 即便 `steps` 已经声明了档位也要再吸一次：`Slider` 算出的是浮点值，
 * 落到 `Int` 上可能差一（`255.99998`），存进去就再也不是任何一档了。
 */
private fun snapCacheMb(raw: Float): Int =
    (((raw - CACHE_MIN_MB) / CACHE_STEP_MB).roundToInt() * CACHE_STEP_MB + CACHE_MIN_MB)
        .coerceIn(CACHE_MIN_MB, CACHE_MAX_MB)

/**
 * 低于此值就视为「没有可清的东西」，整行置灰。
 *
 * ⚠️ 这条规则**必须同时写进副标题**（见下面那一行）：大小就挂在标题行右端，
 * 显示着「512 KB」却点不动、又不写为什么，读出来就是自相矛盾（用户当场报过）。
 * 两个数字从同一个常量派生，别再各写一遍。
 */
private const val MIN_CLEAR_MB = 1
private val MIN_CLEAR_BYTES = MIN_CLEAR_MB.toLong() shl 20

/**
 * 顶部整体比例条的高度，高于卡片内的行内进度条（4dp）：需容纳五个分段，
 * 过细则相邻分段无法区分。
 */
private val USAGE_BAR_HEIGHT = Spacing.md

/** 分段之间的间隔。小于此值时相邻分段无法区分。 */
private val USAGE_BAR_GAP = 2.dp

/**
 * 五个分类的色阶。⚠️ **仅使用蓝色单一色相**，通过透明度区分 —— 项目设计系统只允许
 * 一个强调色（`Colors.kt`）。五档在深浅两种主题下均可区分，因为透明度叠加在卡片底色之上。
 */
private val SEGMENT_ALPHAS = listOf(1f, 0.72f, 0.52f, 0.36f, 0.22f)

/** 分类圆点的直径。属于**尺寸**而非间距，单独命名。 */
private val DOT_SIZE = 10.dp

/** 百分比列的固定宽度，使各行数值右对齐成一列，便于纵向扫读。 */
private val PERCENT_WIDTH = 40.dp

/**
 * 存储管理。三组：存储占用、缓存上限、清除缓存。
 *
 * ⚠️ 仅统计应用私有目录，与系统设置中的「应用大小」不一致属正常现象。
 * ⚠️ 下载的作品**不得在此清除**（属用户离线内容而非缓存），此处仅提供前往下载页的入口。
 */
@Composable
fun StorageScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenDownloadLocation: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notify = LocalNotifier.current
    val cacheLimitMb by viewModel.cacheLimitMb.collectAsStateWithLifecycle()
    val downloadLocation by viewModel.downloadLocation.collectAsStateWithLifecycle()
    val migrating by viewModel.migrationSpansTwoLocations.collectAsStateWithLifecycle()
    val notifAllowed = rememberNotificationsAllowed()
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* 状态由 rememberNotificationsAllowed 在 ON_RESUME 重算 */ }

    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }

    /**
     * 缓存上限滑杆的**草稿值**：拖动期间只改它，松手才落盘。
     *
     * `remember(cacheLimitMb)` 让落盘后的草稿跟随磁盘值；而拖动过程中 `cacheLimitMb`
     * 不变，所以草稿不会被中途重置、手势不会被打断。
     */
    var cacheDraft by remember(cacheLimitMb) { mutableStateOf(cacheLimitMb) }

    suspend fun remeasure() {
        // ⚠️ 「已下载作品」**不得**由 `context` 计算：下载位置可改为 SAF 文件夹，
        // 且迁移期间源与目标同时存在数据。
        usage = measureStorage(context, viewModel::downloadsBytes)
    }

    // 进入页面时测量一次。测量需递归遍历目录，非瞬时完成，期间显示加载态。
    LaunchedEffect(Unit) { remeasure() }

    Column(Modifier.fillMaxSize()) {
        SettingsTopBar(onBack = onBack, title = SettingsSection.STORAGE.title)

        val current = usage
        if (current == null) {
            LoadingBox(modifier = Modifier.weight(1f))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    // 左右 16dp 内边距由**页面**提供，卡片自身不带
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.xl),
                verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
            ) {
                SettingsGroup {
                    SettingsHeaderCard(
                        position = SettingsCardPosition.FIRST,
                        title = "存储占用",
                        // ⚠️ 迁移期间源目录与目标目录同时存在数据，数值为两者之和；
                        // 不说明会被理解为占用异常翻倍。平时不需要说明。
                        subtitle = if (migrating) "迁移中，新旧位置合并计算。" else null,
                    )

                    // 明细表整体置于单张卡片内：五行若各占一张卡片，将占据大半屏。
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        UsageBar(
                            items = current.items,
                            total = current.total,
                            modifier = Modifier.padding(
                                start = Spacing.lg,
                                end = Spacing.lg,
                                top = Spacing.md,
                                bottom = Spacing.sm,
                            ),
                        )
                        current.items.forEach { item ->
                            UsageRow(
                                kind = item.kind,
                                bytes = item.bytes,
                                total = current.total,
                            )
                        }
                    }

                    SettingsCard(SettingsCardPosition.LAST) {
                        // 单行文字也走「行」的几何：最小 64dp、垂直居中、只留左右内边距。
                        // **靠右**：全 App 的「取值」都在右边（行尾取值、药丸），
                        // 这一个靠左会读成一句没写完的说明。
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = Sizes.SettingsRowMin)
                                .padding(horizontal = Spacing.lg),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(
                                text = "共 ${formatBytes(current.total)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                // 「清除图片缓存」与「去下载页管理」都是本页的动作，合成一组。
                // ⚠️ 前者原来是页面底部那颗通栏按钮 —— 按钮悬在页面底上时，
                // 看不到它清的是多少，也没法和别的动作并排比较。
                val cacheBytes = current.bytesOf(StorageKind.IMAGE_CACHE)
                val canClear = cacheBytes >= MIN_CLEAR_BYTES && !clearing
                SettingsGroup {
                    SettingsCard(SettingsCardPosition.FIRST) {
                        SettingsActionRow(
                            title = "清除图片缓存",
                            icon = Icons.Outlined.DeleteSweep,
                            subtitle = if (!canClear && !clearing) "小于 $MIN_CLEAR_MB MB" else null,
                            titleTrailing = { SettingsValueBadge(formatBytes(cacheBytes)) },
                            enabled = canClear,
                            trailing = { RowChevron(enabled = canClear) },
                            onClick = { confirming = true },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsActionRow(
                            title = "去下载页管理",
                            icon = Icons.Outlined.Download,
                            trailing = { RowChevron() },
                            onClick = onOpenDownloads,
                        )
                    }
                }

                SettingsGroup {
                    SettingsHeaderCard(
                        position = SettingsCardPosition.FIRST,
                        title = "图片缓存上限",
                        // ⚠️ 此说明为必需项：Coil 的 `DiskCache.maxSize` 为 `val`，运行时不可修改，
                        // 不说明会被理解为设置未生效。
                        subtitle = "下次启动生效。",
                    )
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsSliderRow(
                            title = "容量",
                            value = cacheDraft.toFloat(),
                            valueText = cacheDraft.label(),
                            valueRange = CACHE_RANGE_MB,
                            steps = CACHE_STEPS,
                            onValueChange = { cacheDraft = snapCacheMb(it) },
                            // 只在松手时落盘：拖动过程中每帧写 DataStore 是白费的
                            onValueChangeFinished = { viewModel.setCacheLimitMb(cacheDraft) },
                        )
                    }
                }

                SettingsGroup {
                    SettingsHeaderCard(
                        position = SettingsCardPosition.FIRST,
                        title = "下载设置",
                    )
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsRow(
                            title = SettingsSection.DOWNLOAD_LOCATION.title,
                            valueText = if (downloadLocation.migration != null) {
                                "迁移中…"
                            } else {
                                downloadKindLabel(downloadLocation.treeUri)
                            },
                            onClick = onOpenDownloadLocation,
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = "下载进度通知",
                            valueText = if (notifAllowed) "已开启" else "未开启",
                            onClick = {
                                if (needsNotificationAsk(context)) {
                                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    openNotificationSettings(context)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (confirming && usage != null) {
        val cacheBytes = usage!!.bytesOf(StorageKind.IMAGE_CACHE)
        AppDialog(
            onDismissRequest = { confirming = false },
            title = "清除图片缓存？",
            confirmText = "清除",
            destructive = true,
            onConfirm = {
                confirming = false
                scope.launch {
                    clearing = true
                    viewModel.clearImageCache()
                    remeasure()
                    clearing = false
                    notify("已清理图片缓存")
                }
            },
            dismissText = "取消",
            onDismiss = { confirming = false },
        ) {
            Text(
                text = "删掉 ${formatBytes(cacheBytes)} 缓存图片，已下载的作品不受影响。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun Int.label(): String = when {
    this >= 1024 -> "${this / 1024} GB"
    else -> "$this MB"
}

private fun StorageKind.label(): String = when (this) {
    StorageKind.APK -> "安装包"
    StorageKind.IMAGE_CACHE -> "图片缓存"
    StorageKind.DOWNLOADS -> "已下载作品"
    StorageKind.DATABASE -> "数据库"
    StorageKind.SETTINGS -> "设置"
}

/**
 * 该分类使用的色阶档位，序号对应 [StorageKind.entries] 的声明顺序。
 * ⚠️ 颜色**必须**与顶部整体比例条中对应分段一致：该对应关系是关联图例与明细的唯一依据。
 */
private fun StorageKind.segmentColor(base: Color): Color =
    base.copy(alpha = SEGMENT_ALPHAS.getOrElse(StorageKind.entries.indexOf(this)) { 1f })

/**
 * 顶部**整体**比例条：按占比划分为若干分段，用于呈现各分类的相对量级。
 *
 * ⚠️ 占比为 0 的分类**不参与构成**：`Modifier.weight(0f)` 会抛出异常。
 * 该分类在下方明细中仍然保留（显示 0 B / 0%）。
 */
@Composable
private fun UsageBar(
    items: List<StorageItem>,
    total: Long,
    modifier: Modifier = Modifier,
) {
    val visible = items.filter { it.bytes > 0 }
    if (visible.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(USAGE_BAR_HEIGHT)
            .clip(AppShapes.Chip),
        horizontalArrangement = Arrangement.spacedBy(USAGE_BAR_GAP),
    ) {
        val color = MaterialTheme.colorScheme.primary
        visible.forEach { item ->
            Box(
                modifier = Modifier
                    .weight(item.bytes.toFloat())
                    .fillMaxHeight()
                    .background(item.kind.segmentColor(color)),
            )
        }
    }
}

/**
 * 明细表中的一行：色块 + 名称 + 字节数 + 百分比。已下载作品一行不提供删除入口
 * （属用户内容而非缓存），统一入口位于合计行。
 *
 * ⚠️ 色块颜色**必须**与上方比例条中的对应分段一致；几何参数对齐 `SettingsRowShell`
 * （水平 16dp、垂直 8dp）。
 */
@Composable
private fun UsageRow(kind: StorageKind, bytes: Long, total: Long) {
    val share = shareOf(bytes, total)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(DOT_SIZE)
                .clip(CircleShape)
                .background(kind.segmentColor(MaterialTheme.colorScheme.primary)),
        )
        Text(
            text = kind.label(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacing.sm),
        )
        Text(
            text = formatBytes(bytes),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = percentText(share),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // 固定宽度，使百分比右对齐成一列
            textAlign = TextAlign.End,
            modifier = Modifier
                .padding(start = Spacing.sm)
                .width(PERCENT_WIDTH),
        )
    }
}

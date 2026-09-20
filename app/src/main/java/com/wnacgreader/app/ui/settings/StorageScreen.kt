package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.wnacgreader.app.data.prefs.DEFAULT_CACHE_LIMIT_MB
import com.wnacgreader.app.data.storage.StorageItem
import com.wnacgreader.app.data.storage.StorageKind
import com.wnacgreader.app.data.storage.StorageUsage
import com.wnacgreader.app.data.storage.measureStorage
import com.wnacgreader.app.data.storage.percentText
import com.wnacgreader.app.data.storage.shareOf
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.LoadingBox
import com.wnacgreader.app.ui.common.PageActionButton
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsHeaderCard
import com.wnacgreader.app.ui.common.SettingsOptionRow
import com.wnacgreader.app.ui.common.formatBytes
import com.wnacgreader.app.ui.common.settingsCardPosition
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/** 缓存上限的档位。每档一行选项行：设置模块未提供滑杆，不应为此新增该控件。 */
private val CACHE_TIERS_MB = listOf(128, 256, 512, 1024, 2048)

/** 低于此值时视为「无缓存可清」，按钮置灰。 */
private const val NEGLIGIBLE_CACHE_BYTES = 1L shl 20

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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cacheLimitMb by viewModel.cacheLimitMb.collectAsStateWithLifecycle()
    val migrating by viewModel.migrationSpansTwoLocations.collectAsStateWithLifecycle()

    var usage by remember { mutableStateOf<StorageUsage?>(null) }
    var clearing by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }

    suspend fun remeasure() {
        // ⚠️ 「已下载作品」**不得**由 `context` 计算：下载位置可改为 SAF 文件夹，
        // 且迁移期间源与目标同时存在数据。
        usage = measureStorage(context, viewModel::downloadsBytes)
    }

    // 进入页面时测量一次。测量需递归遍历目录，非瞬时完成，期间显示加载态。
    LaunchedEffect(Unit) { remeasure() }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.STORAGE.title)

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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = Spacing.lg, end = Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "共 ${formatBytes(current.total)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = Spacing.md),
                            )
                            // 下载内容不属于缓存，此处仅提供入口；删除操作保留在下载页
                            // （该处具备完整的逐条 / 多选链路与二次确认）。
                            AppTextButton(onClick = onOpenDownloads) { Text("去下载页管理") }
                        }
                    }
                }

                // ⚠️ 分组与它的主动作按钮之间用 12dp，比组间距 28dp 紧，按钮才看得出属于上面那一组。
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    SettingsGroup {
                        SettingsHeaderCard(
                            position = SettingsCardPosition.FIRST,
                            title = "图片缓存上限",
                            // ⚠️ 此说明为必需项：Coil 的 `DiskCache.maxSize` 为 `val`，运行时不可修改，
                            // 不说明会被理解为设置未生效。
                            subtitle = "下次启动生效。",
                        )
                        CACHE_TIERS_MB.forEachIndexed { index, mb ->
                            val isDefault = mb == DEFAULT_CACHE_LIMIT_MB
                            SettingsCard(settingsCardPosition(index + 1, CACHE_TIERS_MB.size + 1)) {
                                SettingsOptionRow(
                                    title = if (isDefault) "${mb.label()}（默认）" else mb.label(),
                                    description = null,
                                    selected = cacheLimitMb == mb,
                                    onClick = { viewModel.setCacheLimitMb(mb) },
                                )
                            }
                        }
                    }

                    // 页面级动作：通栏、直接铺在页面底上（见 `PageActionButton`）。
                    // 破坏性操作用描边按钮，不用主色。无内容可清除时禁用。
                    val cacheBytes = current.bytesOf(StorageKind.IMAGE_CACHE)
                    val hasSomething = cacheBytes >= NEGLIGIBLE_CACHE_BYTES
                    PageActionButton(
                        text = when {
                            clearing -> "正在清除…"
                            hasSomething -> "清除图片缓存（${formatBytes(cacheBytes)}）"
                            else -> "清除图片缓存"
                        },
                        primary = false,
                        enabled = hasSomething && !clearing,
                        onClick = { confirming = true },
                    )
                }
            }
        }
    }

    if (confirming && usage != null) {
        val cacheBytes = usage!!.bytesOf(StorageKind.IMAGE_CACHE)
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("清除图片缓存？") },
            // ⚠️ 「已下载的作品不受影响」不得省略：不写会被理解为下载的书也一起没了。
            text = { Text("删掉 ${formatBytes(cacheBytes)} 缓存图片。已下载的作品不受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        scope.launch {
                            clearing = true
                            viewModel.clearImageCache()
                            remeasure()
                            clearing = false
                        }
                    },
                ) { Text("清除") }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text("取消") }
            },
        )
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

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
import androidx.compose.material3.HorizontalDivider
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
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.common.SettingSection
import com.wnacgreader.app.ui.common.formatBytes
import com.wnacgreader.app.ui.theme.AppShapes
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/** 缓存上限的档位。一行一个 `ChoiceRow` —— 设置模块里没有滑杆，也不该为此新造一个。 */
private val CACHE_TIERS_MB = listOf(128, 256, 512, 1024, 2048)

/** 小于这个数就认为「没什么可清的」，把按钮置灰。 */
private const val NEGLIGIBLE_CACHE_BYTES = 1L shl 20

/**
 * 顶部那条整体比例条的高度。比卡片里那种行内进度条（4dp）厚不少 ——
 * 它要一次装下五个分类，太细了相邻两段根本分不开。
 */
private val USAGE_BAR_HEIGHT = Spacing.md

/** 段与段之间的缝。窄于这个值，相邻两段会糊成一片。 */
private val USAGE_BAR_GAP = 2.dp

/**
 * 五个分类的色阶。
 *
 * ⚠️ **只有蓝色一个色相**，靠透明度拉开 —— 项目设计系统明确定了「全局唯一的强调色」
 * （`Colors.kt` 的类注释第 3 条），四个分类没有四色可用。这不是偷懒，
 * 是**不能**为了一个存储页去破掉整套配色的规矩（那也是当初否掉饼图的理由之一）。
 *
 * 五档在深浅两种主题下都能分开，因为透明度是叠在卡片底色上的。
 */
private val SEGMENT_ALPHAS = listOf(1f, 0.72f, 0.52f, 0.36f, 0.22f)

/**
 * 存储管理。
 *
 * ## 版面
 *
 * 三块，各有标题：**存储占用**（整体比例条 + 明细）/ **缓存上限** / **清除缓存**。
 *
 * ## 它只统计应用私有目录，不等于系统设置里那个「应用」
 *
 * 安装包 + 图片缓存 + 已下载作品 + 数据库 + 设置。系统那边还含 odex / vdex 等应用看不到的部分，
 * 两个数字对不上是正常的 —— 页面上要写出来，不写用户会以为这里算错了。
 *
 * ## 下载的作品不能从这里清
 *
 * 它是用户主动要的离线内容，不是缓存。这里只显示占用 + 给一个去下载页的入口
 * （逐条 / 多选删除在那边，链路已经完整）。理由见 `docs/changes/storage-management.md`。
 *
 * ## 清缓存的反馈就是数字变成 0
 *
 * 项目里没有 Snackbar / Toast 通道（`GroupNameDialog` 的注释明确写过这一点），
 * 不为此新加一条。清完重新量一遍，占用自己掉下去，比弹一句「已清除」更有说服力。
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
        // ⚠️ 「已下载作品」这一项**不能**由 context 算出来：下载位置可以由用户改成
        // SAF 文件夹，而且迁移期间源和目标同时有数据（见 `measureStorage` 的说明）。
        usage = measureStorage(context, viewModel::downloadsBytes)
    }

    // 进页面量一次。量的时候要递归走目录，期间显示转圈 —— 下载多的话不是瞬间能回来的。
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
                    .verticalScroll(rememberScrollState()),
            ) {
                SettingSection(
                    title = "存储占用",
                    modifier = Modifier.padding(top = Spacing.sm),
                    hint = if (migrating) {
                        // ⚠️ 迁移中源和目标**同时**有数据，上面那个数字是两边之和 ——
                        // 不写明的话用户会以为占用凭空翻倍了。
                        "下载位置正在迁移，这里把原位置和新位置的占用**合在一起**算。" +
                            "搬完之后会回到正常。"
                    } else {
                        "只统计应用自己的数据。系统设置里的「应用大小」还包括解压出来的代码等，" +
                            "两边对不上是正常的。"
                    },
                ) {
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
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(start = Spacing.lg),
                    )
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
                            modifier = Modifier.weight(1f),
                        )
                        // 下载不是缓存，这里只给入口，删除动作留在下载页（那边有完整的
                        // 逐条 / 多选链路，也有写清了代价的二次确认）
                        AppTextButton(onClick = onOpenDownloads) { Text("去下载页管理") }
                    }
                }

                SettingSection(
                    title = "缓存上限",
                    modifier = Modifier.padding(top = Spacing.lg),
                    // ⚠️ 这句是必须的。Coil 的 DiskCache.maxSize 是 val，运行时改不了 ——
                    // 不写明的话用户会以为设了没生效。
                    hint = "下次打开应用时生效。已经缓存的部分不会立刻变，" +
                        "超出新上限后会自动淘汰最久没用过的。",
                ) {
                    CACHE_TIERS_MB.forEachIndexed { index, mb ->
                        val isDefault = mb == DEFAULT_CACHE_LIMIT_MB
                        ChoiceRow(
                            title = if (isDefault) "${mb.label()}（默认）" else mb.label(),
                            description = null,
                            selected = cacheLimitMb == mb,
                            onClick = { viewModel.setCacheLimitMb(mb) },
                            showDivider = index < CACHE_TIERS_MB.lastIndex,
                        )
                    }
                }

                SettingSection(
                    title = "清除缓存",
                    modifier = Modifier.padding(top = Spacing.lg, bottom = Spacing.lg),
                ) {
                    ClearCacheBlock(
                        cacheBytes = current.bytesOf(StorageKind.IMAGE_CACHE),
                        clearing = clearing,
                        onClear = { confirming = true },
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
            text = {
                Text(
                    "会删掉已缓存的 ${formatBytes(cacheBytes)} 图片，下次浏览时要重新下载。" +
                        // ⚠️ 这句不能省：用户最怕的就是把下好的作品一起清了
                        "已下载的作品不受影响。",
                )
            },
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

/** 分类圆点的直径。和 `SectionHeader` 的竖线一样属于**尺寸**而不是间距，单独命名。 */
private val DOT_SIZE = 10.dp

/** 百分比那一列的固定宽度，让五个数字右对齐成一列 —— 参差的数字列很难扫读。 */
private val PERCENT_WIDTH = 40.dp

/**
 * 这一块该用哪一档蓝。顺序 = [StorageKind.entries] 的声明顺序。
 *
 * 这个颜色**必须**和顶部整体比例条里对应那一段用的完全一致 ——
 * 那是把图例和明细对上的唯一线索。
 */
private fun StorageKind.segmentColor(base: Color): Color =
    base.copy(alpha = SEGMENT_ALPHAS.getOrElse(StorageKind.entries.indexOf(this)) { 1f })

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
 * 顶部那条**整体**比例条：一条里按占比分成五段。
 *
 * 它回答的是「一眼看上去，大头是谁」；下面的明细回答「具体多少」。
 * 两者解决的不是同一个问题，都要有 —— 只有明细的话，几行小字里那个 92%
 * 和 3% 的差别要靠读数字才发现。
 *
 * ⚠️ 占比为 0 的分类**不进这条**：`Modifier.weight(0f)` 会直接抛。
 * 那条分类在下面的明细里仍然保留（显示 0 B / 0%），只是不占地方。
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
 * 一行占用：色块 + 名称 + 字节数 + 百分比。
 *
 * 色块的颜色和上面那条整体比例条里的对应段**必须一致** —— 那是把图例和明细对上的唯一线索。
 *
 * 已下载作品那行不给「删除」入口（它是用户内容不是缓存），只在卡片底部有一个
 * 统一跳去下载页的按钮。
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
                .size(10.dp)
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
            // 固定宽度，让四个百分比右对齐成一列 —— 参差的数字列很难扫读
            textAlign = TextAlign.End,
            modifier = Modifier
                .padding(start = Spacing.sm)
                .width(PERCENT_WIDTH),
        )
    }
}

/**
 * 清缓存。**破坏性动作走 `SecondaryButton` 描边中性色**（同 `DownloadRow` 的删除），
 * 不给主色。
 */
@Composable
private fun ClearCacheBlock(cacheBytes: Long, clearing: Boolean, onClear: () -> Unit) {
    // 没有东西可清就不给点。同 `AlbumActions` 里那条「一字节都没下就别拿破坏性弹窗吓人」。
    val hasSomething = cacheBytes >= NEGLIGIBLE_CACHE_BYTES

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = if (hasSomething) {
                "把已缓存的图片删掉，腾出 ${formatBytes(cacheBytes)}。"
            } else {
                "现在没有可清的缓存。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SecondaryButton(
            onClick = onClear,
            modifier = Modifier.fillMaxWidth(),
            enabled = hasSomething && !clearing,
        ) {
            Text(if (clearing) "正在清除…" else "清除图片缓存")
        }
    }
}

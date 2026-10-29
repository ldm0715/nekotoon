package com.nekotoon.app.ui.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Downloading
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.nekotoon.app.ui.common.CountPill
import com.nekotoon.app.ui.common.PillButton
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 下载页顶部那条：左边队列读数，右边「已缓存」入口。
 *
 * ## 左边为什么是两个**图标 + 数字**的胶囊，而不是一句话
 *
 * 与逐行状态同一套理由（`DownloadFormat.kt` 的 `statusIcon`）：「下载中 / 排队中 / 等待下载」
 * 只靠文字的话扫过去是一片，而这一页最常见的动作恰恰是「扫一眼看还有多少在跑」。
 * 两个字形也是**逐行那一套**（`Downloading` / `HourglassEmpty`），不另造一对。
 * 数字在图标右边 —— 图标是标签，数字是值。
 *
 * ⚠️ 图标替代了文字，所以两个胶囊都传了 `iconDescription`，读屏才念得出「下载中 / 等待」，
 * 否则只剩一个光秃秃的数字。
 *
 * ## 它和 `SelectionToolbar` **共用同一个槽位**，互斥显示
 *
 * 两条都是 `Spacing.sm` + `Sizes.ToolbarHeight` = **56dp**，所以进 / 出多选时列表与空态
 * 一个像素都不动。⚠️ **改这里的高度必须同改 `SelectionToolbar`** —— 差 8dp 就是
 * 「一进多选整页跳一下」。
 *
 * 两者**不能叠起来**（这条常驻 + 多选时再插一条 = 112dp）：`Box(weight(1f))` 的上沿就是
 * 列表的基准，它动多少行就动多少；而且空态那 56dp 也会被 `StateLayout` 的窗口居中补偿
 * 顶回去，等于两头都在动。
 *
 * ## 为什么队列空了也常驻
 *
 * `ListToolbar` 那条「空列表不摆动作」的前提在这里不成立：那条撤掉的是**定义上不可能执行**
 * 的动作，而右边这枚在队列空时**恰恰最有用**（都下完了才想看已缓存）。撤掉还会让顶部这一格
 * 在删掉最后一条的同一帧凭空消失。
 *
 * ## 读数口径
 *
 * [runningCount] = `RUNNING`（正在跑）；[waitingCount] = 队列里其余全部，即
 * `QUEUED` / `PAUSED` / `FAILED` / `CANCELLED`。两者之和就是队列条数 —— 所以**没有**单独
 * 一个「总数」参数，空队列就是两个都是 0。
 *
 * **失败项也算在「等待」里**：顶部报的是「还剩多少没下完」，而失败的原因在逐行那一句上
 * （那边已经是全页最响的东西 —— 红图标 + 红色文案）。⚠️ 这里的「等待」与逐行文案里
 * `PAUSED` 的「等待下载」（`DownloadFormat.kt`）**不是一件事**：这个词现在只出现在读屏里，
 * 屏幕上已经被沙漏代替了。
 */
@Composable
internal fun DownloadsSummaryBar(
    runningCount: Int,
    waitingCount: Int,
    /** `null` = 不显示「已缓存」入口（合集下载页没有这一栏）。 */
    onGoCached: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /**
     * 紧跟在二级页顶栏下面时传 `true`：去掉自带的 8dp 上留白。
     * 顶栏自己已经留了 12dp，再叠一层会让读数条看起来悬在半空（合集下载页踩过）。
     */
    flushTop: Boolean = false,
    /** 合集下载页才有：跳到正在下载的那一话。`null` = 当前没有在下载的，不显示。 */
    onLocate: (() -> Unit)? = null,
) {
    val empty = runningCount == 0 && waitingCount == 0

    Row(
        modifier = modifier
            .fillMaxWidth()
            // 和 `SelectionToolbar` / `ListToolbar` 一样自带这 8dp（紧跟顶栏时由 flushTop 去掉）
            .then(if (flushTop) Modifier else Modifier.padding(top = Spacing.sm))
            .height(Sizes.ToolbarHeight)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 权重挂在**包胶囊的 Box** 上，右边的入口作为非权重子项先按整行宽测完，
        // 长读数挤不瘪它（同 `ListToolbar`）。
        //
        // ⚠️ 这一组四颗胶囊**必须等高**（都走默认的 32dp）：它们是同一行里并排的一撮，
        // 差 4dp 就看得出错位。字号那一档由 `PillContent` 统一压到 12sp，
        // 所以它们虽然和工具条的图标键同为 32dp，块头并不会压过去。
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (empty) {
                    CountPill("队列为空")
                } else {
                    CountPill("$runningCount", icon = RunningIcon, iconDescription = "下载中")
                    CountPill("$waitingCount", icon = WaitingIcon, iconDescription = "等待")
                }
            }
        }

        if (onLocate != null) {
            PillButton(
                text = "定位",
                icon = Icons.Outlined.MyLocation,
                onClick = onLocate,
            )
        }

        if (onGoCached != null) {
            // ⚠️ 带文字而不是 `IconButtonSurface`：⬇✓ 那个字形在 `AlbumCover` 里已经是
            // 「这本已下完」的**角标**语义，挪到这里当导航是在一个定义过的字形上叠第二层意思；
            // 而工具条右端在这套件里的既有含义是「页内视图 / 模式动作」，
            // 一枚只有图标的键放在那儿会被读成「切到某个视图」。
            PillButton(
                text = "已缓存",
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                onClick = onGoCached,
            )
        }
    }
}

/**
 * 两个读数用的字形。**与逐行状态那一套同源**（`DownloadFormat.statusIcon`）：
 * `RUNNING` 就是向下箭头、`QUEUED` 就是沙漏 —— 顶部和列里认的是同一个图形。
 */
private val RunningIcon = Icons.Outlined.Downloading
private val WaitingIcon = Icons.Outlined.HourglassEmpty

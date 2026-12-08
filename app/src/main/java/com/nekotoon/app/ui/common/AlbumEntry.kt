package com.nekotoon.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.nekotoon.app.data.api.dto.AlbumBrief
import com.nekotoon.app.ui.theme.Motion

/**
 * 列表**一次内容变化**的入场状态，`AlbumGrid` / `AlbumList` 共用。
 *
 * - [isFresh] 回答「这一项要不要播」。按 id 记账，于是追加时只有新来的那几项播，
 *   而滚出屏幕又被组合回来的项（`remember` 重跑、账还在）不会重播。
 * - [whole] 回答「这批是不是整个换掉」。整批才按行号错峰 —— 追加是滚动触发的，
 *   那会儿视口里只露两三条新内容，错峰读出来是「有点迟」而不是「一行行铺开」。
 */
@Stable
internal class EntryBatch internal constructor(
    /** 0→1 的入场进度。全部项读同一条，各自按行号取自己那一小段（[entryProgress]）。 */
    val timeline: Animatable<Float, AnimationVector1D>,
    /** 整批换掉（按行错峰）还是追加（一起浮）。 */
    val whole: Boolean,
    private val played: MutableSet<Long>,
) {
    /**
     * 这一项是不是第一次出现。
     *
     * ⚠️ **只在组合期调，且必须包在 `remember(id, batch)` 里** —— 它会往记账里加一笔，
     * 每次重组都调就等于把「新来的」判成「见过的」，谁都不播。
     */
    fun isFresh(id: Long): Boolean = played.add(id)
}

/**
 * 建一份当前批次的入场状态。
 *
 * ⚠️ 这里两个 `remember` 的 key **不同，不能合并**：
 * - 记账随 [entryBatch] 走 —— 整批换新清空，追加原样留着。
 * - 时间轴与「整批/追加」随 [albums] 走 —— 列表一变就是新的一条，初值 0，
 *   新项挂上去时读到的正是起点，不会先闪一帧完整状态再跳回去。
 *
 * `seenBatch` 走 `rememberSaveable` 是为了**从详情页返回**那条路：那时整页重新组合、
 * 普通 `remember` 全丢，而列表内容原封不动 —— 靠它认出「这一批已经播过」，
 * 于是现有内容全部直接记为已播。NavHost 会保住下层条目的 saved state
 * （`AlbumListPane` 的滚动位置就是这么恢复的）。
 */
@Composable
internal fun rememberEntryBatch(
    entryBatch: Int,
    albums: List<AlbumBrief>,
): EntryBatch = rememberEntryBatchByIds(
    entryBatch = entryBatch,
    ids = remember(albums) { albums.map { it.id } },
)

/** 通用版批次入场协调器（按作品 ID 列表记账），供非 `AlbumBrief` 列表共用。 */
@Composable
internal fun rememberEntryBatchByIds(
    entryBatch: Int,
    ids: List<Long>,
): EntryBatch {
    var seenBatch by rememberSaveable { mutableStateOf(Int.MIN_VALUE) }
    val played = remember(entryBatch) {
        if (entryBatch != seenBatch) mutableSetOf()
        else ids.toMutableSet()
    }
    LaunchedEffect(entryBatch) { seenBatch = entryBatch }

    val batch = remember(ids) {
        EntryBatch(
            timeline = Animatable(0f),
            whole = played.isEmpty(),
            played = played,
        )
    }
    LaunchedEffect(batch.timeline) {
        batch.timeline.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = Motion.EntryStagger.TotalMillis,
                easing = Motion.Easing.Decelerate,
            ),
        )
    }
    return batch
}

/**
 * 一项在时间轴上的进度：0 = 还没起步，1 = 已就位。
 *
 * [row] 是它在**本批**里的行号（网格 = 下标 / 列数，列表 = 下标）。
 * 超过 [Motion.EntryStagger.MaxRowSteps] 的行不再往后排。
 */
internal fun entryProgress(timeline: Float, row: Int): Float {
    val start = row.coerceAtMost(Motion.EntryStagger.MaxRowSteps) *
        Motion.EntryStagger.RowStepMillis
    val elapsed = timeline * Motion.EntryStagger.TotalMillis - start
    return (elapsed / Motion.EntryStagger.ItemMillis).coerceIn(0f, 1f)
}

/**
 * 一项的入场浮入：淡入 + 从下方 [liftPx] 浮到落点。
 *
 * ⚠️ [timeline] 是在**绘制期**读的（`graphicsLayer` 的 lambda 里）——
 * 每帧只失效绘制，不重组列表。
 */
internal fun Modifier.entryFloat(
    timeline: Animatable<Float, AnimationVector1D>,
    row: Int,
    liftPx: Float,
): Modifier = graphicsLayer {
    val progress = entryProgress(timeline.value, row)
    alpha = progress
    translationY = (1f - progress) * liftPx
}

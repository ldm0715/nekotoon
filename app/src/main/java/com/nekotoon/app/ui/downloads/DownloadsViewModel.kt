package com.nekotoon.app.ui.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nekotoon.app.data.db.DownloadEntity
import com.nekotoon.app.data.db.DownloadStatus
import com.nekotoon.app.data.db.QueueRow
import com.nekotoon.app.data.download.DownloadScheduler
import com.nekotoon.app.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class DownloadsUiState(
    /**
     * 待下载队列：**除已下载之外的全部**。
     *
     * 下完的会自己从这里消失，去书架「已缓存」那一栏 —— 队列会排空，
     * 这也是「加入队列」这个心智模型的自然结果。
     */
    val queue: List<QueueRow> = emptyList(),
    /** 多选模式。 */
    val selecting: Boolean = false,
    /**
     * 选中的 aid。
     *
     * ⚠️ **永远是 [queue] 的子集**（在 [state] 里按当前可见项求交）。不这样做的话，
     * 选中项自己下完了、从队列里消失之后，那个 aid 还留在集合里 ——
     * 「删除」会删掉**屏幕外**的条目。这是这类界面最容易出的事故，
     * 而求交让它**在构造上不可能发生**，比在「条目消失时删一次」更难写错。
     */
    val selected: Set<Long> = emptySet(),
) {
    val selectedCount: Int get() = selected.size

    /**
     * 选中的项里**点「开始下载」真正会动**的那些。
     *
     * 全为 0 时按钮该是禁用的 —— 选中的都是已经在排队 / 正在下的，
     * 点了不会有任何变化。
     */
    val startableCount: Int
        get() = queue.count { it.download.aid in selected && it.download.status.canStart }

    val allSelected: Boolean get() = queue.isNotEmpty() && selected.size == queue.size

    /** 正在下载的条数。顶部那条读数用它，见 `DownloadsSummaryBar`。 */
    val runningCount: Int get() = queue.count { it.download.status == DownloadStatus.RUNNING }

    /**
     * 队列里除「下载中」以外的条数（排队中 / 等待 / 失败 / 已取消）。
     *
     * ⚠️ 直接用减法而不是再数一遍：两个桶加起来必须恒等于 [queue] 的条数，
     * 否则顶部读数会和列表对不上。
     */
    val waitingCount: Int get() = queue.size - runningCount
}

class DownloadsViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.downloadRepo

    /** 只装本地 UI 状态，条目本身来自 Room。 */
    private data class Local(
        val selecting: Boolean = false,
        val selected: Set<Long> = emptySet(),
    )

    private val local = MutableStateFlow(Local())

    /**
     * ⚠️ `WhileSubscribed` 而不是 `Eagerly`：Room 的 Flow 是**激活的查询**，
     * 这条还带 `CASE` 排序，没有必要让它在用户离开这一页后继续重跑。
     */
    val state: StateFlow<DownloadsUiState> =
        combine(repo.observeQueue(), local) { queue, local ->
            val ids = queue.mapTo(HashSet(queue.size)) { it.download.aid }
            DownloadsUiState(
                queue = queue,
                selecting = local.selecting,
                // 求交保证「选中集 ⊆ 可见集」。已经满足时复用原实例，
                // 否则每次 combine 都产出新 Set，下游会白白重组。
                selected = if (ids.containsAll(local.selected)) local.selected else local.selected intersect ids,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DownloadsUiState())

    fun setSelecting(selecting: Boolean) {
        local.update { it.copy(selecting = selecting, selected = emptySet()) }
    }

    fun toggleSelection(aid: Long) {
        local.update {
            it.copy(selected = if (aid in it.selected) it.selected - aid else it.selected + aid)
        }
    }

    /** 多选态下点击合集卡：组内已全选则全部取消，否则全部选中。 */
    fun toggleSelectionMany(aids: List<Long>) {
        if (aids.isEmpty()) return
        val targets = aids.toSet()
        local.update { current ->
            val next = if (current.selected.containsAll(targets)) {
                current.selected - targets
            } else {
                current.selected + targets
            }
            current.copy(selected = next)
        }
    }

    fun toggleSelectAll() {
        val all = state.value.queue.map { it.download.aid }.toSet()
        local.update { it.copy(selected = if (it.selected.size == all.size) emptySet() else all) }
    }

    // ---- 队列操作 ----

    /** 全部开始，顺序按页面卡片顺序到合集内话序排列。 */
    fun startAll() {
        val aids = downloadOrder(state.value.queue)
        if (aids.isEmpty()) return
        DownloadScheduler.startMany(container.appContext, repo, container.appScope, aids)
    }

    fun pauseAll() = DownloadScheduler.pauseAll(container.appContext, repo, container.appScope)

    fun start(aid: Long) = DownloadScheduler.start(container.appContext, repo, container.appScope, aid)

    fun pause(aid: Long) = DownloadScheduler.pause(container.appContext, repo, container.appScope, aid)

    /** 按话序启动指定合集里可开始的章节。 */
    fun startMany(aids: List<Long>) {
        if (aids.isEmpty()) return
        val targets = aids.toSet()
        val startable = state.value.queue
            .filter { it.download.aid in targets && it.download.status.canStart }
            .mapTo(HashSet()) { it.download.aid }
        if (startable.isEmpty()) return
        val ordered = downloadOrder(state.value.queue).filter { it in startable }
        DownloadScheduler.startMany(container.appContext, repo, container.appScope, ordered)
    }

    /** 只暂停指定合集里正在下载或排队的章节，不影响其他作品。 */
    fun pauseMany(aids: List<Long>) {
        if (aids.isEmpty()) return
        val targets = aids.toSet()
        state.value.queue
            .filter { it.download.aid in targets && it.download.status.canPause }
            .forEach { DownloadScheduler.pause(container.appContext, repo, container.appScope, it.download.aid) }
    }

    /**
     * ⚠️ **不可逆**，删记录 + 删已下的文件。调用方必须先弹 `AlertDialog` 二次确认。
     *
     * 名单由调用方传进来（对话框打开时的那一份快照），不读当前选中集 ——
     * 对话框开着的时候选中项可能下完了从队列消失，那样用户确认删除的对象
     * 会和对话框上写的不是同一批。
     */
    fun removeMany(aids: List<Long>) {
        if (aids.isEmpty()) return
        aids.forEach {
            DownloadScheduler.remove(container.appContext, repo, container.appScope, it)
        }
        local.update { it.copy(selected = it.selected - aids.toSet()) }
    }

    /**
     * 多选「开始下载」—— 把选中项里还能开始的标记为排队并开跑。
     *
     * 已经在排队 / 正在下的会被 [DownloadStatus.canStart] 筛掉（按钮在那时本来就是
     * 禁用的），DAO 那边的条件 UPDATE 还会再兜一次底 —— 查 UI 状态到真正写入之间
     * 状态是会变的。
     */
    fun startSelected() {
        val selected = state.value.selected
        val startable = state.value.queue
            .filter { it.download.aid in selected && it.download.status.canStart }
            .mapTo(HashSet()) { it.download.aid }
        if (startable.isEmpty()) return
        // 先取整页顺序再筛，合集卡的位置不会因为组内某几话不可开始而漂移
        val aids = downloadOrder(state.value.queue).filter { it in startable }
        DownloadScheduler.startMany(container.appContext, repo, container.appScope, aids)
        local.update { it.copy(selected = emptySet()) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { DownloadsViewModel(container) }
        }
    }
}

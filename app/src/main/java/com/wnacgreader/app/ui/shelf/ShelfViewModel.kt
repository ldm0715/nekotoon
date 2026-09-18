package com.wnacgreader.app.ui.shelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.ShelfRow
import com.wnacgreader.app.data.prefs.AlbumViewMode
import com.wnacgreader.app.data.repo.LibraryRepo
import com.wnacgreader.app.di.AppContainer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ShelfViewModel(private val container: AppContainer) : ViewModel() {

    private val library: LibraryRepo = container.libraryRepo

    /**
     * ⚠️ 用 `WhileSubscribed` 而不是 `Eagerly`：Room 的 Flow 是**激活的查询**，
     * 用 Eagerly 的话即使用户停在别的 tab，这几条查询也会一直跟着库变化重跑。
     */
    val favorites: StateFlow<List<ShelfRow>> = library.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<ShelfRow>> = library.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 「已缓存」tab。**只列下完的** —— 下载的任务管理全在底部那个「下载」tab，
     * 这里只回答「本机上有哪些能断网读」。
     */
    val cached: StateFlow<List<DownloadEntity>> = container.downloadRepo.observeDone()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 收藏 / 浏览记录共用**一个**设置 —— 它们在同一个页面里，只是两个 tab。
     * 「缓存下载」不参与：那一列有进度条和操作按钮，网格形态根本装不下。
     *
     * ⚠️ 不调 `pager.refresh()` 之类 —— 视图模式是纯展示态。
     * `Eagerly` 是有意的取舍 —— 代价与「为什么不改 `WhileSubscribed`」
     * 见 `BrowseViewModel.viewMode` 上那段说明（注意这条和上面 [favorites] 那条
     * 用的是同一个枚举值、但理由不同，别混）。
     */
    val viewMode: StateFlow<AlbumViewMode> = container.settings.shelfViewMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, AlbumViewMode.GRID)

    fun setViewMode(mode: AlbumViewMode) {
        viewModelScope.launch { container.settings.setShelfViewMode(mode) }
    }

    /**
     * ⚠️ 不可逆。调用方必须先弹 `AlertDialog` 二次确认。
     *
     * 这里只删内容不取消任务 —— 「已缓存」列出的都是 `DONE`，本来就没有在跑的 work。
     * 要连任务一起处理（比如删一本正在下的）请走下载页，那边用的是
     * `DownloadScheduler.remove`。
     */
    fun deleteDownload(aid: Long) {
        viewModelScope.launch { runCatching { container.downloadRepo.deleteLocal(aid) } }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ShelfViewModel(container) }
        }
    }
}

package com.wnacgreader.app.ui.shelf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.ShelfRow
import com.wnacgreader.app.data.download.DownloadScheduler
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

    val downloads: StateFlow<List<DownloadEntity>> = container.downloadRepo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun pauseDownload(aid: Long) = DownloadScheduler.pause(
        container.appContext,
        container.downloadRepo,
        container.appScope,
        aid,
    )

    fun cancelDownload(aid: Long) = DownloadScheduler.cancel(
        container.appContext,
        container.downloadRepo,
        container.appScope,
        aid,
    )

    /** 从 PAUSED / FAILED / CANCELLED 继续。已下好的页会被 Worker 跳过。 */
    fun resumeDownload(item: DownloadEntity) {
        DownloadScheduler.enqueue(
            context = container.appContext,
            repo = container.downloadRepo,
            scope = container.appScope,
            aid = item.aid,
            title = item.title,
            cover = item.cover,
            pageCount = item.pageCount,
        )
    }

    /** ⚠️ 不可逆。调用方必须先弹 `AlertDialog` 二次确认。 */
    fun deleteDownload(aid: Long) {
        viewModelScope.launch { runCatching { container.downloadRepo.deleteLocal(aid) } }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ShelfViewModel(container) }
        }
    }
}

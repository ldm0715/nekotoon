package com.wnacgreader.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.api.dto.AlbumDetail
import com.wnacgreader.app.data.db.DownloadEntity
import com.wnacgreader.app.data.db.ProgressEntity
import com.wnacgreader.app.data.download.DownloadScheduler
import com.wnacgreader.app.data.repo.DetailRepo
import com.wnacgreader.app.data.repo.DownloadRepo
import com.wnacgreader.app.data.repo.LibraryRepo
import com.wnacgreader.app.data.repo.ReaderPage
import com.wnacgreader.app.data.repo.ReaderRepo
import com.wnacgreader.app.data.repo.toEntity
import com.wnacgreader.app.di.AppContainer
import com.wnacgreader.app.ui.common.friendlyMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 详情页预览九宫格要几张。8 张 + 1 个「查看全部」正好是 3×3。 */
private const val PREVIEW_COUNT = 8

data class DetailUiState(
    val detail: AlbumDetail? = null,
    val loading: Boolean = false,
    val error: String? = null,
    /** 本地收藏状态。**不能用 `detail.faved`** —— 那是服务端字段，匿名访问恒为 0。 */
    val favorite: Boolean = false,
    val progress: ProgressEntity? = null,
    val download: DownloadEntity? = null,
    /** 内容预览用的前几张页图。它是增值信息，拿不到不影响详情页可用。 */
    val previewPages: List<ReaderPage> = emptyList(),
    val previewLoading: Boolean = false,
    val previewError: String? = null,
) {
    /** 读过至少一页才算「继续阅读」。读到第 0 页和根本没读过是两回事。 */
    val resumePage: Int? get() = progress?.pageIndex?.takeIf { it > 0 }
}

class DetailViewModel(
    private val container: AppContainer,
    private val aid: Long,
) : ViewModel() {

    private val repo: DetailRepo = container.detailRepo
    private val library: LibraryRepo = container.libraryRepo
    private val readerRepo: ReaderRepo = container.readerRepo
    private val downloads: DownloadRepo = container.downloadRepo

    private val _state = MutableStateFlow(DetailUiState(loading = true))
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            library.observeFavorite(aid).collect { faved ->
                _state.update { it.copy(favorite = faved) }
            }
        }
        viewModelScope.launch {
            container.downloadRepo.observe(aid).collect { item ->
                _state.update { it.copy(download = item) }
            }
        }
        viewModelScope.launch {
            val saved = runCatching { library.progressOf(aid) }.getOrNull()
            _state.update { it.copy(progress = saved) }
        }
        load()
    }

    fun load() {
        if (_state.value.loading && _state.value.detail != null) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { repo.detail(aid) }
                .onSuccess { detail ->
                    _state.update { it.copy(detail = detail, loading = false) }
                    // 记一笔浏览：写元数据 + 刷 viewedAt。书架靠这张表取标题和封面。
                    runCatching { library.recordViewed(detail) }
                }
                .onFailure { e ->
                    _state.update { s -> s.copy(loading = false, error = e.friendlyMessage()) }
                }
        }
        loadPreview()
    }

    /**
     * 拉内容预览用的前几张页图。
     *
     * ⚠️ **和接口线路、图片线路都不同，这里没法复用阅读器已经拉过的列表** ——
     * 阅读器是另一个页面、另一个 ViewModel，而且 `verify` 是短时效签名
     * （实测按 6 小时 UTC 网格轮换），本来也不能缓存 URL。
     *
     * 顺序和阅读器一致：**本地下载完整就直接用本地文件**（离线也能看预览），
     * 否则联网拉，并给已下载的那部分逐页打上本地标记。
     *
     * 失败**不影响详情页本身** —— 预览是增值信息，只在它那一块显示一句错误。
     */
    private fun loadPreview() {
        _state.update { it.copy(previewLoading = true, previewError = null) }
        viewModelScope.launch {
            runCatching {
                downloads.localPagesOrNull(aid)
                    ?: downloads.overlayLocal(aid, readerRepo.pages(aid))
            }
                .onSuccess { pages ->
                    _state.update {
                        it.copy(
                            previewPages = pages.take(PREVIEW_COUNT),
                            previewLoading = false,
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { it.copy(previewLoading = false, previewError = e.friendlyMessage()) }
                }
        }
    }

    /** 预览那一块的重试。不重拉详情本身 —— 详情已经拿到了。 */
    fun retryPreview() = loadPreview()

    fun toggleFavorite() {
        val detail = _state.value.detail ?: return
        val next = !_state.value.favorite
        // 乐观更新：`observeFavorite` 的 Flow 很快会推回权威值，这里只是让按钮立刻响应
        _state.update { it.copy(favorite = next) }
        viewModelScope.launch {
            runCatching {
                library.setFavorite(aid = aid, album = detail.toEntity(System.currentTimeMillis()), favorite = next)
            }
        }
    }

    /** 开始下载。已下好的页会被 Worker 跳过，所以重复点也是安全的。 */
    fun startDownload() {
        val detail = _state.value.detail ?: return
        DownloadScheduler.enqueue(
            context = container.appContext,
            repo = container.downloadRepo,
            scope = container.appScope,
            aid = aid,
            title = detail.title,
            cover = detail.cover,
            pageCount = detail.pages,
        )
    }

    fun pauseDownload() = DownloadScheduler.pause(
        container.appContext,
        container.downloadRepo,
        container.appScope,
        aid,
    )

    fun cancelDownload() = DownloadScheduler.cancel(
        container.appContext,
        container.downloadRepo,
        container.appScope,
        aid,
    )

    companion object {
        fun factory(container: AppContainer, aid: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { DetailViewModel(container, aid) }
        }
    }
}

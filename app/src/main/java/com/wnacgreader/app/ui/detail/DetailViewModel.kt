package com.wnacgreader.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.api.dto.AlbumDetail
import com.wnacgreader.app.data.repo.DetailRepo
import com.wnacgreader.app.ui.common.friendlyMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DetailUiState(
    val detail: AlbumDetail? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

class DetailViewModel(
    private val repo: DetailRepo,
    private val aid: Long,
) : ViewModel() {

    private val _state = MutableStateFlow(DetailUiState(loading = true))
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (_state.value.loading && _state.value.detail != null) return
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            runCatching { repo.detail(aid) }
                .onSuccess { _state.value = DetailUiState(detail = it) }
                .onFailure { _state.value = DetailUiState(loading = false, error = it.friendlyMessage()) }
        }
    }

    companion object {
        fun factory(repo: DetailRepo, aid: Long): ViewModelProvider.Factory = viewModelFactory {
            initializer { DetailViewModel(repo, aid) }
        }
    }
}

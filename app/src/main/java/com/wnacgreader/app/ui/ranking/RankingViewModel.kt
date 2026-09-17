package com.wnacgreader.app.ui.ranking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.api.dto.RankingType
import com.wnacgreader.app.data.repo.BrowseRepo
import com.wnacgreader.app.ui.common.AlbumsPager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RankingViewModel(private val repo: BrowseRepo) : ViewModel() {

    private val _type = MutableStateFlow(RankingType.WEEK)
    val type: StateFlow<RankingType> = _type.asStateFlow()

    val pager = AlbumsPager(viewModelScope) { page -> repo.ranking(_type.value, page) }

    init {
        pager.refresh()
    }

    /**
     * ⚠️ `type` 传错值服务端会**静默回退**到默认榜而不是报错，
     * 所以这里只允许枚举里的值，杜绝传错。
     */
    fun selectType(value: RankingType) {
        if (_type.value == value) return
        _type.value = value
        pager.refresh()
    }

    companion object {
        fun factory(repo: BrowseRepo): ViewModelProvider.Factory = viewModelFactory {
            initializer { RankingViewModel(repo) }
        }
    }
}

package com.wnacgreader.app.ui.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wnacgreader.app.data.api.dto.CategoryNode
import com.wnacgreader.app.data.repo.BrowseRepo
import com.wnacgreader.app.ui.common.AlbumsPager
import com.wnacgreader.app.ui.common.friendlyMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryTreeUiState(
    val tree: List<CategoryNode> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

class BrowseViewModel(private val repo: BrowseRepo) : ViewModel() {

    private val _tree = MutableStateFlow(CategoryTreeUiState(loading = true))
    val tree: StateFlow<CategoryTreeUiState> = _tree.asStateFlow()

    /** 当前选中的顶级分类，`null` 表示还没选（用「全部分類」）。 */
    private val _selectedTop = MutableStateFlow<CategoryNode?>(null)
    val selectedTop: StateFlow<CategoryNode?> = _selectedTop.asStateFlow()

    private val _selectedCateId = MutableStateFlow(0)
    val selectedCateId: StateFlow<Int> = _selectedCateId.asStateFlow()

    val pager = AlbumsPager(viewModelScope) { page -> repo.albums(_selectedCateId.value, page) }

    init {
        loadTree()
    }

    fun loadTree() {
        if (_tree.value.loading && _tree.value.tree.isNotEmpty()) return
        _tree.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { repo.categoryTree() }
                .onSuccess { data ->
                    // 分类可能增减，所以动态取树而不是写死 ID 表
                    _tree.value = CategoryTreeUiState(tree = data.tree)
                    if (data.tree.isNotEmpty() && _selectedTop.value == null) selectTop(data.tree.first())
                    pager.refresh()
                }
                .onFailure { e ->
                    _tree.update { it.copy(loading = false, error = e.friendlyMessage()) }
                }
        }
    }

    fun selectTop(node: CategoryNode) {
        _selectedTop.value = node
        // 顶级分类自身也能作为条件（如「寫真&Cosplay」没有子分类）
        selectCate(node.id)
    }

    fun selectCate(cateId: Int) {
        _selectedCateId.value = cateId
        pager.refresh()
    }

    companion object {
        fun factory(repo: BrowseRepo): ViewModelProvider.Factory = viewModelFactory {
            initializer { BrowseViewModel(repo) }
        }
    }
}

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

    private val _tree = MutableStateFlow(CategoryTreeUiState())
    val tree: StateFlow<CategoryTreeUiState> = _tree.asStateFlow()

    /**
     * 当前的分类条件。
     *
     * **初值 `0` 就是「全部分類」** —— 服务端把 `{id: 0, name: "全部分類"}` 放在
     * `category_tree` 的树顶（见 `docs/api.md`），`cate=0` 也是首页那些版块用的
     * `cate_id`。所以不需要任何「加载完树再自动选一个」的动作。
     *
     * ⚠️ 以前这里加载完树会 `selectTop(tree.first())` —— 既多余（结果就是 0，
     * 和初值一样），又脆弱（依赖树的第一项恰好是「全部分類」）。
     * 同时那个 `selectedTop` 状态从来没有任何 UI 读，一并删了。
     */
    private val _selectedCateId = MutableStateFlow(0)
    val selectedCateId: StateFlow<Int> = _selectedCateId.asStateFlow()

    val pager = AlbumsPager(viewModelScope) { page -> repo.albums(_selectedCateId.value, page) }

    init {
        loadTree()
    }

    fun loadTree() {
        if (_tree.value.loading) return
        _tree.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { repo.categoryTree() }
                .onSuccess { data ->
                    // 分类可能增减，所以动态取树而不是写死 ID 表
                    _tree.value = CategoryTreeUiState(tree = data.tree)
                    pager.refresh()
                }
                .onFailure { e ->
                    _tree.update { it.copy(loading = false, error = e.friendlyMessage()) }
                }
        }
    }

    /**
     * 换分类条件。
     *
     * 只有「二级子分类」和「本身就是最终条件的一级分类（如全部分類）」会走到这里 ——
     * 点开一个带子类的一级分类只是浏览它的子项，不换条件。
     * 见 [CategoryPickerSheet] 的说明。
     */
    fun selectCate(cateId: Int) {
        if (_selectedCateId.value == cateId) return
        _selectedCateId.value = cateId
        pager.refresh()
    }

    companion object {
        fun factory(repo: BrowseRepo): ViewModelProvider.Factory = viewModelFactory {
            initializer { BrowseViewModel(repo) }
        }
    }
}

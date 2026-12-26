package com.nekotoon.app.ui.common

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** 隐藏期间的多次账号或屏蔽变更合并为一次刷新。 */
internal class ContentRefresh(scope: CoroutineScope, changes: Flow<*>, private val reload: () -> Unit) {
    private var visible = false
    private var pending = false

    init {
        scope.launch {
            changes.collect {
                pending = true
                refreshIfVisible()
            }
        }
    }

    fun setVisible(value: Boolean) {
        visible = value
        refreshIfVisible()
    }

    private fun refreshIfVisible() {
        if (!visible || !pending) return
        pending = false
        reload()
    }
}

@Composable
internal fun ContentRefreshEffect(refresh: ContentRefresh, active: Boolean = true) {
    if (!active) return
    LifecycleResumeEffect(refresh) {
        refresh.setVisible(true)
        onPauseOrDispose { refresh.setVisible(false) }
    }
}

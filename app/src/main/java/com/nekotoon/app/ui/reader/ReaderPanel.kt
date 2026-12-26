package com.nekotoon.app.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nekotoon.app.ui.common.GroupScroll
import com.nekotoon.app.ui.common.ImmersiveDialogWindow
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.tabletLayout

/** 阅读设置与 AI 控件共用透明背景，保留页图的实际亮度与颜色。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderPanel(
    closeLabel: String,
    onDismiss: () -> Unit,
    header: @Composable RowScope.() -> Unit,
    action: (@Composable (close: () -> Unit) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    if (!tabletLayout) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            scrimColor = Color.Transparent,
        ) {
            ImmersiveDialogWindow()
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)
                    .navigationBarsPadding().animateContentSize(Motion.settleSize),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    header()
                    action?.invoke(onDismiss)
                }
                GroupScroll { content() }
            }
        }
        return
    }

    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { visibility.targetState = false }
    // 弹窗退到右侧后再通知宿主移除，避免退出动画被提前截断。
    if (!visibility.targetState && visibility.isIdle) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val panelWidth = minOf(Sizes.TabletReaderSettingsWidth, maxWidth * 0.6f)
        val panelHeight = maxHeight - Spacing.section * 2
        Popup(
            alignment = Alignment.CenterEnd,
            onDismissRequest = close,
            properties = PopupProperties(focusable = true),
        ) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = slideInHorizontally(Motion.pageOffset) { it },
                exit = slideOutHorizontally(Motion.pageOffset) { it },
            ) {
                Surface(
                    modifier = Modifier.padding(end = Spacing.xl).width(panelWidth).heightIn(max = panelHeight),
                    shape = AppShapes.Sheet,
                    color = MaterialTheme.colorScheme.cardContainer,
                    border = BorderStroke(Spacing.divider, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.animateContentSize(Motion.settleSize).padding(Spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            header()
                            action?.invoke(close)
                            IconButton(onClick = close) {
                                Icon(Icons.Filled.Close, contentDescription = closeLabel)
                            }
                        }
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

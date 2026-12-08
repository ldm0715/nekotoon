package com.nekotoon.app.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.nekotoon.app.ui.common.ImmersiveDialogWindow
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/**
 * 长按页图弹出的动作面板。
 *
 * 形态取自阅读器里**已有的**那次长按 —— 长按顶栏收藏键弹 `FavoriteGroupPickerSheet`，
 * 也是 `ModalBottomSheet`。同一屏上两处长按弹出同一种东西。
 *
 * ## 为什么只有一行动作也要开会话
 *
 * 这是「对一件具体的东西做一件事」的语境（哪一页、做什么），不是工具栏上的一枚常驻键。
 * 标题行那个页码是必须的：**双页模式一屏两张**，用户得知道弹的是哪半张。
 *
 * ## 两处与 `ReaderSettingsSheet` 逐字相同
 *
 * - **`scrimColor = Color.Transparent`**：阅读器整屏是黑的，默认那层黑遮罩只会把画面再压暗一遍。
 * - **行件不用 `SettingsRow` / `SettingsCard`**：那是一套设置**页**的语言（卡片底 + 分组圆角），
 *   往面板里再塞一层底就是「一层底套一层底」。
 *
 * ⚠️ `ModalBottomSheet` 是独立 window，**会盖住提示条** —— 调用方必须**先关面板再落库**。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageActionSheet(
    pageNumber: Int,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        scrimColor = Color.Transparent,
    ) {
        // 阅读器里系统栏是藏着的，弹层有自己的 window，得再藏一次
        ImmersiveDialogWindow()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = "第 $pageNumber 页",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(vertical = Spacing.md),
            )

            ActionRow(
                icon = Icons.Outlined.SaveAlt,
                label = "保存原图到相册",
                onClick = onSave,
            )

            // 面板底部收口，别让最后一行贴着系统栏
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}

/**
 * 面板里的一行动作：行首图标 + 文案。
 *
 * ⚠️ `clip` 必须写在 `clickable` **之前** —— 否则方形水波纹会露在圆角外（`frontend.md` §五）。
 */
@Composable
private fun ActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.Card)
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconRow),
        )
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

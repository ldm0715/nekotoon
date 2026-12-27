package com.nekotoon.app.ui.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.tabletLayout

/** 平板将选项放在居中的紧凑弹窗，手机继续使用原来的底部面板。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FilterPicker(
    onDismissRequest: () -> Unit,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    dialogWidth: Dp = Sizes.FilterDialogWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (tabletLayout) {
        AppDialogShell(
            onDismissRequest = onDismissRequest,
            maxWidth = dialogWidth,
            modifier = Modifier.heightIn(max = LocalConfiguration.current.screenHeightDp.dp * 0.86f),
            content = content,
        )
    } else {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            containerColor = containerColor,
            content = content,
        )
    }
}

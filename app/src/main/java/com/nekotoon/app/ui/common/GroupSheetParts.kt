package com.nekotoon.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.isClean

internal val SHEET_PADDING = Spacing.lg

private const val GROUP_MAX_RATIO = 0.5f

internal const val GROUP_SEARCH_THRESHOLD = 8

@Composable
internal fun groupScrollMaxHeight() =
    (LocalConfiguration.current.screenHeightDp * GROUP_MAX_RATIO).dp

/** 弹层标题：Editorial 风格大一号粗体，与底栏/设置页标题层级一致。 */
@Composable
internal fun GroupSheetTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(
            start = SHEET_PADDING,
            end = SHEET_PADDING,
            top = Spacing.xs,
            bottom = Spacing.md,
        ),
    )
}

/** 弹层分割线：简洁档去掉粗硬通栏横线，由卡片明度差自然分层。 */
@Composable
internal fun GroupSheetDivider() {
    if (!LocalUiStyle.current.isClean) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** 弹层正文：统一的左右边距与组间呼吸留白。 */
@Composable
internal fun GroupSheetBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = SHEET_PADDING,
                vertical = if (LocalUiStyle.current.isClean) Spacing.xs else Spacing.lg,
            ),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        content = content,
    )
}

/**
 * 装一组行的整张卡片：统一采用 `AppShapes.GroupCard`（24dp 连续曲率）+ `cardContainer` 纯白底，
 * 浮在暖纸灰弹层底色之上，与设置页整组卡片同源。
 */
@Composable
internal fun GroupCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = if (LocalUiStyle.current.isClean) AppShapes.GroupCard else AppShapes.Card,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        Column(content = content)
    }
}

/** 卡片内部行间 0.5dp 缩进发丝线。 */
@Composable
internal fun GroupRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = Spacing.lg),
        thickness = Spacing.divider,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
internal fun GroupScroll(
    state: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = groupScrollMaxHeight())
            .verticalScroll(state),
        content = content,
    )
}

/**
 * 简洁档圆形多选勾选框：未选为细轮廓圆环，选中为主色实心圆 + 白色勾选。
 */
@Composable
internal fun AppCheckbox(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = Motion.fade(Motion.Duration.Fast),
        label = "appCheckBg",
    )
    val border by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = Motion.fade(Motion.Duration.Fast),
        label = "appCheckBorder",
    )
    Surface(
        modifier = modifier.size(Sizes.IconBar),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(1.5.dp, border),
    ) {
        if (checked) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(Sizes.IconInline),
                )
            }
        }
    }
}

/**
 * 多选弹层里的一行：圆形勾选框 + 分组名，整行可点，选中态带极淡主色背景反馈。
 */
@Composable
internal fun GroupPickRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val clean = LocalUiStyle.current.isClean
    val rowBg by animateColorAsState(
        targetValue = if (clean && checked) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
        } else {
            Color.Transparent
        },
        animationSpec = Motion.fade(Motion.Duration.Fast),
        label = "groupPickBg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(onClick = onClick)
            .heightIn(min = Sizes.ListRowMin)
            .padding(
                start = if (clean) Spacing.lg else Spacing.xs,
                end = Spacing.lg,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (clean) {
            AppCheckbox(checked = checked)
            Spacer(Modifier.width(Spacing.md))
        } else {
            Checkbox(checked = checked, onCheckedChange = null)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
            color = if (checked) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Spacer(Modifier.width(Spacing.sm))
            trailing()
        }
    }
}

/**
 * 「找分组」弹层里的一行：单选，尾部对勾。
 */
@Composable
internal fun GroupSelectRow(
    label: String,
    count: Int? = null,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val clean = LocalUiStyle.current.isClean
    val rowBg by animateColorAsState(
        targetValue = if (clean && selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
        } else {
            Color.Transparent
        },
        animationSpec = Motion.fade(Motion.Duration.Fast),
        label = "groupSelectBg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable(onClick = onClick)
            .heightIn(min = Sizes.ListRowMin)
            .padding(start = Spacing.lg, end = if (trailing == null) Spacing.lg else Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Spacing.sm),
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "已选中",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = Spacing.md, end = if (trailing == null) 0.dp else Spacing.xs)
                    .size(Sizes.IconRow),
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

/** 「＋ 新建分组」—— 卡片里的最后一行。 */
@Composable
internal fun NewGroupRow(draftName: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = Sizes.ListRowMin)
            .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(Sizes.IconBar),
        )
        Text(
            text = if (draftName.isNullOrBlank()) "新建分组" else "新建「$draftName」",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun GroupSearchField(query: String, onQueryChange: (String) -> Unit, show: Boolean) {
    if (!show) return
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = AppShapes.Button,
        leadingIcon = {
            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(Sizes.IconRow))
        },
        placeholder = { Text("搜索分组") },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun GroupSheetHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
internal fun GroupSheetEmpty(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = Spacing.sm),
    )
}

@Composable
internal fun GroupSheetActions(
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    confirmText: String = "保存",
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SHEET_PADDING, vertical = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        TonalButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("取消") }
        PrimaryButton(onClick = onConfirm, modifier = Modifier.weight(1f)) { Text(confirmText) }
    }
}

package com.nekotoon.app.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.LocalUiStyle
import com.nekotoon.app.ui.theme.Motion
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
import com.nekotoon.app.ui.theme.isClean
import kotlin.math.roundToInt

/** 整块加载态，走 M3 Expressive 的 loading indicator。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        LoadingIndicator()
    }
}

/**
 * 错误态：柔红圆形徽章 + 常规色主句 + 常驻重试键 + 可折叠错误详情卡片（支持长按复制）。
 */
@Composable
fun ErrorBox(
    error: UiError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detail = error.detail
    var showDetail by rememberSaveable(detail) { mutableStateOf(false) }
    val clean = LocalUiStyle.current.isClean
    val errorColor = MaterialTheme.colorScheme.error

    StateLayout(
        modifier = modifier,
        icon = Icons.Outlined.ErrorOutline,
        iconTint = errorColor,
        emblemColor = errorColor.copy(alpha = 0.10f),
        emblemBorder = BorderStroke(Spacing.divider, errorColor.copy(alpha = 0.22f)),
        title = error.message,
    ) {
        Column(
            modifier = Modifier.widthIn(max = Sizes.StateTextMaxWidth),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (clean) {
                    PrimaryButton(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(Sizes.IconInline),
                        )
                        Spacer(Modifier.width(Spacing.xs))
                        Text("重试")
                    }
                    if (detail != null) {
                        TonalButton(onClick = { showDetail = !showDetail }) {
                            Text(if (showDetail) "收起" else "详情")
                        }
                    }
                } else {
                    SecondaryButton(onClick = onRetry) { Text("重试") }
                    if (detail != null) {
                        AppTextButton(onClick = { showDetail = !showDetail }) {
                            Text(if (showDetail) "收起" else "详情")
                        }
                    }
                }
            }

            if (detail != null) {
                AnimatedVisibility(
                    visible = showDetail,
                    enter = expandVertically(Motion.settleSize) + fadeIn(Motion.fade()),
                    exit = shrinkVertically(Motion.settleSize) + fadeOut(Motion.fade()),
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.Card,
                        color = MaterialTheme.colorScheme.cardContainer,
                        border = BorderStroke(Spacing.divider, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        SelectionContainer {
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.padding(Spacing.md),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 空态：纯白/暖炭圆形徽章 + 标题 + 说明 + 可选主动作。
 */
@Composable
fun EmptyBox(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    StateLayout(
        modifier = modifier,
        icon = icon,
        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        emblemColor = MaterialTheme.colorScheme.cardContainer,
        emblemBorder = BorderStroke(Spacing.divider, MaterialTheme.colorScheme.outlineVariant),
        title = title,
        description = description,
        content = action,
    )
}

/**
 * 空态与错误态共用的骨架：居中于窗口（补偿顶部栏位移）。
 */
@Composable
private fun StateLayout(
    modifier: Modifier,
    icon: ImageVector,
    iconTint: Color,
    emblemColor: Color,
    emblemBorder: BorderStroke?,
    title: String,
    description: String? = null,
    content: (@Composable () -> Unit)? = null,
) {
    var shift by remember { mutableFloatStateOf(0f) }
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val clean = LocalUiStyle.current.isClean

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                shift = windowHeight / 2f -
                    (coords.positionInWindow().y + coords.size.height / 2f)
            }
            .padding(Spacing.xxl),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .offset { IntOffset(0, shift.roundToInt()) }
                .widthIn(max = Sizes.StateTextMaxWidth),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                if (clean) {
                    Surface(
                        modifier = Modifier.size(Sizes.StateEmblem),
                        shape = CircleShape,
                        color = emblemColor,
                        border = emblemBorder,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(Sizes.IconEmpty),
                            )
                        }
                    }
                    Spacer(Modifier.size(Spacing.xs))
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(Sizes.EmptyArtwork),
                    )
                }

                Text(
                    text = title,
                    style = if (clean) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                if (description != null) {
                    Text(
                        text = description,
                        style = if (clean) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            content?.invoke()
        }
    }
}

/** 列表底部的「加载下一页」指示，走 M3 Expressive 变形加载动画。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadMoreRow(loading: Boolean, hasMore: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().padding(Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> LoadingIndicator(modifier = Modifier.size(Sizes.IconEmpty))
            !hasMore -> Text(
                "没有更多了",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}

/**
 * 全 App 统一的下拉刷新指示器：零阴影 + M3 Expressive 变形容器指示器（`ContainedLoadingIndicator`），
 * 自动让开悬浮顶栏高度 [topOffset]。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppPullRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    topOffset: Dp = 0.dp,
) {
    PullToRefreshDefaults.IndicatorBox(
        state = state,
        isRefreshing = isRefreshing,
        modifier = modifier
            .offset(y = topOffset)
            .size(Sizes.TouchTarget),
        shape = RectangleShape,
        containerColor = Color.Transparent,
        elevation = 0.dp,
    ) {
        Crossfade(targetState = isRefreshing, label = "pullRefreshIndicator") { refreshing ->
            if (refreshing) {
                ContainedLoadingIndicator(
                    modifier = Modifier.size(Sizes.TouchTarget),
                    containerColor = MaterialTheme.colorScheme.cardContainer,
                    indicatorColor = MaterialTheme.colorScheme.primary,
                )
            } else {
                ContainedLoadingIndicator(
                    progress = { state.distanceFraction },
                    modifier = Modifier
                        .size(Sizes.TouchTarget)
                        .drawWithContent {
                            val progress = state.distanceFraction
                            if (progress > 1f) {
                                rotate(degrees = -(progress - 1f) * 180f) {
                                    this@drawWithContent.drawContent()
                                }
                            } else {
                                drawContent()
                            }
                        },
                    containerColor = MaterialTheme.colorScheme.cardContainer,
                    indicatorColor = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

package com.nekotoon.app.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing

/** 默认使用浮动标签。独立小标题模式下，字数与标题同行。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompactOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    limit: Int? = null,
    labelAbove: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val typography = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val singleLine = maxLines == 1
    val counter = limit?.let { "${value.length}/$it" }
    Column(if (labelAbove) modifier else modifier.padding(top = Spacing.sm)) {
        if (labelAbove) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = typography.titleSmall, modifier = Modifier.weight(1f))
                if (counter != null) {
                    Text(counter, style = typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
        }
        BasicTextField(
            value = value,
            onValueChange = {
                if (limit == null || it.length <= limit || it.length < value.length) onValueChange(it)
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.TouchTarget)
                .then(if (labelAbove) Modifier.semantics { contentDescription = label } else Modifier),
            enabled = enabled,
            interactionSource = interaction,
            textStyle = typography.bodyMedium.copy(
                color = if (enabled) colors.onSurface else colors.onSurfaceVariant,
            ),
            cursorBrush = SolidColor(colors.primary),
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            decorationBox = { editor ->
                OutlinedTextFieldDefaults.DecorationBox(
                    value = value,
                    innerTextField = editor,
                    enabled = enabled,
                    singleLine = singleLine,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = interaction,
                    label = if (labelAbove) null else ({ Text(label, style = typography.bodySmall) }),
                    placeholder = hint?.let {
                        { Text(it, style = typography.bodySmall, maxLines = maxLines, overflow = TextOverflow.Ellipsis) }
                    },
                    trailingIcon = trailingIcon,
                    contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                )
            },
        )
        if (!labelAbove && counter != null) {
            Text(
                text = counter,
                style = typography.labelMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.align(Alignment.End).padding(top = Spacing.xs, end = Spacing.md),
            )
        }
    }
}

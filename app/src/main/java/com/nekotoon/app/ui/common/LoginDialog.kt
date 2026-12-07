package com.nekotoon.app.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.R
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.ui.settings.SettingsViewModel
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.isLightScheme

/**
 * 绑定 [SettingsViewModel] 的登录弹窗：登录成功后自动关闭，关闭时清理残留报错。
 */
@Composable
fun AccountLoginDialog(
    viewModel: SettingsViewModel,
    onDismiss: () -> Unit,
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val busy by viewModel.accountBusy.collectAsStateWithLifecycle()
    val error by viewModel.accountError.collectAsStateWithLifecycle()

    LaunchedEffect(account) {
        if (account is AccountState.LoggedIn) {
            onDismiss()
        }
    }

    LoginDialog(
        busy = busy,
        error = error,
        onLogin = viewModel::loginAccount,
        onDismissError = viewModel::dismissAccountError,
        onDismiss = {
            viewModel.dismissAccountError()
            onDismiss()
        },
    )
}

/**
 * 官方账号登录弹窗。
 *
 * 登录只服务于 AI 翻译 / AI 上色，本地书架完全独立。
 * 密码不走 rememberSaveable，避免落入系统 saved instance state。
 */
@Composable
fun LoginDialog(
    busy: Boolean,
    error: String?,
    onLogin: (account: String, password: String) -> Unit,
    onDismissError: () -> Unit,
    onDismiss: () -> Unit,
) {
    var account by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var revealed by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val logo = painterResource(
        if (isLightScheme()) R.drawable.ic_app_logo_light else R.drawable.ic_app_logo_dark,
    )

    fun submit() {
        if (busy || account.isBlank() || password.isBlank()) return
        focus.clearFocus()
        onLogin(account, password)
    }

    AppDialogShell(
        onDismissRequest = { if (!busy) onDismiss() },
        dismissOnBackPress = !busy,
        dismissOnClickOutside = !busy,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = logo,
                contentDescription = null,
                modifier = Modifier.size(Sizes.InfoCardArtwork),
            )
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = "登录",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = "登录后使用 AI 翻译与 AI 上色",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.xl))

            OutlinedTextField(
                value = account,
                onValueChange = {
                    account = it
                    onDismissError()
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !busy,
                shape = AppShapes.Chip,
                label = { Text("用户名") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next,
                ),
            )
            Spacer(Modifier.height(Spacing.md))

            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    onDismissError()
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !busy,
                shape = AppShapes.Chip,
                label = { Text("密码") },
                visualTransformation = if (revealed) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                trailingIcon = {
                    IconButton(onClick = { revealed = !revealed }) {
                        Icon(
                            imageVector = if (revealed) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = if (revealed) "隐藏密码" else "显示密码",
                            modifier = Modifier.size(Sizes.IconRow),
                        )
                    }
                },
            )

            // 登录失败内联展示，避免软键盘弹起时被底部提示条遮挡
            error?.let {
                Spacer(Modifier.height(Spacing.md))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(Spacing.xl))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                TonalButton(
                    onClick = onDismiss,
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("取消")
                }
                PrimaryButton(
                    onClick = { submit() },
                    enabled = !busy && account.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (busy) "登录中…" else "登录")
                }
            }
        }
    }
}

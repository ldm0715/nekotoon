package com.nekotoon.app.ui.settings

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.api.dto.UserSex
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.data.repo.AccountUser
import com.nekotoon.app.data.repo.PROFILE_NICKNAME_MAX_LENGTH
import com.nekotoon.app.data.repo.PROFILE_SIGNATURE_MAX_LENGTH
import com.nekotoon.app.data.repo.ProfileValidation
import com.nekotoon.app.data.repo.validateProfileInput
import com.nekotoon.app.ui.common.SettingsTopBar
import com.nekotoon.app.ui.common.CapsuleSegmentedButton
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.PageActionButton
import com.nekotoon.app.ui.common.SegmentOption
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsContentCard
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.UserAvatar
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * 编辑个人资料二级页：头像上传、昵称（<=20 字）、个人签名（<=100 字）、性别三选一与只读账号。
 */
@Composable
internal fun EditProfileScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val saving by viewModel.profileBusy.collectAsStateWithLifecycle()
    val uploadingAvatar by viewModel.avatarBusy.collectAsStateWithLifecycle()
    val error by viewModel.profileError.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose { viewModel.dismissProfileError() }
    }

    Column(Modifier.fillMaxSize()) {
        SettingsTopBar(
            onBack = onBack,
            title = SettingsSection.EDIT_PROFILE.title,
        )

        when (val current = account) {
            is AccountState.LoggedIn -> EditProfileForm(
                user = current.user,
                saving = saving,
                uploadingAvatar = uploadingAvatar,
                error = error,
                viewModel = viewModel,
                onSaved = onBack,
            )

            else -> EmptyBox(
                icon = Icons.Outlined.PersonOutline,
                title = "未登录",
                description = "请先登录账号后再编辑个人资料。",
            )
        }
    }
}

@Composable
private fun EditProfileForm(
    user: AccountUser,
    saving: Boolean,
    uploadingAvatar: Boolean,
    error: String?,
    viewModel: SettingsViewModel,
    onSaved: () -> Unit,
) {
    var nickname by rememberSaveable(user.uid) { mutableStateOf(user.username) }
    var signature by rememberSaveable(user.uid) { mutableStateOf(user.psign) }
    var sexCode by rememberSaveable(user.uid) { mutableStateOf(user.sex.code) }
    var dirty by rememberSaveable(user.uid) { mutableStateOf(false) }
    var nicknameTouched by rememberSaveable(user.uid) { mutableStateOf(false) }

    // 进入页面若刚好完成 `act=me` 刷新且用户尚未编辑，同步最新资料。
    LaunchedEffect(user.username, user.psign, user.sex) {
        if (!dirty) {
            nickname = user.username
            signature = user.psign
            sexCode = user.sex.code
        }
    }

    val selectedSex = UserSex.fromCode(sexCode)
    val trimmedNickname = nickname.trim()
    val trimmedSignature = signature.trim()
    val validation = validateProfileInput(nickname, signature)
    val nicknameError = when {
        trimmedNickname.length > PROFILE_NICKNAME_MAX_LENGTH ->
            "昵称最多 $PROFILE_NICKNAME_MAX_LENGTH 个字"
        nicknameTouched && trimmedNickname.isEmpty() -> "请输入昵称"
        else -> null
    }
    val signatureError = if (trimmedSignature.length > PROFILE_SIGNATURE_MAX_LENGTH) {
        "个人签名最多 $PROFILE_SIGNATURE_MAX_LENGTH 个字"
    } else {
        null
    }
    val hasChanges = trimmedNickname != user.username.trim() ||
        trimmedSignature != user.psign.trim() ||
        selectedSex != user.sex
    val canSave = !saving && !uploadingAvatar && validation is ProfileValidation.Valid && hasChanges

    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = decodeAvatarPreviewBitmap(context, uri)
            if (decoded == null) {
                viewModel.reportProfileError("无法读取所选图片，请换一张重试")
            } else {
                pendingCropBitmap = decoded
            }
        }
    }

    pendingCropBitmap?.let { bitmap ->
        AvatarCropDialog(
            bitmap = bitmap,
            onDismiss = { pendingCropBitmap = null },
            onConfirm = { rect ->
                pendingCropBitmap = null
                scope.launch {
                    val base64 = cropAndEncodeAvatarToBase64(bitmap, rect)
                    if (base64.isNullOrBlank()) {
                        viewModel.reportProfileError("无法裁剪所选图片，请换一张重试")
                    } else {
                        viewModel.uploadAvatar(base64)
                    }
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.lg)
            .padding(top = Spacing.xs, bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        AvatarEditorBlock(
            avatarUrl = user.avatar,
            uploading = uploadingAvatar,
            enabled = !saving && !uploadingAvatar,
            onClick = {
                viewModel.dismissProfileError()
                avatarPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
        )

        SettingsGroup {
            SettingsContentCard(
                position = if (user.account.isNotBlank()) {
                    SettingsCardPosition.FIRST
                } else {
                    SettingsCardPosition.SINGLE
                },
                verticalPadding = Spacing.md,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    OutlinedTextField(
                        value = nickname,
                        onValueChange = {
                            nickname = it
                            dirty = true
                            nicknameTouched = true
                            viewModel.dismissProfileError()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = !saving,
                        isError = nicknameError != null,
                        shape = AppShapes.Chip,
                        label = { Text("昵称") },
                        placeholder = { Text("输入昵称") },
                        supportingText = {
                            FieldSupportingRow(
                                error = nicknameError,
                                count = trimmedNickname.length,
                                max = PROFILE_NICKNAME_MAX_LENGTH,
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                    )

                    OutlinedTextField(
                        value = signature,
                        onValueChange = {
                            signature = it
                            dirty = true
                            viewModel.dismissProfileError()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 3,
                        enabled = !saving,
                        isError = signatureError != null,
                        shape = AppShapes.Chip,
                        label = { Text("个人签名") },
                        placeholder = { Text("介绍一下自己吧…") },
                        supportingText = {
                            FieldSupportingRow(
                                error = signatureError,
                                count = trimmedSignature.length,
                                max = PROFILE_SIGNATURE_MAX_LENGTH,
                            )
                        },
                    )

                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            text = "性别",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(Spacing.xs))
                        CapsuleSegmentedButton(
                            options = UserSex.entries.map { SegmentOption(it.label, it) },
                            selectedValue = selectedSex,
                            onOptionSelected = {
                                sexCode = it.code
                                dirty = true
                                viewModel.dismissProfileError()
                            },
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (user.account.isNotBlank()) {
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsRow(
                        title = "账号",
                        subtitle = "不可修改",
                        valueText = user.account,
                        enabled = false,
                    )
                }
            }
        }

        error?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xs),
            )
        }

        PageActionButton(
            text = if (saving) "保存中…" else "保存",
            primary = true,
            enabled = canSave,
            onClick = {
                focus.clearFocus()
                viewModel.updateProfile(
                    nickname = nickname,
                    signature = signature,
                    sex = selectedSex,
                    onSuccess = onSaved,
                )
            },
        )
    }
}

@Composable
private fun AvatarEditorBlock(
    avatarUrl: String,
    uploading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Box(
            modifier = Modifier.size(Sizes.ProfileAvatar),
            contentAlignment = Alignment.Center,
        ) {
            UserAvatar(
                url = avatarUrl,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
            )
            if (uploading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(Sizes.IconBar),
                        strokeWidth = Spacing.hairline,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(Sizes.SettingsBadge)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(
                            width = Spacing.hairline,
                            color = MaterialTheme.colorScheme.background,
                            shape = CircleShape,
                        )
                        .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = "更换头像",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(Sizes.IconInline),
                    )
                }
            }
        }

        Text(
            text = if (uploading) "正在上传头像…" else "点击更换头像",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FieldSupportingRow(
    error: String?,
    count: Int,
    max: Int,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = error.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$count/$max",
            style = MaterialTheme.typography.bodySmall,
            color = if (count > max) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

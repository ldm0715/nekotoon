package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.normalizeBase
import com.wnacgreader.app.data.net.urlOrNull
import com.wnacgreader.app.data.prefs.WebdavSettings
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.NoticeTone
import com.wnacgreader.app.ui.common.PageActionButton
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsHeaderCard
import com.wnacgreader.app.ui.common.SettingsRow
import com.wnacgreader.app.ui.common.SettingsSwitchRow
import com.wnacgreader.app.ui.common.WarningBanner
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * WebDAV 备份：连接配置与「立即备份」入口。恢复位于单独的二级页
 * （[SettingsSection.WEBDAV_RESTORE]），该页需先列出服务器上的备份供用户选择。
 *
 * ⚠️ 就地生效的控件一律置于二级页：主页入口行宽度受限，追加 `Switch` 会使标题折行。
 */
@Composable
fun WebdavBackupScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenRestore: () -> Unit,
    onOpenFolderPicker: () -> Unit,
) {
    val settings by viewModel.webdavSettings.collectAsStateWithLifecycle()
    val stamp by viewModel.lastBackup.collectAsStateWithLifecycle()
    val running by viewModel.webdavRunning.collectAsStateWithLifecycle()
    val notice by viewModel.webdavNotice.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var editing by remember { mutableStateOf<WebdavField?>(null) }
    var insecureCandidate by remember { mutableStateOf<String?>(null) }

    val configured = webdavConfigured(settings)
    val idle = running == null
    val ready = settings.enabled && configured && idle
    // 浏览文件夹的门槛低于「可用」：只需能连上服务器，尚未选择文件夹也可进入
    val browseReady = normalizeBase(settings.url).urlOrNull() != null && settings.user.isNotBlank()
    val last = stamp

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.WEBDAV.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 左右 16dp 由**页面**提供，卡片自身不带
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            if (isInsecureHttp(settings.url)) {
                // ⚠️ 保留：http 下账号密码等同明文，这是安全后果，从地址栏看不出来。
                WarningBanner(
                    text = "http:// 会把账号密码明文发出去。",
                    tone = NoticeTone.Caution,
                )
            }

            // ⚠️ 仅在**确实失败**时显示红色横幅：常驻显示会使其失去提示作用。
            if (last != null && last.failed) {
                WarningBanner(
                    text = "上次备份失败：${last.error}\n（${webdavStamp(last.errorAt)}）",
                )
            }

            SettingsGroup {
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "连接",
                    subtitle = "仅支持 Basic 认证。",
                    // 「测试连接」是次级动作，放头卡右侧，与其他页的重置类动作同一位置。
                    action = {
                        AppTextButton(
                            enabled = ready,
                            onClick = { scope.launch { viewModel.testWebdav() } },
                        ) { Text("测试连接") }
                    },
                )
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsSwitchRow(
                        title = "启用 WebDAV 备份",
                        checked = settings.enabled,
                        onCheckedChange = viewModel::setWebdavEnabled,
                    )
                }
                // ⚠️ 二级页的行**一律不配图标**：同一类字段逐行加彩色圆底会构成视觉噪声。
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsRow(
                        title = "服务器地址",
                        valueText = settings.url.ifBlank { "未填写" },
                        onClick = { editing = WebdavField.URL },
                        enabled = settings.enabled,
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsRow(
                        title = "文件夹",
                        valueText = webdavFolderLabel(settings.folder),
                        onClick = onOpenFolderPicker,
                        // ⚠️ 列目录需能连上服务器，故必须已填地址与账号；否则进入后
                        // 只能看到连接失败的空白页。
                        enabled = settings.enabled && browseReady,
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsRow(
                        title = "账号",
                        valueText = settings.user.ifBlank { "未填写" },
                        onClick = { editing = WebdavField.USER },
                        enabled = settings.enabled,
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsRow(
                        title = "密码",
                        valueText = if (settings.password.isEmpty()) "未填写" else "已保存",
                        onClick = { editing = WebdavField.PASSWORD },
                        enabled = settings.enabled,
                    )
                }
            }

            // ⚠️ 分组与它的主动作按钮之间用 12dp，比组间距 28dp 紧，按钮才看得出属于上面那一组。
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                SettingsGroup {
                    SettingsHeaderCard(
                        position = SettingsCardPosition.FIRST,
                        title = "备份",
                        // ⚠️ 保留「明文」：数据以明文放在用户自己的服务器上，是数据后果。
                        subtitle = "收藏与分组，每天一份，明文存放。不含图片。",
                    )
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        val hasSuccess = last?.hasSuccess == true
                        SettingsRow(
                            title = "上次备份",
                            subtitle = if (hasSuccess) {
                                "收藏 ${last!!.favorites} 本 · 分组 ${last.groups} 个"
                            } else {
                                null
                            },
                            valueText = if (hasSuccess) webdavStamp(last!!.okAt) else "还没有备份过",
                            valueEmphasis = hasSuccess,
                            onClick = null,
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsRow(
                            title = "从备份恢复",
                            onClick = onOpenRestore,
                            enabled = ready,
                        )
                    }
                }

                // 页面级主动作：通栏、直接铺在页面底上，不再包卡片（见 `PageActionButton`）。
                PageActionButton(
                    text = if (running == null) "立即备份" else "正在${running?.label}…",
                    enabled = ready,
                    onClick = viewModel::startBackup,
                )
            }
        }
    }

    editing?.let { field ->
        WebdavFieldDialog(
            field = field,
            initial = field.current(settings),
            onDismiss = { editing = null },
            onConfirm = { value ->
                if (field == WebdavField.URL && isInsecureHttp(value)) {
                    // ⚠️ **不得关闭输入框**：在风险确认中选择「改用 https」时需退回该框，
                    // 已输入的内容仍然保留。
                    insecureCandidate = value
                } else {
                    field.save(viewModel, value)
                    editing = null
                }
            },
        )
    }

    insecureCandidate?.let { url ->
        AlertDialog(
            onDismissRequest = { insecureCandidate = null },
            title = { Text("确定用 http:// 吗？") },
            // ⚠️ 保留：这是安全后果。局域网 NAS 常常只能 http，所以给「仍然使用」而不是硬拦。
            text = { Text("账号密码会明文传输，同一网络里的设备都能看到。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setWebdavUrl(url)
                        insecureCandidate = null
                        editing = null
                    },
                ) { Text("仍然使用") }
            },
            dismissButton = {
                TextButton(onClick = { insecureCandidate = null }) { Text("改用 https") }
            },
        )
    }

    notice?.let { text ->
        AlertDialog(
            onDismissRequest = viewModel::consumeWebdavNotice,
            title = { Text("WebDAV 备份") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = viewModel::consumeWebdavNotice) { Text("知道了") }
            },
        )
    }
}

/** 三个可编辑字段，差异仅在标题、校验规则与写入目标。 */
private enum class WebdavField {
    URL,
    USER,
    PASSWORD,
    ;

    fun label(): String = when (this) {
        URL -> "服务器地址"
        USER -> "账号"
        PASSWORD -> "密码"
    }

    fun current(settings: WebdavSettings): String = when (this) {
        URL -> settings.url
        USER -> settings.user
        PASSWORD -> settings.password
    }

    fun error(value: String): String? = when (this) {
        URL -> webdavUrlError(value)
        USER -> webdavUserError(value)
        // 密码允许留空：部分 WebDAV 服务对本网开放访问
        PASSWORD -> null
    }

    fun hint(value: String): String = when (this) {
        URL -> "例如 https://dav.jianguoyun.com/dav/"
        USER -> "多数网盘要用「应用密码」"
        PASSWORD -> "可留空"
    }

    fun save(viewModel: SettingsViewModel, value: String) = when (this) {
        URL -> viewModel.setWebdavUrl(value)
        USER -> viewModel.setWebdavUser(value)
        PASSWORD -> viewModel.setWebdavPassword(value)
    }
}

/** 三个字段共用的输入弹层：`supportingText` 行内校验，有错时确认键直接禁用。 */
@Composable
private fun WebdavFieldDialog(
    field: WebdavField,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(field) { mutableStateOf(initial) }
    var revealed by remember(field) { mutableStateOf(false) }
    val error = field.error(text)
    // 初始状态不显示「不能为空」：用户此时尚未执行任何操作
    val showError = error != null && text.isNotEmpty()
    val secret = field == WebdavField.PASSWORD

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(field.label()) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = showError,
                    // ⚠️ 密码框必须提供「显示」入口：密码错误时无法核对掩码字符，
                    // 只能整段重新输入。
                    visualTransformation = if (secret && !revealed) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    trailingIcon = if (secret) {
                        {
                            IconButton(onClick = { revealed = !revealed }) {
                                Icon(
                                    imageVector = if (revealed) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = if (revealed) "隐藏密码" else "显示密码",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = when (field) {
                            WebdavField.URL -> KeyboardType.Uri
                            WebdavField.USER -> KeyboardType.Email
                            WebdavField.PASSWORD -> KeyboardType.Password
                        },
                    ),
                    supportingText = {
                        Text(
                            text = if (showError) error.orEmpty() else field.hint(text),
                            color = if (showError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = error == null,
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

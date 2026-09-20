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
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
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
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.HintRow
import com.wnacgreader.app.ui.common.LabeledRow
import com.wnacgreader.app.ui.common.NoticeTone
import com.wnacgreader.app.ui.common.PrimaryButton
import com.wnacgreader.app.ui.common.SecondaryButton
import com.wnacgreader.app.ui.common.SettingSection
import com.wnacgreader.app.ui.common.SettingsNavRow
import com.wnacgreader.app.ui.common.WarningBanner
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * WebDAV 备份。
 *
 * ## 两件事：配置 + 一个「立即备份」按钮
 *
 * 恢复**不在这页上** —— 它要先把服务器上的备份列出来让用户挑，是一次独立的动作，
 * 单开一个二级页（[SettingsSection.WEBDAV_RESTORE]）。这里只放一个进那个页面的入口。
 *
 * ## 为什么开关不放在设置主页那行上
 *
 * 同 `implementation-plan.md` 那条规矩：主页只放**入口行**，就地生效的控件一律进二级页。
 * 而且 `SettingsNavRow` 的宽度分配很紧（见它的类 KDoc），再塞一个 Switch 进去
 * 就会把标题挤换行 —— 这个坑上一轮刚踩过（见 `download-location-saf.md`）。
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
    // 浏览文件夹比「能用」松一档：只要能连上就行，文件夹还没选也没关系
    val browseReady = normalizeBase(settings.url).urlOrNull() != null && settings.user.isNotBlank()
    val last = stamp

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.WEBDAV.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            if (isInsecureHttp(settings.url)) {
                WarningBanner(
                    text = "这个地址是 http://。Basic 认证只是把「账号:密码」做一次 Base64，" +
                        "不是加密 —— 走 http 时它等同于明文，同一个网络里的人能读到。",
                    tone = NoticeTone.Caution,
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }

            // ⚠️ 只有**真的失败了**才出红底。常驻的红底会变成墙纸，用户就不看了。
            if (last != null && last.failed) {
                WarningBanner(
                    text = "上次备份失败：${last.error}\n（${webdavStamp(last.errorAt)}）",
                    modifier = Modifier.padding(top = Spacing.sm),
                )
            }

            SettingSection(
                title = "连接",
                modifier = Modifier.padding(top = Spacing.sm),
                hint = "服务器地址填服务商给的那个 WebDAV 入口（多半以 /dav/ 结尾）；" +
                    "文件夹在下一页里点着选，不用自己敲。" +
                    "只支持 Basic 认证（多数网盘的「应用密码」就是这种），不支持 Digest。" +
                    "换机或重装之后得重新填一次 —— 这份配置不参与系统备份。",
            ) {
                SwitchRow(
                    title = "启用 WebDAV 备份",
                    checked = settings.enabled,
                    onCheckedChange = viewModel::setWebdavEnabled,
                    description = "关掉之后不再提醒备份；服务器上的文件不动。",
                )
                SettingsNavRow(
                    title = "服务器地址",
                    icon = Icons.Outlined.Cloud,
                    summary = settings.url.ifBlank { "未填写" },
                    onClick = { editing = WebdavField.URL },
                    enabled = settings.enabled,
                    showDivider = true,
                )
                SettingsNavRow(
                    title = "文件夹",
                    icon = Icons.Outlined.Folder,
                    summary = webdavFolderLabel(settings.folder),
                    onClick = onOpenFolderPicker,
                    // ⚠️ 列目录要能连上服务器，所以地址和账号都得先有。
                    // 没有这个门槛的话，用户会先进去、看到一个「连不上」的空白页。
                    enabled = settings.enabled && browseReady,
                    showDivider = true,
                )
                SettingsNavRow(
                    title = "账号",
                    icon = Icons.Outlined.Person,
                    summary = settings.user.ifBlank { "未填写" },
                    onClick = { editing = WebdavField.USER },
                    enabled = settings.enabled,
                    showDivider = true,
                )
                SettingsNavRow(
                    title = "密码",
                    icon = Icons.Outlined.Lock,
                    summary = if (settings.password.isEmpty()) "未填写" else "已保存",
                    onClick = { editing = WebdavField.PASSWORD },
                    enabled = settings.enabled,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            ) {
                SecondaryButton(
                    enabled = ready,
                    onClick = { scope.launch { viewModel.testWebdav() } },
                ) { Text("测试连接") }
            }

            SettingSection(
                title = "备份",
                modifier = Modifier.padding(top = Spacing.sm),
                hint = "按日期保存，同一天只保留一份。含收藏、分组、作品标题与封面地址 —— " +
                    "它以明文存在你自己的服务器上；不含图片和阅读进度。",
            ) {
                val hasSuccess = last?.hasSuccess == true
                LabeledRow(
                    label = "上次备份",
                    value = if (hasSuccess) webdavStamp(last!!.okAt) else "还没有备份过",
                    valueEmphasis = hasSuccess,
                )
                if (hasSuccess) {
                    HintRow("收藏 ${last!!.favorites} 本 · 分组 ${last.groups} 个")
                } else {
                    HintRow("备份文件会按日期命名，例如 2026-09-20.json。同一天再备份会覆盖当天那份。")
                }
                SettingsNavRow(
                    title = "从备份恢复",
                    icon = Icons.Outlined.CloudDownload,
                    onClick = onOpenRestore,
                    enabled = ready,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                PrimaryButton(enabled = ready, onClick = viewModel::startBackup) {
                    Text(if (running == null) "立即备份" else "正在${running?.label}…")
                }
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
                    // ⚠️ **不关掉输入框** —— 用户在风险确认里选「改用 https」时要退回到它，
                    // 刚敲进去的那串字还在。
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
            text = {
                Text(
                    "Basic 认证只是把「账号:密码」做一次 Base64 编码，**不是加密**。" +
                        "用 http:// 的时候它在网络上等同于明文 —— 同一个 Wi-Fi 里的人、" +
                        "或者中间任何一个节点都能读到你的账号密码。\n\n" +
                        "局域网里的 NAS 往往只能这样，那是你自己划的安全边界；" +
                        "但只要服务器支持 https://，就应该用它。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setWebdavUrl(url)
                        insecureCandidate = null
                        editing = null
                    },
                ) { Text("我知道风险，仍然使用") }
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

/** 三个可编辑的字段。差异只在标题、校验和往哪写。 */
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
        // 密码允许留空：有些 WebDAV 服务对本网开放
        PASSWORD -> null
    }

    fun hint(value: String): String = when (this) {
        URL -> "填到文件夹，例如 https://dav.jianguoyun.com/dav/wnacg/"
        USER -> "多数网盘要用「应用密码」而不是登录密码"
        PASSWORD -> "留空表示不发送密码"
    }

    fun save(viewModel: SettingsViewModel, value: String) = when (this) {
        URL -> viewModel.setWebdavUrl(value)
        USER -> viewModel.setWebdavUser(value)
        PASSWORD -> viewModel.setWebdavPassword(value)
    }
}

/**
 * 三个字段共用的输入弹层。形态照 `GroupNameDialog`：`supportingText` 行内校验 +
 * 有错时确认键直接禁用。
 *
 * 密码**不 `trim`** 之外，另两个字段的去空白交给 `WebdavStore` 的 setter 做。
 */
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
    // 刚打开时别先骂一句「不能为空」—— 那一刻用户什么都还没做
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
                    // ⚠️ 密码框必须留一个「显示一下」的出口。这个功能里密码错的表现是
                    // 「备份失败」或「用户名或密码不对」，而用户没法自查那串圆点 ——
                    // 没这个按钮他就只能整段重打一遍。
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

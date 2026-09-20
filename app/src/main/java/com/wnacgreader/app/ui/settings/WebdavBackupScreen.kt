package com.wnacgreader.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Tune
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.NoticeTone
import com.wnacgreader.app.ui.common.RowChevron
import com.wnacgreader.app.ui.common.SettingsActionRow
import com.wnacgreader.app.ui.common.SettingsCard
import com.wnacgreader.app.ui.common.SettingsCardPosition
import com.wnacgreader.app.ui.common.SettingsGroup
import com.wnacgreader.app.ui.common.SettingsSwitchRow
import com.wnacgreader.app.ui.common.WarningBanner
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** 等配置落盘的上限。DataStore 写失败时不能让「确定」永远卡在「正在连接…」。 */
private const val FLUSH_TIMEOUT_MS = 3_000L

/**
 * WebDAV 备份。四行，自上而下就是使用顺序：
 *
 * ```
 * [启用 WebDAV 备份   (开关)]
 * [配置              > ]  ← 点开弹窗填地址 / 文件夹 / 账号 / 密码
 * [立即备份            ]  ← 副标题 = 最近一次备份的时间与数量
 * [从备份中恢复      > ]
 * ```
 *
 * 四行都用**朴素行首图标**（`SettingsActionRow`，非主页那种彩色圆底）；
 * 尖括号只给「点了会去别处」的两行 —— 「立即备份」是就地触发，画尖括号是假话。
 *
 * ⚠️ **「确定」= 存盘 + 测试连接。** 单独摆一个「测试连接」按钮是多余的：
 * 用户填完配置本来就要点确定，确定之后再要他点一次「测试」是同一个动作做两遍。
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

    var configOpen by rememberSaveable { mutableStateOf(false) }
    var urlDraft by rememberSaveable { mutableStateOf("") }
    var folderDraft by rememberSaveable { mutableStateOf("") }
    var userDraft by rememberSaveable { mutableStateOf("") }
    var passwordDraft by rememberSaveable { mutableStateOf("") }
    var revealPassword by rememberSaveable { mutableStateOf(false) }

    /** 正在测连接。期间弹窗不关、按钮禁用 —— 否则用户看不到「确定」被按下去了。 */
    var testing by remember { mutableStateOf(false) }

    val configured = webdavConfigured(settings)
    val ready = settings.enabled && configured && running == null
    val last = stamp

    // 从「选择文件夹」返回时，把选中的目录同步进草稿。不同步的话，回来一点「确定」
    // 就会把它覆盖回打开弹窗时那份旧值。
    //
    // ⚠️ 只有弹窗开着才同步：否则用户在弹窗里手敲的文件夹会被任何一次落盘冲掉。
    LaunchedEffect(settings.folder) {
        if (configOpen) folderDraft = settings.folder
    }

    fun openConfig() {
        urlDraft = settings.url
        folderDraft = settings.folder
        userDraft = settings.user
        passwordDraft = settings.password
        revealPassword = false
        configOpen = true
    }

    /**
     * 草稿落盘，并**等它真的写进去**。
     *
     * ⚠️ 必须等。VM 那四个 setter 走 `viewModelScope`，是异步的；不等的话：
     * - 「确定」之后的测试读到的是**上一份**配置 —— 测了个寂寞，结果与用户刚填的内容无关；
     * - 「浏览」跳过去时，文件夹页拿到的是旧地址（它的 `rootUrl` 只跟着 `settings.url` 走）。
     *
     * ⚠️ **只写真正变了的字段。** `setWebdavUrl` / `setWebdavFolder` 会清掉「上次备份」
     * 时间戳（换了位置，那个时间戳就不指向这份备份了）—— 原样确认一遍不该把它抹掉。
     */
    suspend fun commitAndAwait(url: String, folder: String, user: String, password: String) {
        if (url != settings.url) viewModel.setWebdavUrl(url)
        if (folder != settings.folder) viewModel.setWebdavFolder(folder)
        if (user != settings.user) viewModel.setWebdavUser(user)
        if (password != settings.password) viewModel.setWebdavPassword(password)

        // 超时兜底：DataStore 写失败时不能让「确定」永远卡在「正在连接…」
        withTimeoutOrNull(FLUSH_TIMEOUT_MS) {
            viewModel.webdavSettings.first {
                it.url == url && it.folder == folder &&
                    it.user == user && it.password == password
            }
        }
    }

    fun confirmConfig() {
        val url = urlDraft.trim()
        val folder = folderDraft.trim()
        val user = userDraft.trim()
        testing = true
        scope.launch {
            commitAndAwait(url, folder, user, passwordDraft)
            // 测的是**已落盘**的配置：待测地址是「入口地址 + 文件夹」，拿草稿测会连到
            // 一个还没保存的地方。`testWebdav` 自己就是读 store 的。
            val ok = viewModel.testWebdav()
            testing = false
            configOpen = false
            if (ok) {
                // 成功不弹窗：弹窗关掉本身就是「配置被接受」的信号
                viewModel.consumeWebdavNotice()
            } else {
                // ⚠️ 测试失败必须把总开关一起关掉：否则界面显示「已启用」，实际根本连不上。
                // 失败原因留在 `webdavNotice` 里，由下面那个弹窗说明。
                viewModel.setWebdavEnabled(false)
            }
        }
    }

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

            // 开关一组、其余三个动作一组：同一组里放「要不要用」和「怎么用」，
            // 四行会被读成平级的四个选项。
            SettingsGroup {
                SettingsCard(SettingsCardPosition.SINGLE) {
                    SettingsSwitchRow(
                        title = "启用 WebDAV 备份",
                        // ⚠️ 保留「明文」：数据以明文放在用户自己的服务器上，是数据后果。
                        subtitle = "收藏与分组，每天一份，明文存放。",
                        checked = settings.enabled,
                        onCheckedChange = viewModel::setWebdavEnabled,
                    )
                }
            }

            SettingsGroup {
                SettingsCard(SettingsCardPosition.FIRST) {
                    SettingsActionRow(
                        title = "配置",
                        icon = Icons.Outlined.Tune,
                        subtitle = "输入 WebDAV 配置",
                        // 进弹窗也是「去别处」，照样给尖括号
                        enabled = settings.enabled,
                        trailing = { RowChevron(enabled = settings.enabled) },
                        onClick = ::openConfig,
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    // 动作行不用 `SettingsRow`：那个会给可跳转的行画尖括号，
                    // 而这里只是就地触发一次备份。**也不给尖括号**，见 `RowChevron`。
                    SettingsActionRow(
                        title = "立即备份",
                        icon = Icons.Outlined.CloudUpload,
                        subtitle = when {
                            running != null -> "正在${running?.label}…"
                            last?.hasSuccess == true -> buildString {
                                append("最近备份：")
                                append(webdavStamp(last!!.okAt))
                                append(" · 收藏 ${last!!.favorites} 本")
                                append(" · 分组 ${last!!.groups} 个")
                            }
                            else -> "还没有备份过"
                        },
                        enabled = ready,
                        onClick = viewModel::startBackup,
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsActionRow(
                        title = "从备份中恢复",
                        icon = Icons.Outlined.CloudDownload,
                        enabled = ready,
                        trailing = { RowChevron(enabled = ready) },
                        onClick = onOpenRestore,
                    )
                }
            }
        }
    }

    if (configOpen) {
        WebdavConfigDialog(
            url = urlDraft,
            onUrlChange = { urlDraft = it },
            folder = folderDraft,
            onFolderChange = { folderDraft = it },
            user = userDraft,
            onUserChange = { userDraft = it },
            password = passwordDraft,
            onPasswordChange = { passwordDraft = it },
            revealed = revealPassword,
            onToggleReveal = { revealPassword = !revealPassword },
            busy = testing,
            // 浏览要**先落盘并等一等**：文件夹页读的是 store 里的地址与账号，
            // 草稿还没写进去的话它会拿着上一份配置去连。
            onBrowse = {
                scope.launch {
                    commitAndAwait(
                        urlDraft.trim(),
                        folderDraft.trim(),
                        userDraft.trim(),
                        passwordDraft,
                    )
                    onOpenFolderPicker()
                }
            },
            onConfirm = ::confirmConfig,
            onDismiss = { configOpen = false },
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

/**
 * 连接配置弹窗：地址 / 文件夹 / 账号 / 密码四个输入框 + 取消 / 确定。
 *
 * 控件与校验沿用的是原来的单字段弹窗（`OutlinedTextField` + `supportingText` 行内校验 +
 * 密码「显示」开关），只是把四次输入合并到一次 —— 四个字段本来就属于同一件事，
 * 逐个弹窗要开关四遍。
 *
 * ⚠️ **没有「测试连接」按钮**：「确定」就是测试。
 */
@Composable
private fun WebdavConfigDialog(
    url: String,
    onUrlChange: (String) -> Unit,
    folder: String,
    onFolderChange: (String) -> Unit,
    user: String,
    onUserChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    busy: Boolean,
    onBrowse: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val urlError = webdavUrlError(url)
    val userError = webdavUserError(user)
    // 初始为空时不显示「不能为空」：用户此时尚未执行任何操作
    val urlProblem = urlError?.takeIf { url.isNotEmpty() }
    val userProblem = userError?.takeIf { user.isNotEmpty() }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("连接配置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = onUrlChange,
                    singleLine = true,
                    enabled = !busy,
                    isError = urlProblem != null,
                    label = { Text("服务器地址") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    supportingText = {
                        Text(
                            text = when {
                                urlProblem != null -> urlProblem
                                // ⚠️ 保留：这是安全后果。局域网 NAS 常常只能 http，
                                // 所以只提示不硬拦。
                                isInsecureHttp(url) -> "http:// 会把账号密码明文发出去。"
                                else -> "例如 https://dav.jianguoyun.com/dav/"
                            },
                            color = if (urlProblem != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    },
                )

                OutlinedTextField(
                    value = folder,
                    onValueChange = onFolderChange,
                    singleLine = true,
                    enabled = !busy,
                    label = { Text("文件夹") },
                    // 手敲路径很难猜，所以留着从服务器逐层点选的入口
                    trailingIcon = {
                        IconButton(onClick = onBrowse, enabled = !busy) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = "浏览服务器上的文件夹",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    supportingText = { Text("留空 = 直接用入口地址") },
                )

                OutlinedTextField(
                    value = user,
                    onValueChange = onUserChange,
                    singleLine = true,
                    enabled = !busy,
                    isError = userProblem != null,
                    label = { Text("账号") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    supportingText = {
                        Text(
                            text = userProblem ?: "多数网盘要用「应用密码」",
                            color = if (userProblem != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    },
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = onPasswordChange,
                    singleLine = true,
                    enabled = !busy,
                    label = { Text("密码") },
                    // ⚠️ 密码框必须提供「显示」入口：密码错误时无法核对掩码字符，
                    // 只能整段重新输入。
                    visualTransformation = if (revealed) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = onToggleReveal, enabled = !busy) {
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
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = { Text("可留空") },
                )
            }
        },
        confirmButton = {
            // 「确定」= 存盘 + 测试连接，所以文案随测试状态走
            TextButton(
                onClick = onConfirm,
                enabled = !busy && urlError == null && userError == null,
            ) { Text(if (busy) "正在连接…" else "确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        },
    )
}

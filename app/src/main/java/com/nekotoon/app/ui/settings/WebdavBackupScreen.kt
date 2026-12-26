package com.nekotoon.app.ui.settings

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
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.nekotoon.app.data.prefs.ShelfMode
import com.nekotoon.app.data.repo.AccountState
import com.nekotoon.app.ui.common.AccountLoginDialog
import com.nekotoon.app.ui.common.SettingsTopBar
import com.nekotoon.app.ui.common.AppDialog
import com.nekotoon.app.ui.common.NoticeTone
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.common.SettingsActionRow
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsDropdownRow
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsOption
import com.nekotoon.app.ui.common.SettingsOptionRow
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.common.WarningBanner
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Spacing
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
    val pending by viewModel.backupPreview.collectAsStateWithLifecycle()
    val shelfMode by viewModel.shelfMode.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val officialSyncState by viewModel.officialSyncState.collectAsStateWithLifecycle()
    val officialSyncMeta by viewModel.officialSyncMeta.collectAsStateWithLifecycle()
    val officialFavClasses by viewModel.officialFavClasses.collectAsStateWithLifecycle()
    val officialDefaultFavcid by viewModel.officialDefaultFavcid.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var showLoginForOfficial by remember { mutableStateOf(false) }
    var defaultGroupDropdownOpen by remember { mutableStateOf(false) }
    var configOpen by rememberSaveable { mutableStateOf(false) }
    var urlDraft by rememberSaveable { mutableStateOf("") }
    var userDraft by rememberSaveable { mutableStateOf("") }
    var passwordDraft by rememberSaveable { mutableStateOf("") }
    var revealPassword by rememberSaveable { mutableStateOf(false) }

    /** 正在测连接。期间弹窗不关、按钮禁用 —— 否则用户看不到「确定」被按下去了。 */
    var testing by remember { mutableStateOf(false) }

    /**
     * 正在读云端那份（覆盖确认框的前一步）。
     *
     * ⚠️ 页面自己的状态，**不放进 ViewModel**：这一步是「就地等一个结果」，
     * 用户离开页面时协程被取消，标记跟着消失。放进那个全 App 共用的 ViewModel 里
     * 反而要额外操心取消之后怎么复位。
     */
    var checking by remember { mutableStateOf(false) }

    // ⚠️ **不做「进页面先探一次连接」。** 目录页和恢复页本来就要连一次
    // （`listFolders` / `list`），连不上那里有 `ErrorBox` —— 检查该发生在它真正要紧的
    // 地方。提前探一遍换来的只是把错误提早两秒显示，代价是每进一次页面一个 PROPFIND，
    // 而且网络一抖就把三行锁死、页面里还没有重试的出路。
    //
    // 三个判据层层收紧，每行用自己的那一个：
    //   配置           → 总开关
    //   备份文件夹     → 总开关 + 三个字段填了（**不能**要求文件夹非空，那一页正是选它的地方）
    //   备份 / 恢复    → 总开关 + 填完整（含文件夹）
    val on = settings.enabled
    val credsFilled = webdavCredentialsFilled(settings)
    val configured = webdavConfigured(settings)
    val ready = on && configured && running == null
    val last = stamp

    fun openConfig() {
        urlDraft = settings.url
        userDraft = settings.user
        passwordDraft = settings.password
        revealPassword = false
        configOpen = true
    }

    /**
     * 草稿落盘，并**等它真的写进去**。
     *
     * ⚠️ 必须等：「确定」之后的测试读的是 store，不等的话测到的是**上一份**配置 ——
     * 结果与用户刚填的内容无关。
     *
     * ⚠️ **只写真正变了的字段。** `setWebdavUrl` 会清掉「上次备份」时间戳（换了位置，
     * 那个时间戳就不指向这份备份了）—— 原样确认一遍不该把它抹掉。
     *
     * ⚠️ **不碰 `folder`**：它已经不在这个弹窗里了（改由「备份文件夹」那一行去选），
     * 而它同样会清时间戳。
     */
    suspend fun commitAndAwait(url: String, user: String, password: String) {
        if (url != settings.url) viewModel.setWebdavUrl(url)
        if (user != settings.user) viewModel.setWebdavUser(user)
        if (password != settings.password) viewModel.setWebdavPassword(password)

        // 超时兜底：DataStore 写失败时不能让「确定」永远卡在「正在连接…」
        withTimeoutOrNull(FLUSH_TIMEOUT_MS) {
            viewModel.webdavSettings.first {
                it.url == url && it.user == user && it.password == password
            }
        }
    }

    fun confirmConfig() {
        val url = urlDraft.trim()
        val user = userDraft.trim()
        testing = true
        scope.launch {
            commitAndAwait(url, user, passwordDraft)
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
                // 这也是「连不上时后面三行点不动」的唯一保证 —— 见 `live`。
                // 失败原因留在 `webdavNotice` 里，由下面那个弹窗说明。
                viewModel.setWebdavEnabled(false)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        SettingsTopBar(onBack = onBack, title = SettingsSection.WEBDAV.title)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
        ) {
            SettingsGroup {
                SettingsHeaderCard(
                    position = SettingsCardPosition.FIRST,
                    title = "书架模式",
                )
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    SettingsOptionRow(
                        title = ShelfMode.LOCAL.label,
                        description = "独立管理，支持 WebDAV 备份",
                        selected = shelfMode == ShelfMode.LOCAL,
                        onClick = { viewModel.setShelfMode(ShelfMode.LOCAL) },
                    )
                }
                SettingsCard(SettingsCardPosition.LAST) {
                    SettingsOptionRow(
                        title = ShelfMode.OFFICIAL.label,
                        description = "跟随官方账号同步",
                        selected = shelfMode == ShelfMode.OFFICIAL,
                        onClick = {
                            if (account is AccountState.LoggedIn) {
                                viewModel.setShelfMode(ShelfMode.OFFICIAL)
                            } else {
                                showLoginForOfficial = true
                            }
                        },
                    )
                }
            }

            if (shelfMode == ShelfMode.OFFICIAL) {
                val loggedIn = account is AccountState.LoggedIn
                val busy = officialSyncState.syncing || officialSyncState.historyLoading
                if (officialSyncState.error != null) {
                    WarningBanner(text = "上次同步失败：${officialSyncState.error}")
                }
                SettingsGroup {
                    SettingsHeaderCard(
                        position = SettingsCardPosition.FIRST,
                        title = "官方书架同步",
                    )
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        val defaultOptions = remember(officialFavClasses) {
                            buildList {
                                add(0L to "未分组")
                                officialFavClasses.forEach { c -> add(c.id to c.name) }
                            }
                        }
                        val selectedIdx = defaultOptions
                            .indexOfFirst { it.first == officialDefaultFavcid }
                            .coerceAtLeast(0)
                        SettingsDropdownRow(
                            title = "默认书架",
                            subtitle = "未指定分组时自动加入",
                            options = defaultOptions.map { SettingsOption(label = it.second) },
                            selectedIndex = selectedIdx,
                            onSelect = { idx ->
                                defaultOptions.getOrNull(idx)?.let { (cid, _) ->
                                    viewModel.setOfficialDefaultFavcid(cid)
                                }
                            },
                            expanded = defaultGroupDropdownOpen,
                            onExpandedChange = { defaultGroupDropdownOpen = it },
                            enabled = loggedIn,
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsActionRow(
                            title = "立即同步",
                            icon = Icons.Outlined.Sync,
                            subtitle = when {
                                busy -> "正在同步官方书架…"
                                !loggedIn -> "先登录官方账号"
                                officialSyncMeta.syncedAtMs > 0L ->
                                    "最近同步：${webdavStamp(officialSyncMeta.syncedAtMs)}"
                                else -> "还没有同步过"
                            },
                            enabled = loggedIn && !busy,
                            onClick = { viewModel.syncOfficialShelf(forceFull = false) },
                        )
                    }
                    SettingsCard(SettingsCardPosition.LAST) {
                        SettingsActionRow(
                            title = "全量重新同步",
                            icon = Icons.Outlined.Refresh,
                            subtitle = "重新拉取全量收藏与分类",
                            enabled = loggedIn && !busy,
                            onClick = { viewModel.syncOfficialShelf(forceFull = true) },
                        )
                    }
                }
            } else {
                if (isInsecureHttp(settings.url)) {
                    WarningBanner(
                        text = "http:// 会把账号密码明文发出去。",
                        tone = NoticeTone.Caution,
                    )
                }

                if (last != null && last.failed) {
                    WarningBanner(
                        text = "上次备份失败：${last.error}\n（${webdavStamp(last.errorAt)}）",
                    )
                }

                SettingsGroup {
                    SettingsCard(SettingsCardPosition.SINGLE) {
                        SettingsSwitchRow(
                            title = "启用 WebDAV 备份",
                            subtitle = "明文备份本地书架数据",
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
                            enabled = on,
                            trailing = { RowChevron(enabled = on) },
                            onClick = ::openConfig,
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsActionRow(
                            title = "备份文件夹",
                            icon = Icons.Outlined.FolderOpen,
                            subtitle = webdavFolderLabel(settings.folder),
                            enabled = on && credsFilled,
                            trailing = { RowChevron(enabled = on && credsFilled) },
                            onClick = onOpenFolderPicker,
                        )
                    }
                    SettingsCard(SettingsCardPosition.MIDDLE) {
                        SettingsActionRow(
                            title = "立即备份",
                            icon = Icons.Outlined.CloudUpload,
                            subtitle = when {
                                checking -> "正在检查云端…"
                                running != null -> "正在${running?.label}…"
                                !on -> "先打开上面的开关"
                                settings.folder.isBlank() -> "先选一个「备份文件夹」"
                                last?.hasSuccess == true -> buildString {
                                    append("最近备份：")
                                    append(webdavStamp(last.okAt))
                                    append(" · 收藏 ${last.favorites} 本")
                                    append(" · 分组 ${last.groups} 个")
                                    append(" · 标签 ${last.tags} 个")
                                }
                                else -> "还没有备份过"
                            },
                            enabled = ready && !checking,
                            onClick = {
                                checking = true
                                scope.launch {
                                    viewModel.startBackup()
                                    checking = false
                                }
                            },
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
    }

    if (showLoginForOfficial) {
        AccountLoginDialog(
            viewModel = viewModel,
            onDismiss = {
                showLoginForOfficial = false
                if (viewModel.account.value is AccountState.LoggedIn) {
                    viewModel.setShelfMode(ShelfMode.OFFICIAL)
                }
            },
        )
    }

    if (configOpen) {
        WebdavConfigDialog(
            url = urlDraft,
            onUrlChange = { urlDraft = it },
            user = userDraft,
            onUserChange = { userDraft = it },
            password = passwordDraft,
            onPasswordChange = { passwordDraft = it },
            revealed = revealPassword,
            onToggleReveal = { revealPassword = !revealPassword },
            busy = testing,
            onConfirm = ::confirmConfig,
            onDismiss = { configOpen = false },
        )
    }

    pending?.let { cover ->
        BackupOverwriteDialog(
            preview = cover,
            busy = running != null,
            onConfirm = viewModel::confirmBackup,
            onDismiss = viewModel::dismissBackupPreview,
        )
    }

    notice?.let { text ->
        AppDialog(
            onDismissRequest = viewModel::consumeWebdavNotice,
            title = "WebDAV 备份",
            confirmText = "知道了",
            onConfirm = viewModel::consumeWebdavNotice,
            dismissText = null,
            onDismiss = null,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * 连接配置弹窗：地址 / 账号 / 密码三个输入框 + 取消 / 确定。
 *
 * 控件与校验沿用的是原来的单字段弹窗（`OutlinedTextField` + `supportingText` 行内校验 +
 * 密码「显示」开关），只是把三次输入合并到一次 —— 三个字段本来就属于同一件事，
 * 逐个弹窗要开关三遍。
 *
 * ⚠️ **没有「测试连接」按钮**：「确定」就是测试。
 *
 * ⚠️ **三个字段都是连接的前置条件**，齐了才放行「确定」。少一样都连不上，
 * 让人先去点一下再吃一个 401 是白跑一趟。
 *
 * ⚠️ **「文件夹」不在这里**，它是「备份文件夹」那一行的事：连接之后才谈得上存到哪，
 * 而手敲路径很难猜 —— 那一项从服务器上点选。
 */
@Composable
private fun WebdavConfigDialog(
    url: String,
    onUrlChange: (String) -> Unit,
    user: String,
    onUserChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val urlError = webdavUrlError(url)
    val userError = webdavUserError(user)
    val passwordError = webdavPasswordError(password)
    // 初始为空时不显示「不能为空」：用户此时尚未执行任何操作
    val urlProblem = urlError?.takeIf { url.isNotEmpty() }
    val userProblem = userError?.takeIf { user.isNotEmpty() }
    val passwordProblem = passwordError?.takeIf { password.isNotEmpty() }
    val credsOk = urlError == null && userError == null && passwordError == null

    AppDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = "连接配置",
        confirmText = if (busy) "连接中…" else "确定",
        confirmEnabled = !busy && credsOk,
        onConfirm = onConfirm,
        dismissText = "取消",
        dismissEnabled = !busy,
        onDismiss = onDismiss,
        dismissOnBackPress = !busy,
        dismissOnClickOutside = !busy,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            OutlinedTextField(
                value = url,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !busy,
                isError = urlProblem != null,
                shape = AppShapes.Chip,
                label = { Text("服务器地址") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                supportingText = {
                    Text(
                        text = when {
                            urlProblem != null -> urlProblem
                            isInsecureHttp(url) -> "http:// 会明文传输账号密码"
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
                value = user,
                onValueChange = onUserChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !busy,
                isError = userProblem != null,
                shape = AppShapes.Chip,
                label = { Text("账号") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                supportingText = userProblem?.let { err ->
                    { Text(text = err, color = MaterialTheme.colorScheme.error) }
                },
            )

            OutlinedTextField(
                value = password,
                onValueChange = onPasswordChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !busy,
                isError = passwordProblem != null,
                shape = AppShapes.Chip,
                label = { Text("密码") },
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
                supportingText = {
                    Text(
                        text = passwordProblem ?: "多数网盘需使用应用密码",
                        color = if (passwordProblem != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
            )
        }
    }
}

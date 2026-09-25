package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.repo.BackupPreview
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.NoticeTone
import com.nekotoon.app.ui.common.RowChevron
import com.nekotoon.app.ui.common.SettingsActionRow
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsSwitchRow
import com.nekotoon.app.ui.common.WarningBanner
import com.nekotoon.app.ui.common.formatClock
import com.nekotoon.app.ui.theme.AppShapes
import com.nekotoon.app.ui.theme.Sizes
import com.nekotoon.app.ui.theme.Spacing
import com.nekotoon.app.ui.theme.cardContainer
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
    val scope = rememberCoroutineScope()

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

            // 开关一组、其余四个动作一组：同一组里放「要不要用」和「怎么用」，
            // 五行会被读成平级的五个选项。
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
                        // 这一行的副标题说它是干什么的，不承担连接状态 ——
                        // 连不上会在目录页 / 恢复页 / 备份结果里当场报出来
                        subtitle = "服务器地址、账号与密码",
                        // 进弹窗也是「去别处」，照样给尖括号
                        enabled = on,
                        trailing = { RowChevron(enabled = on) },
                        onClick = ::openConfig,
                    )
                }
                SettingsCard(SettingsCardPosition.MIDDLE) {
                    // ⚠️ **文件夹不放在配置弹窗里。** 它是连接成功之后才谈得上的事，
                    // 而且手敲路径很难猜 —— 单独一行，点进去从服务器上选。
                    //
                    // ⚠️ 判据是 `credsFilled` 而不是 `configured`：后者要求文件夹非空，
                    // 而这一页正是把文件夹选出来的地方 —— 拿它当判据会把自己锁死。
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
                    // 动作行不用 `SettingsRow`：那个会给可跳转的行画尖括号，
                    // 而这里只是就地触发一次备份。**也不给尖括号**，见 `RowChevron`。
                    SettingsActionRow(
                        title = "立即备份",
                        icon = Icons.Outlined.CloudUpload,
                        subtitle = when {
                            // 「正在检查云端」必须有自己的文案：这一步要连一次服务器（一秒上下），
                            // 期间什么都不显示的话，用户只会觉得点了没反应，然后去点第二遍。
                            checking -> "正在检查云端…"
                            running != null -> "正在${running?.label}…"
                            // 灰着的时候要说清缺哪一步，不然用户只会觉得「点了没反应」
                            !on -> "先打开上面的开关"
                            settings.folder.isBlank() -> "先选一个「备份文件夹」"
                            last?.hasSuccess == true -> buildString {
                                append("最近备份：")
                                append(webdavStamp(last.okAt))
                                append(" · 收藏 ${last.favorites} 本")
                                append(" · 分组 ${last.groups} 个")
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
 * 覆盖确认框：**今天那份已经存在时**，写上去之前先让用户看清两边各有什么。
 *
 * 备份是「今天一份」，覆盖的就是今天那一份 —— 而云端那份可能来自**另一台设备**
 * （今天早些时候传的），它的收藏这台机器上根本没有。不拦一道的话，按一下按钮
 * 那些收藏在今天的文件里就没了。
 *
 * ## 版式：上面那份 → 下面那份
 *
 * 两边各一张卡、读数左右对齐，中间一支向下的箭头 —— **箭头指的方向就是写入方向**
 * （本机那份盖到云端那份上）。云端多的那几项在右边标出来，方向也不用猜：
 * 用户扫一眼就知道自己会丢掉什么，不必去比两个数哪个大。
 *
 * ⚠️ 数字全部来自真实内容（[BackupPreview]）：云端那份是刚从服务器读回来解出来的，
 * 本地那份是按**点下去那一刻**的本地状态算出来的。不靠文件名或时间戳推断。
 *
 * ⚠️ **今天还没有那份时不弹这个框**（新增一份不丢东西），所以 [BackupPreview.cloud]
 * 在这里必然非空 —— `?: return` 只是把这条前提写在代码里。
 */
@Composable
private fun BackupOverwriteDialog(
    preview: BackupPreview,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cloud = preview.cloud ?: return
    val diff = preview.diff

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("覆盖今天那份备份？") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SnapshotCard(
                    title = "本机现在",
                    note = null,
                    favorites = preview.local.favorites.size,
                    groups = preview.local.groups.size,
                    lostFavorites = 0,
                    lostGroups = 0,
                )

                OverwriteArrow()

                SnapshotCard(
                    title = "云端今天那份",
                    // 只给时分：文件名就是今天，日期是重复的；它此刻的意义是
                    // 「今天几点写上去的」—— 一眼看出那是今天早些时候、可能来自另一台设备
                    note = "${formatClock(cloud.exportedAt)} 写入",
                    favorites = cloud.favorites.size,
                    groups = cloud.groups.size,
                    lostFavorites = diff.cloudOnlyFavorites,
                    lostGroups = diff.cloudOnlyGroups,
                )

                Text(
                    text = if (diff.losesAnything) {
                        // 用户真正关心的：会丢什么。第一句说丢了什么，第二句说丢的范围
                        "云端有 ${cloudOnlyLabel(diff)}不在本机，覆盖后今天这份就没有它们了。" +
                            "其他日期的备份不受影响。"
                    } else {
                        // ⚠️ **只能说比对过的这两项。** 云端那份**会被覆盖掉**，这一点
                        // 不会因为它比本机少而变化；而且收藏的元数据快照、addedAt 这些
                        // 都没进比对 —— 写「不会丢东西」是把没验过的事说成验过了。
                        "云端那份的收藏与分组，本机都有。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (diff.losesAnything) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !busy) { Text("覆盖") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 一边的快照：标题（+ 副注）+ 两行读数。
 *
 * 底取 `cardContainer`，与对话框自己的容器色（M3 的 `surfaceContainerHigh`）差一档明度 ——
 * 这就是本项目里「卡在页面上」的层次手法，零阴影。
 *
 * @param lostFavorites / [lostGroups] 这一边**多出来**的量，`0` = 不画。
 *   只给云端那一边传：用户要判断的是「云端有没有本机缺的东西」。
 */
@Composable
private fun SnapshotCard(
    title: String,
    note: String?,
    favorites: Int,
    groups: Int,
    lostFavorites: Int,
    lostGroups: Int,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.Card,
        color = MaterialTheme.colorScheme.cardContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                note?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SnapshotLine(label = "收藏", value = favorites, unit = "本", lost = lostFavorites)
            SnapshotLine(label = "分组", value = groups, unit = "个", lost = lostGroups)
        }
    }
}

/** 快照里的一行读数。右边那半只有真的多出来时才出现。 */
@Composable
private fun SnapshotLine(label: String, value: Int, unit: String, lost: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$label $value $unit",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (lost > 0) {
            Text(
                text = "多 $lost $unit",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** 两张卡之间那支箭：**指向写入方向**（本机那份盖到云端那份上）。 */
@Composable
private fun OverwriteArrow() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Filled.ArrowDownward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.IconRow),
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            text = "覆盖",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
                    value = user,
                    onValueChange = onUserChange,
                    singleLine = true,
                    enabled = !busy,
                    isError = userProblem != null,
                    label = { Text("账号") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    supportingText = {
                        Text(
                            // ⚠️ 「应用密码」那句挂在密码那一格上，不在这里重复
                            text = userProblem ?: "服务商给的登录用户名",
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
                    isError = passwordProblem != null,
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
                    supportingText = {
                        Text(
                            text = passwordProblem ?: "多数网盘要用「应用密码」",
                            color = if (passwordProblem != null) {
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
            // 「确定」= 存盘 + 测试连接，所以文案随测试状态走
            TextButton(
                onClick = onConfirm,
                enabled = !busy && credsOk,
            ) { Text(if (busy) "正在连接…" else "确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        },
    )
}

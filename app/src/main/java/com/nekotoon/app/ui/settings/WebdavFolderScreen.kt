package com.nekotoon.app.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nekotoon.app.data.net.RemoteFolder
import com.nekotoon.app.data.prefs.DEFAULT_WEBDAV_FOLDER
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.SettingsActionRow
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.brief
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.common.toUiError
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * 选择 WebDAV 文件夹：**只列入口目录这一层**。
 *
 * ⚠️ **不做逐层下钻。** 「服务器地址」与「文件夹」之间没有通用切分点（各服务商的入口
 * 前缀不同），所以入口段由用户填写、自建文件夹在本页点出来 —— 一层就够。多层的代价
 * 不只是多几个控件：每退一级都要重新列举一次，整页会被加载态顶掉再换回来。
 */
@Composable
fun WebdavFolderScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.webdavSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val notify = LocalNotifier.current

    // 入口 = 未选择文件夹时的基址；上一页修改地址后该值改变，需要重新列举。
    val rootUrl = remember(settings.url) { webdavBase(settings.copy(folder = "")) ?: "" }

    var folders by remember { mutableStateOf<List<RemoteFolder>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    // 存异常本身而不是它的 message：主句 / 详情两层要分开展示，见 `UiError`
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var creating by remember { mutableStateOf(false) }

    suspend fun load() {
        loading = true
        failure = null
        viewModel.listFolders(rootUrl).fold(
            onSuccess = { folders = it },
            onFailure = { failure = it },
        )
        loading = false
    }

    LaunchedEffect(rootUrl) {
        if (rootUrl.isNotEmpty()) load()
    }

    /** 选中一个文件夹并退出本页。 */
    fun choose(folder: String) {
        viewModel.setWebdavFolder(folder)
        // 提示在 `onBack()` 之前发：提示条的宿主挂在 `AppNavHost` 上，不受本页退出影响
        // （见 `LocalNotifier`）。
        notify("已设为备份文件夹")
        onBack()
    }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.WEBDAV_FOLDER.title)

        if (rootUrl.isEmpty()) {
            EmptyBox(
                icon = Icons.Outlined.FolderOff,
                title = "还没设置服务器",
                description = "先在上一页把 WebDAV 地址填好。",
            )
            return@Column
        }

        Box(Modifier.fillMaxSize()) {
            val error = failure
            when {
                loading -> LoadingBox()

                error != null -> ErrorBox(error.toUiError(), onRetry = { scope.launch { load() } })

                else -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        // 左右 16dp 由**页面**提供，卡片自身不带
                        .padding(horizontal = Spacing.lg)
                        .padding(bottom = Spacing.xl),
                ) {
                    // 头卡 + 每个子文件夹 + 「新建文件夹」
                    val count = folders.size + 2
                    SettingsGroup {
                        SettingsHeaderCard(
                            position = SettingsCardPosition.FIRST,
                            title = "存到哪个文件夹",
                            // ⚠️ 没有「用入口目录」这条出路：备份必须有自己的一层目录，
                            // 见 `webdavConfigured`
                            subtitle = "只列入口目录下的文件夹。备份要放在其中一层里。",
                        )
                        folders.forEachIndexed { index, folder ->
                            SettingsCard(settingsCardPosition(index + 1, count)) {
                                FolderChoiceRow(
                                    title = folder.name,
                                    selected = settings.folder == folder.name,
                                    onClick = { choose(folder.name) },
                                )
                            }
                        }
                        // 「添加一项」统一做成列表卡的最后一行（见 `SettingsActionRow`）。
                        SettingsCard(SettingsCardPosition.LAST) {
                            SettingsActionRow(
                                title = "新建文件夹",
                                icon = Icons.Outlined.CreateNewFolder,
                                onClick = { creating = true },
                            )
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NewFolderDialog(
            // 默认就是备份该落的那个文件夹名
            initialText = DEFAULT_WEBDAV_FOLDER,
            onDismiss = { creating = false },
            // 返回失败原因；`null` = 成功
            onSubmit = { name ->
                viewModel.createFolder(rootUrl, name).fold(
                    onSuccess = {
                        // ⚠️ 先收弹窗再退出本页。它是独立 window，不跟页面转场走 ——
                        // 留着它会在出场动画里浮着。
                        creating = false
                        choose(name)
                        null
                    },
                    onFailure = { it.brief() },
                )
            },
        )
    }
}

/**
 * 一行可选中的文件夹。**当前生效的那个用右侧取值标记**，不另画勾 ——
 * 一屏同类的取值行，尖括号 + 取值标记就是本项目已有的语言。
 */
@Composable
private fun FolderChoiceRow(
    title: String,
    onClick: () -> Unit,
    selected: Boolean,
) {
    SettingsRow(
        title = title,
        valueText = if (selected) "当前" else null,
        valueEmphasis = selected,
        onClick = onClick,
    )
}

/**
 * 新建文件夹。校验分两段：**本地**（为空 / 含斜杠 / 过长）即时禁用确认键；**远端**
 * （同名已存在 / 无权限）在提交后返回，错误显示在同一输入框下方且**不关闭弹框**，
 * 以便改名后重试。
 */
@Composable
private fun NewFolderDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onSubmit: suspend (String) -> String?,
) {
    var text by remember { mutableStateOf(initialText) }
    var busy by remember { mutableStateOf(false) }
    var remoteError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val localError = webdavFolderNameError(text)
    // 初始状态不显示「不能为空」：用户此时尚未执行任何操作
    val localShown = text.isNotEmpty() && localError != null
    val remote = remoteError
    val message = when {
        localShown -> localError
        remote != null -> remote
        else -> null
    }
    val isError = localShown || remote != null

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("新建文件夹") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    remoteError = null
                },
                singleLine = true,
                enabled = !busy,
                isError = isError,
                supportingText = message?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
            )
        },
        confirmButton = {
            TextButton(
                enabled = localError == null && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val failure = onSubmit(text.trim())
                        busy = false
                        if (failure == null) onDismiss() else remoteError = failure
                    }
                },
            ) { Text(if (busy) "新建中…" else "新建") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        },
    )
}

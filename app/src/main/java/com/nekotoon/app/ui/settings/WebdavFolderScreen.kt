package com.nekotoon.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import com.nekotoon.app.ui.common.AppTextButton
import com.nekotoon.app.ui.common.AppTopBar
import com.nekotoon.app.ui.common.EmptyBox
import com.nekotoon.app.ui.common.ErrorBox
import com.nekotoon.app.ui.common.LoadingBox
import com.nekotoon.app.ui.common.LocalNotifier
import com.nekotoon.app.ui.common.PageActionButton
import com.nekotoon.app.ui.common.SettingsActionRow
import com.nekotoon.app.ui.common.SettingsCard
import com.nekotoon.app.ui.common.SettingsCardPosition
import com.nekotoon.app.ui.common.SettingsGroup
import com.nekotoon.app.ui.common.SettingsHeaderCard
import com.nekotoon.app.ui.common.SettingsRow
import com.nekotoon.app.ui.common.settingsCardPosition
import com.nekotoon.app.ui.common.toUiError
import com.nekotoon.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * 选择 WebDAV 文件夹：从入口地址逐层向下，已走过的层级记录在 [path] 中。
 *
 * 「服务器地址」与「文件夹」之间不存在通用切分点 —— 各服务商的入口前缀不同，故入口段
 * 由用户填写或粘贴，其自建文件夹应在本页点选。
 */
@Composable
fun WebdavFolderScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.webdavSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val notify = LocalNotifier.current

    // 入口 = 未选择文件夹时的基址；上一页修改地址后该值改变，需重新开始。
    val rootUrl = remember(settings.url) { webdavBase(settings.copy(folder = "")) ?: "" }

    // 已走过的层级，首项固定为入口自身。
    // ⚠️ **必须使用 `rootUrl` 作为 key**：否则会固定为首次组合时的取值，而该时刻
    // DataStore 通常尚未读回（rootUrl 为空串），页面将始终为空白。
    var path by remember(rootUrl) {
        mutableStateOf(listOf(Breadcrumb("入口", rootUrl)))
    }
    var folders by remember { mutableStateOf<List<RemoteFolder>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    // 存异常本身而不是它的 message：主句 / 详情两层要分开展示，见 `UiError`
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var creating by remember { mutableStateOf(false) }

    val current = path.lastOrNull()?.url.orEmpty()

    suspend fun load(url: String) {
        loading = true
        failure = null
        viewModel.listFolders(url).fold(
            onSuccess = { folders = it },
            onFailure = { failure = it },
        )
        loading = false
    }

    LaunchedEffect(current) {
        if (current.isNotEmpty()) load(current)
    }

    // 返回键：多层目录下先退一层，退到入口才离开本页。
    // ⚠️ 缺少该处理时，进入三层后按一次返回会直接退出整个浏览页，需重新进入并逐层下钻。
    BackHandler(enabled = path.size > 1) { path = path.dropLast(1) }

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

                error != null -> ErrorBox(error.toUiError(), onRetry = { scope.launch { load(current) } })

                else -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        // 左右 16dp 由**页面**提供，卡片自身不带
                        .padding(horizontal = Spacing.lg)
                        .padding(bottom = Spacing.xl),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xxl),
                ) {
                    SettingsGroup {
                        SettingsHeaderCard(
                            position = SettingsCardPosition.FIRST,
                            title = "当前位置",
                            // 「上一级」是次级动作，放头卡右侧。入口层没有上一级，置灰而非隐藏。
                            action = {
                                AppTextButton(
                                    enabled = path.size > 1,
                                    onClick = { path = path.dropLast(1) },
                                ) { Text("上一级") }
                            },
                        )
                        SettingsCard(SettingsCardPosition.LAST) {
                            SettingsRow(
                                title = "路径",
                                valueText = path.joinToString(" / ") { it.name },
                                onClick = null,
                            )
                        }
                    }

                    // ⚠️ 分组与它的主动作按钮之间用 12dp，比组间距 28dp 紧，按钮才看得出属于上面那一组。
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        SettingsGroup {
                            SettingsHeaderCard(
                                position = SettingsCardPosition.FIRST,
                                title = "子文件夹",
                            )
                            folders.forEachIndexed { index, folder ->
                                SettingsCard(settingsCardPosition(index + 1, folders.size + 2)) {
                                    // 仅「进入下一层」的行带尖括号：「新建文件夹」不是跳转目标
                                    SettingsActionRow(
                                        title = folder.name,
                                        icon = Icons.Outlined.Folder,
                                        onClick = { path = path + Breadcrumb(folder.name, folder.url) },
                                        trailing = {
                                            Icon(
                                                imageVector = Icons.Filled.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        },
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

                        // 页面级主动作：通栏、直接铺在页面底上（见 `PageActionButton`）。
                        // 选定的是**当前这一层**，而非其中的某个子文件夹。
                        PageActionButton(
                            text = "就用这个文件夹",
                            onClick = {
                                viewModel.setWebdavFolder(relativeFolderPath(path.map { it.name }))
                                // 提示在 `onBack()` 之前发：提示条的宿主挂在 `AppNavHost`
                                // 上，不受本页退出影响（见 `LocalNotifier`）。
                                notify("已设为备份文件夹")
                                onBack()
                            },
                        )
                    }
                }
            }
        }
    }

    if (creating) {
        NewFolderDialog(
            onDismiss = { creating = false },
            // 返回失败原因；`null` = 成功
            onSubmit = { name ->
                viewModel.createFolder(current, name).fold(
                    onSuccess = { url ->
                        // ⚠️ 新建后直接进入，不得重新列举目录来查找：部分服务端存在
                        // 最终一致性延迟，新建目录可能尚未出现在列表中。
                        path = path + Breadcrumb(name, url)
                        notify("已新建「$name」")
                        null
                    },
                    onFailure = { it.message ?: it.javaClass.simpleName },
                )
            },
        )
    }
}

private data class Breadcrumb(val name: String, val url: String)

/**
 * 新建文件夹。校验分两段：**本地**（为空 / 含斜杠 / 过长）即时禁用确认键；**远端**
 * （同名已存在 / 无权限）在提交后返回，错误显示在同一输入框下方且**不关闭弹框**，
 * 以便改名后重试。
 */
@Composable
private fun NewFolderDialog(
    onDismiss: () -> Unit,
    onSubmit: suspend (String) -> String?,
) {
    var text by remember { mutableStateOf("") }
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

/**
 * 已走过的层级（显示名）→ 设置中的**相对路径**（`我的备份/wnacg`）。
 *
 * ⚠️ 只取**第一层之后**的名称：首项为「入口」自身，不属于被选中的文件夹。空路径表示
 * 直接使用入口地址。
 * ⚠️ 使用**显示名**而非从 URL 反解：URL 中的对应段为 percent-encoded，反解需先解码
 * 并防止二次编码，容易在往返中丢失。
 */
internal fun relativeFolderPath(names: List<String>): String =
    names.drop(1).filter { it.isNotBlank() }.joinToString("/")

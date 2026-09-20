package com.wnacgreader.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wnacgreader.app.data.net.RemoteFolder
import com.wnacgreader.app.ui.common.AppTextButton
import com.wnacgreader.app.ui.common.AppTopBar
import com.wnacgreader.app.ui.common.EmptyBox
import com.wnacgreader.app.ui.common.ErrorBox
import com.wnacgreader.app.ui.common.LabeledRow
import com.wnacgreader.app.ui.common.LoadingBox
import com.wnacgreader.app.ui.common.PrimaryButton
import com.wnacgreader.app.ui.common.SettingSection
import com.wnacgreader.app.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * 选一个文件夹。
 *
 * ## 为什么要有这一页
 *
 * 「服务器地址」和「文件夹」之间**没有通用的切分点**：坚果云的 WebDAV 入口是
 * `https://dav.jianguoyun.com/dav/`（`/dav` 是服务商的固定前缀，不是用户的文件夹），
 * Nextcloud 是 `https://host/remote.php/dav/files/<用户名>/`。
 *
 * 所以入口那一段只能由用户填 / 粘贴（服务商就是这么给的），而**他自己建的文件夹
 * 应该是点出来的**，不是接着 URL 敲出来的。这一页就是干这个的。
 *
 * ## 从哪开始
 *
 * 从**入口地址**开始（`webdavBase` 在没有选文件夹时的样子），一层层往下点。
 * 走过的每一层都记在 [path] 里，点面包屑能跳回去。
 *
 * ## 什么时候能进来
 *
 * 只有「地址 + 账号」都填了才让进（`enabled`）—— 列出目录要能连上服务器。
 * 密码可以为空。
 */
@Composable
fun WebdavFolderScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.webdavSettings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // 入口本身 = 「没有选文件夹时」的那个基址。它变了（用户在上一页改了地址）就要重来。
    val rootUrl = remember(settings.url) { webdavBase(settings.copy(folder = "")) ?: "" }

    // 走过的每一层。第一项永远是入口自己。
    // ⚠️ **必须拿 rootUrl 当 key。** 不加 key 的话会把**首次组合**那一刻的值冻住，
    // 而首次组合时 DataStore 往往还没读回来（rootUrl 是空串）—— 于是永远显示空页面。
    var path by remember(rootUrl) {
        mutableStateOf(listOf(Breadcrumb("入口", rootUrl)))
    }
    var folders by remember { mutableStateOf<List<RemoteFolder>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }

    val current = path.lastOrNull()?.url.orEmpty()

    suspend fun load(url: String) {
        loading = true
        failure = null
        viewModel.listFolders(url).fold(
            onSuccess = { folders = it },
            onFailure = { failure = it.message ?: it.javaClass.simpleName },
        )
        loading = false
    }

    LaunchedEffect(current) {
        if (current.isNotEmpty()) load(current)
    }

    // 返回键：**在多层目录里先退一层**，退到入口才离开这一页。
    //
    // ⚠️ 不加这个的话，下钻三层之后按一次返回会直接丢掉整个浏览页（回到「备份」页），
    // 用户得重新点进来、重新往下走。而这一页本身就是「浏览」——「上一页」在这里
    // 指的就是上一层目录。
    BackHandler(enabled = path.size > 1) { path = path.dropLast(1) }

    Column(Modifier.fillMaxSize()) {
        AppTopBar(onBack = onBack, title = SettingsSection.WEBDAV_FOLDER.title)

        if (rootUrl.isEmpty()) {
            EmptyBox("先把服务器地址填好，再回来选文件夹。")
            return@Column
        }

        Box(Modifier.fillMaxSize()) {
            val error = failure
            when {
                loading -> LoadingBox()

                error != null -> ErrorBox(error, onRetry = { scope.launch { load(current) } })

                else -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    SettingSection(
                        title = "当前位置",
                        modifier = Modifier.padding(top = Spacing.sm),
                        hint = "「入口」是你在上一页填的那个地址。备份会存到这个文件夹里，一天一份。",
                    ) {
                        LabeledRow(label = "路径", value = path.joinToString(" / ") { it.name })
                        if (path.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                AppTextButton(onClick = { path = path.dropLast(1) }) { Text("上一级") }
                                AppTextButton(onClick = { path = path.take(1) }) { Text("回到入口") }
                            }
                        }
                    }

                    SettingSection(
                        title = "子文件夹",
                        modifier = Modifier.padding(top = Spacing.lg),
                        hint = "没有合适的就新建一个。备份文件会直接铺在选中的文件夹里。",
                    ) {
                        folders.forEach { folder ->
                            FolderRow(
                                folder = folder,
                                onClick = { path = path + Breadcrumb(folder.name, folder.url) },
                            )
                        }
                        ActionRow(
                            icon = Icons.Outlined.CreateNewFolder,
                            title = "新建文件夹",
                            onClick = { creating = true },
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
                    ) {
                        // 选定的是**当前这一层**（不是选中的某个子文件夹）——
                        // 所以「进去看一眼再退回来选它」和「在这里直接选」是同一个结果。
                        PrimaryButton(
                            onClick = {
                                viewModel.setWebdavFolder(relativeFolderPath(path.map { it.name }))
                                onBack()
                            },
                        ) { Text("就用这个文件夹") }
                    }
                }
            }
        }
    }

    if (creating) {
        NewFolderDialog(
            onDismiss = { creating = false },
            // 返回的是「失败原因」；null = 成了
            onSubmit = { name ->
                viewModel.createFolder(current, name).fold(
                    onSuccess = { url ->
                        // ⚠️ **建完直接进去。** 建一个文件夹的意图就是要用它 ——
                        // 让用户再点一次是多余的。也不重新列举一遍去找它：
                        // 有的服务端刚建完还没进 listing（最终一致），那样会「建好了但找不着」。
                        path = path + Breadcrumb(name, url)
                        null
                    },
                    onFailure = { it.message ?: it.javaClass.simpleName },
                )
            },
        )
    }
}

private data class Breadcrumb(val name: String, val url: String)

@Composable
private fun FolderRow(folder: RemoteFolder, onClick: () -> Unit) {
    ActionRow(
        icon = Icons.Outlined.Folder,
        title = folder.name,
        onClick = onClick,
        // 只有「进下一层」的行才有尖括号 —— 「新建文件夹」不是一个去处，给它加会误导
        trailing = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
    )
}

/**
 * 卡片里一行可点的动作。
 *
 * ⚠️ 分割线画在**自身上方**、最后一行不留 —— 画在下方的话会和卡片自己的下边缘
 * 叠成两条（`favorite-groups.md` 记过这一条）。
 */
@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(start = Spacing.lg),
        )
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = Spacing.md)
                        .size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                trailing?.invoke()
            }
        }
    }
}

/**
 * 新建文件夹。
 *
 * 校验走两段：**本地**（空 / 带斜杠 / 太长）当场禁用确认键；**远端**（同名已存在 /
 * 没权限）在按下之后才回来 —— 那时把错误显示在同一个输入框下面，**不关弹框**，
 * 用户改个名字就能重来（关掉的话他得从头再敲一遍）。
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
    // 刚打开时别先骂一句「不能为空」—— 那一刻用户什么都还没做
    val localShown = text.isNotEmpty() && localError != null
    val remote = remoteError
    val message = when {
        localShown -> localError.orEmpty()
        remote != null -> remote
        else -> "建在当前这一层下面"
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
                supportingText = {
                    Text(
                        text = message,
                        color = if (isError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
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
 * 走过的那几层（显示名）→ 存进设置里的**相对路径**（`我的备份/wnacg`）。
 *
 * ⚠️ 只取**第一层之后的**名字：第一项是「入口」自己，它不是「选中的文件夹」。
 * 空路径 = 直接用入口地址。
 *
 * ⚠️ 用浏览器里的**显示名**而不是从 URL 里反解：URL 里那一段是 percent-encoded 的，
 * 反解既要解码又要防着二次编码 —— 而显示名就是用户看见的那个，原样存下去，
 * 拼基址时交给 `HttpUrl` 去编码，一个来回都不丢。
 *
 * 单独抽成纯函数是为了能进单测 —— 它是这一页唯一一处「点了几下 → 存成什么」的规则。
 */
internal fun relativeFolderPath(names: List<String>): String =
    names.drop(1).filter { it.isNotBlank() }.joinToString("/")

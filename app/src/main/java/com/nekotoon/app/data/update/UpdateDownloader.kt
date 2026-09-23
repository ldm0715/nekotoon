package com.nekotoon.app.data.update

import android.content.Context
import com.nekotoon.app.data.repo.ReleaseInfo
import com.nekotoon.app.data.repo.UpdateRepo
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 更新包下载这条链的**唯一真源**。
 *
 * 与 Activity 解耦（跑在 `container.appScope`）：退出 App 也不断，而弹层只是它的
 * 一个观察者 —— 进度**不**往 `UpdateViewModel` 里写，那里一写就又会出现
 * 「关掉弹层被下一次进度回调弹回来」。
 */
sealed interface UpdateDownload {
    /** 每次下载会话单调递增。既让 `StateFlow` 能区分两次下载，也是「安装只做一次」的判据。 */
    val id: Long

    val info: ReleaseInfo

    /** 进行中。[progress] 为负 = 服务器没给长度（不确定态）。 */
    data class Running(
        override val id: Long,
        override val info: ReleaseInfo,
        val progress: Float,
    ) : UpdateDownload

    /** 下完且验签通过，等安装。 */
    data class Ready(
        override val id: Long,
        override val info: ReleaseInfo,
        val file: File,
    ) : UpdateDownload
}

/** 一次失败。带单调 id 当消费判据（同 `UpdateMessage`）—— 连着两次同一句文案也要能各发一次。 */
data class UpdateError(val id: Long, val message: String)

class UpdateDownloader(
    private val context: Context,
    private val repo: UpdateRepo,
    private val notifier: UpdateNotifier,
    private val scope: CoroutineScope,
) {

    private val _state = MutableStateFlow<UpdateDownload?>(null)
    val state: StateFlow<UpdateDownload?> = _state.asStateFlow()

    private val _error = MutableStateFlow<UpdateError?>(null)
    val error: StateFlow<UpdateError?> = _error.asStateFlow()

    private var job: Job? = null
    private var errorId = 0L

    /**
     * ⚠️ 必须是**独立递增**的字段，不能从 `_state.value.id` 推 —— 取消之后 `_state` 归
     * `null`，推出来的 id 会从头开始，而下游拿它做「这次 Ready 装过了吗」的判据，
     * 重复的 id 会让下一次下载的安装被静默跳过。
     */
    private var sessionId = 0L

    /** @return 真的起了一次下载。没起（已在跑 / 待安装 / 没有 APK 地址）返回 `false`。 */
    fun start(info: ReleaseInfo): Boolean {
        // ⚠️ `Ready` 也要挡：重下会截断安装器正在读的那个文件（`stagingFile` 的文件名
        // 来自 asset name，同一个版本就是同一个路径）。
        if (job?.isActive == true || _state.value is UpdateDownload.Ready) return false
        val url = info.apkUrl ?: return false

        val id = ++sessionId
        job = scope.launch {
            val target = ApkInstaller.stagingFile(context, info.apkName ?: "nekotoon.apk")
            clearStaleApks(keep = target)

            _state.value = UpdateDownload.Running(id, info, -1f)
            notifier.progress(info, -1f)

            try {
                repo.download(url, target) { progress ->
                    _state.value = UpdateDownload.Running(id, info, progress)
                    notifier.progress(info, progress)
                }
                // 刚好在下完那一刻被取消：下面的验签不可取消、会照跑完，别把结果落下去。
                // ⚠️ 这一句必须在 `try` **之内** —— 抛出去要走下面那条 catch 收尾，
                // 在外面的话状态就卡在 `Running`、顺手把刚下好的文件留下。
                currentCoroutineContext().ensureActive()
            } catch (e: Exception) {
                // ⚠️ **收尾必须在判断取消之前**。取消会让阻塞中的 socket 抛
                // `SocketException: Socket closed`，而那一刻 job 已经取消 ——
                // 先 `ensureActive()` 再清理的话那几行永远执行不到，界面就停在
                // 「正在下载」，而 job 已经结束，再点取消也点不动。
                target.delete()
                _state.value = null
                notifier.clearProgress()
                if (e is CancellationException || !currentCoroutineContext().isActive) {
                    // 用户点了取消。**不发任何文案** —— 在 appScope 里能被观察到的取消
                    // 只可能来自 `cancel()`，那是他要的结果，不是失败。
                    throw CancellationException("下载已取消", e)
                }
                emit(e.message ?: "下载失败")
                return@launch
            }

            // ⚠️ 验签必须在 install 之前，且失败就删文件 —— 这是这条 OTA 路径唯一的安全边界。
            val check = ApkInstaller.verify(context, target)
            if (check != ApkCheck.OK) {
                target.delete()
                _state.value = null
                notifier.clearProgress()
                emit(ApkInstaller.failureMessage(context, check) ?: "安装包校验不通过，已丢弃")
                return@launch
            }

            // 只落状态 + 发通知。**绝不在这里 `startActivity`** —— 这时 App 多半在后台，
            // 后台启动 Activity 会被系统静默挡掉，拉起安装器是前台或通知点击的事。
            _state.value = UpdateDownload.Ready(id, info, target)
            notifier.ready(info, target)
        }
        return true
    }

    /** 只取消这一个子 Job，不碰 `appScope`。 */
    fun cancel() {
        job?.cancel()
    }

    /** 安装器已经拉起来了：清掉「待安装」状态与那条通知。 */
    fun clearReady() {
        if (_state.value is UpdateDownload.Ready) _state.value = null
        notifier.clearReady()
    }

    fun consumeError() {
        _error.value = null
    }

    /**
     * 清掉 `cacheDir/update/` 下**别的**版本的残留包（上一次更新留下的）。
     *
     * ⚠️ **不能无条件清空整个目录**：那会把「已下载、等安装」那份（通知里的
     * PendingIntent 正指着它）一起删掉。
     */
    private fun clearStaleApks(keep: File) {
        val dir = keep.parentFile ?: return
        runCatching {
            dir.listFiles { f -> f.isFile && f.extension.equals("apk", ignoreCase = true) }
                ?.filter { it.absolutePath != keep.absolutePath }
                ?.forEach { it.delete() }
        }
    }

    private fun emit(message: String) {
        _error.value = UpdateError(++errorId, message)
    }
}

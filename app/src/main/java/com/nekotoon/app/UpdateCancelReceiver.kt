package com.nekotoon.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nekotoon.app.data.update.UpdateNotifier

/**
 * 通知栏那枚「取消」。见 `UpdateNotifier.cancelIntent`。
 *
 * ⚠️ **建在根包**：它拿容器只能靠 `applicationContext as App`，而 `data/` 与 `di/`
 * 对根包是零 import（Worker 走的是 `AppWorkerFactory` 的构造注入）。把这次强转和
 * `MainActivity` 放在同一侧，`data/` 那边只留一条 action 字符串。
 *
 * 进程已经死了的话，这条广播会把进程拉起来、建一整个容器，然后 cancel 一个不存在的
 * Job —— 无害，而且容器构造期那句「撤掉进行中的通知」正好把这条过期通知清掉。
 */
class UpdateCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != UpdateNotifier.ACTION_CANCEL) return
        (context.applicationContext as? App)?.container?.updateDownloader?.cancel()
    }
}

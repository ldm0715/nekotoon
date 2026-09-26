package com.nekotoon.app.data.log

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/** 记录类型。UI 上分别念作「崩溃」「严重错误」。 */
enum class ErrorLogKind { CRASH, ERROR }

// 文件名的形态。文件级的纯函数（`parseEntryName` / `prunePlan`）也要用，所以放在这里，
// 而不是 `ErrorLog` 内部 —— 两边各写一份字面量正是这个项目反复踩的坑。
private const val PREFIX_CRASH = "crash_"
private const val PREFIX_ERROR = "error_"
private const val SUFFIX = ".txt"
private const val SUFFIX_PART = ".part"

/**
 * 一条记录。**不含正文** —— 正文按需从文件读，省得 20 条堆栈都留在内存里。
 *
 * ⚠️ 字段名刻意避开「标题」一词：`WorkSafeGuardTest` 扫的是「接收者点标题」那种写法，
 * 这里真用那个名字的话，UI 读一次就会让那条测试变红 —— 而它的报错是
 * 「渲染了作品标题却没调 maskedTitle」，会把后来者彻底带偏。
 * （本文件里 `formatText(` 恰好含 `Text(`，所以那两条规则合起来对这里是敏感的。）
 */
data class ErrorLogEntry(
    val name: String,
    /** 写入时刻（epochMillis），从文件名解析。 */
    val at: Long,
    val kind: ErrorLogKind,
)

/**
 * 崩溃与严重错误的本地记录。**纯本地，不联网、不上报。**
 *
 * ## 为什么要它
 *
 * release 包的堆栈经 R8 混淆（`zp1.a` 那种），logcat 的 crash buffer 只留最近一次，
 * 用户也不可能随时连电脑 —— 装机用户的崩溃现场**根本抓不到**。这个类把现场落盘，
 * 让用户在「设置 → 关于 → 错误日志」里自己取出来。
 *
 * ## 什么该记：五问全「是」才记
 *
 * 1. **不可用** —— 它让某个功能对用户彻底不可用吗？
 * 2. **自负** —— 用户自己能恢复吗？（下拉刷新、重进页面、切线路、重启 —— 能 → 不记）
 * 3. **无声** —— 它是否已经被 `runCatching` / `Log.w` **静默吃掉**了？
 *    ★ 这条是关键：**错误日志是「没人看见的故障」的出口，不是所有故障的出口**。
 *    已经弹过 UI 的不缺出口 —— 这也是把网络错误挡在外面的正面理由，不是「量太大」。
 * 4. **稀有** —— 会每次启动 / 每本作品都发生吗？（高频 → 不记，会淹没）
 * 5. **可行动** —— 里面是否有至少一样我们能改的东西？（超时 / 429 / 无网络 = 环境问题 = 不记）
 *
 * ⚠️ **`ui/` 层任何页面都不许调 [record]。** 破坏它的动机永远是「这个网络错误好烦，我想记下来」。
 * `ErrorLogGuardTest` 把这条和下面两条都变成了会红的测试：
 *
 * - [record] 的 `note` 只允许**固定字面量**或 `Throwable.message`，
 *   **不得拼接任何来自 `data/api/dto` 的字段** —— `note` 是自由文本通道，
 *   等于给「误记作品标题」开了扇后门。
 * - 落盘内容不含标题 / 简介 / aid。这是写入期的不变式，也是这条导出路径**不套 `WorkMode` 门禁**
 *   的理由：门禁防的是业务信息外泄，这份文件里根本没有。
 *   （但异常 message 里**可能**带 URL，而 `verify` 是短时效签名 —— 见 [redact]。）
 *
 * ## 抓不到什么
 *
 * `Thread.setDefaultUncaughtExceptionHandler` 只看得到 **JVM 层未捕获异常**。
 * native 崩溃（SIGSEGV）、LMK 杀进程、ANR、`killProcess` 全都抓不到；
 * `StackOverflowError` 抓得到但可能只写下半条（生成堆栈时自身再溢出）。
 * 这段话在日志页的空态里也要对用户说一遍 —— 否则「我的闪退这里怎么没有」无解。
 *
 * ## 崩溃路径上的纪律
 *
 * 崩的时候进程随时会死，所以：**同步写**（不走协程）、**不做大分配**
 * （设备信息在 [install] 时预拼好）、**整段 `runCatching(Throwable)`** ——
 * 日志系统自己绝不能把「崩一次」变成「崩在日志里」。
 */
object ErrorLog {

    private const val TAG = "ErrorLog"

    /**
     * 目录名。**只此一处**，别处一律引用它 —— 与 `PrivateStore.DIR_NAME` 同一条教训：
     * 两边各写一个字面量，就会出现「统计一个不存在的目录 → 显示 0 B 且不报错」。
     */
    internal const val DIR_NAME = "logs"

    /** 保留最近多少条。超出裁掉最旧的。 */
    private const val MAX_ENTRIES = 20

    /**
     * 单条上限（按字符近似字节）。一条 `StackOverflowError` 或嵌套异常的 `cause` 链
     * 能轻松上 MB，20 条就是几十 MB 躺在 `filesDir` 里且用户看不见。
     */
    private const val MAX_CHARS = 16_000

    /** 启动时最多补记几条历史退出 —— 首次装上时别把系统留的整摞倒进来。 */
    private const val MAX_PAST_EXITS = 3

    /** 向系统要多少条历史退出再过滤：`maxNum` 是**过滤前**的上限，要比 [MAX_PAST_EXITS] 宽。 */
    private const val EXIT_HISTORY_SCAN = 10

    /**
     * 值得补记的退出原因。
     *
     * ⚠️ `REASON_LOW_MEMORY`（被系统低内存杀掉）**不在列**：那是系统行为不是缺陷，
     * 而且内存紧张的机器上会反复发生 —— 正是判据第 4 条要挡掉的高频噪声。
     */
    private val EXIT_REASONS = setOf(
        ApplicationExitInfo.REASON_CRASH,
        ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR,
    )

    // ⚠️ `object` 的 `<clinit>` 里不许有 IO、不许有可能抛的东西 ——
    // 类初始化崩了会变成 `ExceptionInInitializerError`，那是最难查的一种。
    // 所以全部状态在这里只做零值初始化，真正的赋值在 `install()` 里。
    @Volatile
    private var root: File? = null

    @Volatile
    private var deviceInfo: String = ""

    @Volatile
    private var appInfo: String = ""

    private val installed = AtomicBoolean(false)

    /**
     * 装全局崩溃处理器。在 `App.onCreate` 的**第一行**调 —— 必须早于 `AppContainer` 构造，
     * 因为那次构造里就有 `runBlocking { settings.cacheLimitMb.first() }` 和裸的
     * `Room.databaseBuilder(...).build()`，都是真实的可崩点。
     *
     * ⚠️ **manifest 里 provider 的 `onCreate` 早于 `Application.onCreate`**
     * （`FileProvider` 就在那一档），那一段崩了抓不到。不值得为它改架构，但别以为
     * 「装在最前面了所以全覆盖」。
     */
    fun install(app: Application) {
        if (!installed.compareAndSet(false, true)) return

        val dir = File(app.filesDir, DIR_NAME)
        root = dir
        // 不变量在这里算一次。崩溃路径上就只剩「时间 + 线程 + 异常 + 堆栈」要拼。
        deviceInfo = runCatching { buildDeviceInfo() }.getOrDefault("")
        appInfo = runCatching { buildAppInfo(app) }.getOrDefault("")

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            write(ErrorLogKind.CRASH, thread.name, error, null)
            // ⚠️ **无条件交出去**。写成 `previous?.uncaughtException(...)` 而不给兜底的话，
            // 一旦 previous 为空，进程既不死也不弹框 —— 界面冻住、系统不回收，
            // 用户只能手动杀。Android 上它实际上非空，但这一支必须有。
            previous?.uncaughtException(thread, error) ?: run {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }

        // 补记**上一个进程**的异常退出：native 崩溃与 ANR 发生的那一刻，
        // 我们自己的代码根本没被调用，只能靠系统留的退出记录事后补。
        recordPastExits(app)

        // 无条件裁一次：若上次是「崩在崩溃处理器里」，那条裁剪根本没跑到，会持续堆积。
        prune()
    }

    /**
     * 记一条**严重错误**（非崩溃）。判据见类注释的五问，全「是」才调。
     *
     * ⚠️ **每个故障事件最多调一次**，不要在循环 / 每次重试里调 —— 它同步写盘，
     * 会把调用线程拖死。之所以同步：严重错误常发生在「马上要死」的时刻，
     * 投到 `appScope` 上的任务可能永远不执行；而调用点一共就四处。
     */
    fun record(tag: String, error: Throwable, note: String? = null) {
        Log.w(TAG, "$tag: ${error.message}", error)
        write(ErrorLogKind.ERROR, tag, error, note)
    }

    /** 全部记录，新 → 旧。目录不存在或没装过就是空表。 */
    fun list(): List<ErrorLogEntry> = entriesOf(root?.list()?.toList().orEmpty())

    fun count(): Int = root?.list()?.count { parseEntryName(it) != null } ?: 0

    /**
     * 当前设备的 DEVICE / APP INFO 两块。在 [install] 时算好，这里直接给 ——
     * 所以它反映的是**这次启动**的环境，与具体某条记录无关（每条记录里也各带一份）。
     */
    fun deviceReport(): String = deviceInfo + appInfo

    /** 读一条的正文。读取失败给空串，不抛。 */
    fun read(entry: ErrorLogEntry): String {
        val dir = root ?: return ""
        return runCatching { File(dir, entry.name).readText() }.getOrDefault("")
    }

    fun delete(entry: ErrorLogEntry) {
        val dir = root ?: return
        runCatching { File(dir, entry.name).delete() }
            .onFailure { Log.w(TAG, "删除失败：${it.message}") }
    }

    fun clear() {
        runCatching { root?.listFiles()?.forEach { it.delete() } }
            .onFailure { Log.w(TAG, "清空失败：${it.message}") }
    }

    // ---- 写盘 ----

    private fun write(kind: ErrorLogKind, threadName: String, error: Throwable, note: String?) {
        val at = System.currentTimeMillis()
        persist(kind, at, buildText(kind, at, threadName, error, note))
    }

    /** 落盘的唯一实现点。 */
    private fun persist(kind: ErrorLogKind, at: Long, text: String) {
        // 没装过就静默降级：能拿到 root 才有得写，不给调用方添麻烦
        val dir = root ?: return
        runCatching {
            if (!dir.isDirectory && !dir.mkdirs()) {
                Log.w(TAG, "建目录失败：$dir")
                return@runCatching
            }
            // 带 pid：同毫秒碰撞的概率极低，但代价为零，且万一将来给某个组件单开进程也不会撞
            val name = "${prefixOf(kind)}${at}_${Process.myPid()}$SUFFIX"

            // ⚠️ 先写 `.part` 再改名（同 `PrivateStore.FileSink`）：`list()` 只认 `.txt`，
            // 于是 UI 正在读的时候不会读到半截文件。
            val part = File(dir, "$name$SUFFIX_PART")
            val body = if (text.length > MAX_CHARS) text.take(MAX_CHARS) + "\n<truncated>\n" else text
            part.writeText(body)
            if (!part.renameTo(File(dir, name))) part.delete()

            prune()
        }.onFailure { Log.w(TAG, "写入失败：${it.message}") }
    }

    /** 裁掉超出上限的那些。`prunePlan` 是纯函数（见 `ErrorLogTest`）。 */
    private fun prune() {
        val dir = root ?: return
        val doomed = prunePlan(dir.list()?.toList().orEmpty(), MAX_ENTRIES)
        doomed.forEach { runCatching { File(dir, it).delete() } }
    }

    /**
     * 补记**上一个进程**的异常退出。
     *
     * 全局 handler 只看得到 JVM 层未捕获异常 —— native 崩溃与 ANR 发生的那一刻，
     * 我们自己的代码根本没被调用，什么都写不下来。`ApplicationExitInfo` 是唯一能
     * 事后拿到它们的手段（API 30+），所以放在启动时补一次。
     *
     * ⚠️ 两个边界：它是**事后**的（trace 是系统留的，native 那份是 tombstone，
     * 格式与 Java 堆栈不同）；**同一条只补一次** —— 靠 `at` 去重，
     * 否则每次冷启动都会把同一批历史重写一遍。
     */
    private fun recordPastExits(app: Application) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val manager = app.getSystemService(ActivityManager::class.java) ?: return@runCatching
            // 多要几条再过滤：`maxNum` 是**过滤前**的上限，而我们要的三种 reason
            // 未必排在最近那几条里。
            val infos = manager.getHistoricalProcessExitReasons(null, 0, EXIT_HISTORY_SCAN)
                ?: return@runCatching
            val known = list().mapTo(HashSet()) { it.at }
            infos.filter { it.reason in EXIT_REASONS && it.timestamp !in known }
                .take(MAX_PAST_EXITS)
                .forEach { writePastExit(it) }
        }.onFailure { Log.w(TAG, "补记历史退出失败：${it.message}") }
    }

    private fun writePastExit(info: ApplicationExitInfo) {
        val reason = when (info.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native 崩溃"
            ApplicationExitInfo.REASON_ANR -> "ANR"
            else -> "崩溃"
        }
        // ⚠️ 这条路**拿不到 `Throwable`** —— 系统只留了一份 trace（Java 崩溃是堆栈、
        // native 是 tombstone）。所以 `exception:` 那一行不能填一个 JDK 异常名，
        // 那会让读的人以为真发生过那个异常；如实写「系统记录」。
        val trace = runCatching {
            info.traceInputStream?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        persist(
            ErrorLogKind.CRASH,
            info.timestamp,
            buildText(
                kind = ErrorLogKind.CRASH,
                at = info.timestamp,
                // 崩溃发生在哪个线程，系统不告诉我们 —— 把类型写在这一格补上
                threadName = reason,
                error = IllegalStateException(reason),
                note = info.description,
                stackOverride = trace?.takeIf { it.isNotBlank() },
                exceptionName = "系统记录（无 Throwable）",
            ),
        )
    }

    private fun buildText(
        kind: ErrorLogKind,
        at: Long,
        threadName: String,
        error: Throwable,
        note: String?,
        stackOverride: String? = null,
        exceptionName: String? = null,
    ): String {
        // ⚠️ 用 Kotlin 的 `stackTraceToString()` 而不是 `Log.getStackTraceString()`：
        // 前者是纯 JVM 的，单测里能拿到真值（`isReturnDefaultValues = true` 会把
        // `android.util.Log` 变成空实现，那边会静默返回 null）。
        val stack = stackOverride ?: runCatching { error.stackTraceToString() }
            .getOrElse { "<生成堆栈时再次抛出：${it.javaClass.name}>" }
        return formatText(
            kind = kind,
            at = at,
            threadName = threadName,
            error = error,
            note = note,
            deviceInfo = deviceInfo,
            appInfo = appInfo,
            stack = stack,
            exceptionName = exceptionName,
        )
    }

    // ---- 设备信息 ----

    private fun buildDeviceInfo(): String = buildString {
        appendLine("------- DEVICE INFO -------")
        appendLine("id: ${Build.ID}")
        appendLine("board: ${Build.BOARD}")
        appendLine("bootloader: ${Build.BOOTLOADER}")
        appendLine("brand: ${Build.BRAND}")
        appendLine("device: ${Build.DEVICE}")
        appendLine("display: ${Build.DISPLAY}")
        appendLine("fingerprint: ${Build.FINGERPRINT}")
        appendLine("hardware: ${Build.HARDWARE}")
        appendLine("host: ${Build.HOST}")
        appendLine("manufacturer: ${Build.MANUFACTURER}")
        appendLine("model: ${Build.MODEL}")
        appendLine("product: ${Build.PRODUCT}")
        appendLine("supportedAbis: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("tags: ${Build.TAGS}")
        appendLine("type: ${Build.TYPE}")
        appendLine("versionCodename: ${Build.VERSION.CODENAME}")
        appendLine("versionIncremental: ${Build.VERSION.INCREMENTAL}")
        appendLine("versionPreviewSdk: ${Build.VERSION.PREVIEW_SDK_INT}")
        appendLine("versionRelease: ${Build.VERSION.RELEASE}")
        appendLine("versionSdk: ${Build.VERSION.SDK_INT}")
        appendLine("versionSecurityPatch: ${Build.VERSION.SECURITY_PATCH}")
    }

    /**
     * 全是 `Build.*` 的静态常量和一次 `PackageManager` 查询：没有 IO、不要权限、
     * **不含任何用户标识**（无 IMEI / 序列号 / 账号），所以可以安全地发给别人看。
     */
    private fun buildAppInfo(app: Application): String {
        // ⚠️ 不能用 `BuildConfig.DEBUG`：AGP 8 默认不开 `buildFeatures.buildConfig`，会编译失败
        val debug = (app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val info = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull()
        val builtAt = runCatching { File(app.applicationInfo.sourceDir).lastModified() }.getOrDefault(0L)
        return buildString {
            appendLine("------- APP INFO -------")
            appendLine("environment: ${if (debug) "Debug" else "Release"}")
            appendLine("abi: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}")
            appendLine("version: ${info?.versionName ?: "?"}")
            // `PackageInfo.versionCode` 在 API 28 起废弃，而 minSdk 是 26
            appendLine("versionCode: ${info?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0L}")
            appendLine("packageName: ${app.packageName}")
            appendLine("apkBuiltAt: $builtAt")
        }
    }
}

// ---- 纯函数（`ErrorLogTest` 覆盖）----

/**
 * 从文件名认出一条记录。不是我们的文件就返回 null —— 目录里可能有用户的杂物、
 * 或写入中断留下的 `.part`（它不以 `.txt` 结尾，天然被排除）。
 */
internal fun parseEntryName(name: String): ErrorLogEntry? {
    if (!name.endsWith(SUFFIX)) return null
    val kind = when {
        name.startsWith(PREFIX_CRASH) -> ErrorLogKind.CRASH
        name.startsWith(PREFIX_ERROR) -> ErrorLogKind.ERROR
        else -> return null
    }
    // `crash_<epoch>_<pid>.txt` —— pid 之后的内容一律不算
    val stamp = name.removeSuffix(SUFFIX).substringAfter('_').substringBefore('_')
    val at = stamp.toLongOrNull() ?: return null
    return ErrorLogEntry(name, at, kind)
}

/** 从一批文件名认出全部记录，**新 → 旧**。 */
internal fun entriesOf(names: List<String>): List<ErrorLogEntry> =
    names.mapNotNull { parseEntryName(it) }.sortedByDescending { it.at }

/** 该删掉哪些文件：按时间戳倒序保留 [keep] 个，返回多出来的那些。 */
internal fun prunePlan(names: List<String>, keep: Int): List<String> =
    entriesOf(names).drop(keep).map { it.name }

/**
 * 把短时效签名打码。
 *
 * `verify` 是站点的时效签名（6 小时轮换），性质上接近凭据；其余部分 ——
 * 域名、路径 —— 对排障有用，原样保留，不做整条 URL 的剥离。
 */
internal fun redact(text: String): String = text.replace(Regex("""(verify=)[^&\s"']+"""), "${'$'}1***")

/**
 * 拼一条记录。**纯函数**，堆栈由调用方给（见 `buildText` 里那条说明）。
 *
 * [exceptionName] 只在拿不到 `Throwable` 时覆盖 —— 见 `writePastExit`：
 * 填一个 JDK 异常名会让读的人以为真发生过那个异常。
 */
internal fun formatText(
    kind: ErrorLogKind,
    at: Long,
    threadName: String,
    error: Throwable,
    note: String?,
    deviceInfo: String,
    appInfo: String,
    stack: String,
    exceptionName: String? = null,
): String = buildString {
    val label = if (kind == ErrorLogKind.CRASH) "CRASH" else "ERROR"
    appendLine("------- $label -------")
    // 裸毫秒：`data/` 够不着 `ui/common/DateFormat.kt`（两侧零 import），
    // 而 data 层禁用 Java 那套旧日期格式化（不给 Locale 会输出佛历 / 民国纪年）。
    // 人类可读的时间由 UI 层渲染一次 —— 见 `ErrorLogScreen` 的 `displayText`。
    appendLine("time: $at")
    appendLine("thread: $threadName")
    appendLine(deviceInfo.trimEnd())
    appendLine(appInfo.trimEnd())
    appendLine("------- EXCEPTION -------")
    appendLine("exception: ${exceptionName ?: error.javaClass.name}")
    appendLine("message: ${redact(error.message.orEmpty())}")
    if (!note.isNullOrBlank()) appendLine("note: ${redact(note)}")
    appendLine("------- STACK -------")
    append(stack)
}

private fun prefixOf(kind: ErrorLogKind): String =
    if (kind == ErrorLogKind.CRASH) PREFIX_CRASH else PREFIX_ERROR

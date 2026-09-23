package com.nekotoon.app.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

/**
 * 下载下来的那个文件的体检结论。
 *
 * 分开而不是一个 `Boolean`：**失败原因决定用户能做什么**。
 * 「本机是调试包所以签名对不上」和「文件下坏了」在界面上给同一句话，
 * 用户只能来问开发者（这个坑已经踩过一次）。
 */
enum class ApkCheck {
    OK,

    /** 不是安装包 / 读不出签名。多半是下载被截断。 */
    UNREADABLE,

    /** 包名对不上 —— 下到别的应用去了。 */
    WRONG_PACKAGE,

    /** 签名对不上。⚠️ 最常见的成因是**本机装的是调试包**，而发布包是正式签名。 */
    WRONG_SIGNER,
}

/**
 * 应用内下载完的 APK：**先验明正身，再交给系统安装器**。
 *
 * ## 为什么必须校验签名
 *
 * 这是一条 OTA 路径 —— 装上去的东西会拿到本 App 的全部权限。HTTPS 只保证了
 * 「从 github.com 拿到的东西没被改过」，它**不保证那个文件就是我们的 APK**
 * （仓库被换、release 被改、用户设备上装了自定义根证书都能绕过）。
 * 签名比对是这条链上唯一能把「不是我们签的包」挡在外面的东西，省掉它等于
 * 把一个提权入口开着。
 *
 * 比对两件事：**包名**一致，且**签名者集合**与当前已安装的 App 完全一致。
 * 任何一条不符就删掉文件并报错，绝不把选择权交给用户。
 */
object ApkInstaller {

    /** 下载下来的 APK 存在这里。⚠️ 必须与 `res/xml/file_paths.xml` 里暴露的目录一致。 */
    const val DIR_NAME = "update"

    /**
     * 校验 [file] 是不是「我们自己」的一个安装包。
     *
     * 读不出来（截断、根本不是 APK、没有签名块）也判失败 —— 「证明不了是我们」
     * 与「确定不是我们」在这条路径上要同样处理。
     */
    fun verify(context: Context, file: File): ApkCheck {
        val flags = archiveFlags()
        val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: return ApkCheck.UNREADABLE
        if (archive.packageName != context.packageName) return ApkCheck.WRONG_PACKAGE

        val ours = signerDigests(context.packageManager.getPackageInfo(context.packageName, flags))
        val theirs = signerDigests(archive)
        if (ours.isEmpty() || theirs.isEmpty()) return ApkCheck.UNREADABLE
        return if (ours == theirs) ApkCheck.OK else ApkCheck.WRONG_SIGNER
    }

    /**
     * [ApkCheck] → 一句能给用户看的话。`OK` 返回 `null`（没有话要说）。
     *
     * ⚠️ 签名不符那一档要**分开说**：本机是调试包时，用户手里根本没有能通过校验的包，
     * 再让他「重试一次」是白费功夫。这句话得直接点破。
     */
    fun failureMessage(context: Context, check: ApkCheck): String? = when (check) {
        ApkCheck.OK -> null
        ApkCheck.UNREADABLE -> "下载到的文件不是一个完整的安装包，已丢弃"
        ApkCheck.WRONG_PACKAGE -> "下载到的不是 NekoToon 的安装包，已丢弃"
        ApkCheck.WRONG_SIGNER -> if (isDebuggable(context)) {
            "本机装的是调试包，与发布包的签名不同 —— 应用内更新只在正式签名版上可用"
        } else {
            "安装包签名与本机不一致，已丢弃"
        }
    }

    private fun isDebuggable(context: Context): Boolean =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** 系统允许本 App 请求安装未知应用了吗。API 26 起才需要授权。 */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** 去系统设置里给本 App 开「安装未知应用」。 */
    fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /**
     * 拉起系统安装器的 Intent。抽出来是给通知栏那枚 `PendingIntent` 共用的 ——
     * 由系统代发，不走「后台启动 Activity」的限制（见 `UpdateDownloader` 的说明）。
     *
     * 走 `FileProvider` 的 `content://` 而不是 `file://` —— 后者从 Android 7 起会
     * 直接抛 `FileUriExposedException`。读权限要在 Intent 上显式授予，
     * 安装器是另一个进程。
     */
    fun installIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** ⚠️ 只能在前台调 —— 后台 `startActivity` 会被系统静默挡掉。 */
    fun install(context: Context, file: File) {
        context.startActivity(installIntent(context, file))
    }

    /** [file] 下载完到安装之间那块临时文件。装完 / 出错都该删。 */
    fun stagingFile(context: Context, name: String): File {
        val dir = File(context.cacheDir, DIR_NAME).apply { mkdirs() }
        // ⚠️ 文件名来自 GitHub 的 asset name，不可信：掐掉路径分隔符，防目录穿越
        val safe = name.substringAfterLast('/').substringAfterLast('\\').ifBlank { "nekotoon.apk" }
        return File(dir, safe)
    }

    private fun archiveFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    /**
     * 取一个包全部签名者的 SHA-256。
     *
     * API 28 起走 `signingInfo`，之前只有被废弃的 `signatures` —— minSdk 26，
     * 两条都得留着。
     */
    private fun signerDigests(info: android.content.pm.PackageInfo): Set<String> {
        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return emptySet()

        val digest = MessageDigest.getInstance("SHA-256")
        return signers.mapTo(HashSet()) { signature ->
            digest.digest(signature.toByteArray()).joinToString("") { b -> "%02x".format(b) }
        }
    }
}

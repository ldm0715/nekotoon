package com.nekotoon.app.data.repo

import com.nekotoon.app.data.backup.BACKUP_FORMAT
import com.nekotoon.app.data.backup.LEGACY_VERSION
import com.nekotoon.app.data.backup.BackupDay
import com.nekotoon.app.data.backup.BackupFile
import com.nekotoon.app.data.backup.BackupParse
import com.nekotoon.app.data.backup.BackupPart
import com.nekotoon.app.data.backup.backupFileName
import com.nekotoon.app.data.backup.decodeBackup
import com.nekotoon.app.data.backup.encodeBackup
import com.nekotoon.app.data.backup.only
import com.nekotoon.app.data.net.Fetched
import com.nekotoon.app.data.net.WebdavClient
import com.nekotoon.app.data.net.WebdavException
import com.nekotoon.app.data.net.isMoveUnsupported
import com.nekotoon.app.data.net.writeNotVerifiedMessage
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.serialization.json.Json

internal class BackupRemote(private val root: WebdavClient, private val json: Json) {
    private class ExistingBackup(val bytes: ByteArray, val file: BackupFile)

    private fun decode(fetched: Fetched): BackupFile = when (val parsed = decodeBackup(fetched.text(), json)) {
        is BackupParse.Ok -> parsed.file
        is BackupParse.Bad -> throw WebdavException(parsed.reason)
    }

    /** 仅文件不存在时允许回退到旧版。损坏、权限和网络错误单独报告。 */
    private suspend fun readPart(client: WebdavClient, part: BackupPart): ExistingBackup? {
        val fetched = try {
            client.get(part.filename)
        } catch (e: WebdavException) {
            if (e.status == 404) return null
            throw e
        }
        val file = decode(fetched)
        if (file.format != part.format || file.version != part.version) {
            throw WebdavException("${part.filename} 的备份类型或版本不符")
        }
        return ExistingBackup(fetched.bytes, file)
    }

    suspend fun existing(date: LocalDate, part: BackupPart): BackupFile? =
        readPart(root.forDate(date), part)?.file

    suspend fun readDay(day: BackupDay, parts: Set<BackupPart>, legacyOnly: Boolean): RestoreFiles {
        val files = linkedMapOf<BackupPart, BackupFile>()
        val errors = linkedMapOf<BackupPart, String>()
        val legacy = linkedSetOf<BackupPart>()
        val missing = linkedSetOf<BackupPart>()
        for (part in parts) {
            catching {
                if (day.hasFolder && !legacyOnly) existing(day.date, part) else null
            }.fold(
                onSuccess = { if (it == null) missing += part else files[part] = it },
                onFailure = { errors[part] = it.description() },
            )
        }
        if (missing.isNotEmpty() && day.hasLegacy) {
            catching {
                val file = decode(root.get(backupFileName(day.date)))
                if (file.format != BACKUP_FORMAT || file.version != LEGACY_VERSION) {
                    throw WebdavException("旧版文件格式不符")
                }
                file
            }.fold(
                onSuccess = { file ->
                    for (part in missing) {
                        if (part == BackupPart.TAGS && file.tags.isEmpty() && file.tagGroups.isEmpty()) continue
                        if (part == BackupPart.FAVORITES && file.favorites.isEmpty() && file.groups.isEmpty()) continue
                        files[part] = file.only(part)
                        legacy += part
                    }
                },
                onFailure = { error -> missing.forEach { errors[it] = "旧版备份读取失败，${error.description()}" } },
            )
        }
        return RestoreFiles(files, legacy, errors)
    }

    /** 重新检查待覆盖文件，再通过临时文件发布并回读校验。 */
    suspend fun publish(date: LocalDate, part: BackupPart, file: BackupFile, expected: BackupFile?) {
        require(file == file.only(part))
        val client = root.forDate(date)
        val payload = encodeBackup(file, json).toByteArray(Charsets.UTF_8)
        val digest = sha256(payload)

        val name = part.filename
        val temporary = "$name.tmp"

        val remote = readPart(client, part)
        if (remote?.file != expected) {
            throw WebdavException("云端内容已变化，请重新检查后再备份")
        }
        val previous = remote?.bytes

        client.put(temporary, payload)
        verify(client.get(temporary), digest, file)

        val moved = runCatching { client.move(temporary, name) }
        val moveError = moved.exceptionOrNull()
        if (moveError != null && isMoveUnsupported((moveError as? WebdavException)?.status)) {
            publishByOverwrite(client, name, payload, digest, file, previous)
        } else {
            moveError?.let { throw it }
            verify(client.get(name), digest, file)
        }
    }

    /**
     * 服务器不支持 `MOVE` 时的回落：直接覆盖正式名，**失败就把原来那份写回去**。
     *
     * 这条路径残留一个窗口：PUT 返 2xx 但内容坏、**而且**回滚也失败。那一条显式报出来，
     * 不藏 —— 用户唯一该做的事就是立刻重新备份一次。
     */
    private suspend fun publishByOverwrite(
        client: WebdavClient,
        name: String,
        payload: ByteArray,
        digest: ByteArray,
        file: BackupFile,
        previous: ByteArray?,
    ) {
        client.put(name, payload)
        val problem = runCatching { verify(client.get(name), digest, file) }.exceptionOrNull()
        if (problem == null) return

        if (previous == null) throw problem

        val rolledBack = runCatching {
            client.put(name, previous)
            val fetched = client.get(name)
            val decoded = decodeBackup(fetched.text(), json)
            if (!fetched.bytes.contentEquals(previous) || decoded !is BackupParse.Ok) {
                throw WebdavException("回滚之后读回来的内容对不上")
            }
        }.isSuccess

        throw WebdavException(
            if (rolledBack) {
                "写入没有被服务器保存，已把服务器上原来那份恢复回去"
            } else {
                "写入没有被服务器保存，而且没能把原来那份恢复回去 —— " +
                    "服务器上现在那一份是坏的，请立刻重新备份一次"
            },
        )
    }

    /**
     * 回读校验的三道门，全过才算写入成功。
     *
     * ⚠️ 比的是 **SHA-256 而不是字节数**。OkHttp 默认发 `Accept-Encoding: gzip` 并对
     * gzip / deflate 透明解压，所以拿到的本来就是原文；但服务器用了别的编码、
     * 或者中间有反向代理动手脚时，长度对不上的原因会很难查 —— 哈希一次就对不上，
     * 而且 [writeNotVerifiedMessage] 会把 `Content-Encoding` 一并说出来。
     */
    private fun verify(fetched: Fetched, digest: ByteArray, expected: BackupFile) {
        if (!sha256(fetched.bytes).contentEquals(digest)) {
            throw WebdavException(writeNotVerifiedMessage(fetched.contentEncoding))
        }
        val decoded = decodeBackup(fetched.text(), json)
        val parsed = when (decoded) {
            is BackupParse.Ok -> decoded.file
            is BackupParse.Bad -> throw WebdavException(decoded.reason)
        }
        if (parsed.favorites.size != expected.favorites.size ||
            parsed.groups.size != expected.groups.size ||
            parsed.tags.size != expected.tags.size ||
            parsed.tagGroups.size != expected.tagGroups.size
        ) {
            throw WebdavException(writeNotVerifiedMessage(fetched.contentEncoding))
        }
    }
}

private fun Fetched.text(): String = bytes.toString(Charsets.UTF_8)

private fun sha256(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)

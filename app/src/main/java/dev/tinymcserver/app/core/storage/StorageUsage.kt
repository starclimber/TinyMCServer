package dev.tinymcserver.app.core.storage

import android.content.Context
import android.os.StatFs
import dev.tinymcserver.app.core.backup.BackupManager
import dev.tinymcserver.app.core.datapack.Datapacks
import java.io.File
import java.util.Locale

/**
 * 实例存储用量分析。
 *
 * 只统计实例自己的目录，与其它实例互不影响。分类刻意贴近「系统设置 - 存储」的读法：
 * 世界、数据包、插件、备份、日志、服务端与其他。其中备份与日志是可以就地清理的部分。
 */
object StorageUsage {

    const val WORLD = "world"
    const val DATAPACK = "datapack"
    const val PLUGIN = "plugin"
    const val BACKUP = "backup"
    const val LOG = "log"
    const val OTHER = "other"

    data class Bucket(
        val key: String,
        val bytes: Long,
        val files: Int,
        val cleanable: Boolean = false,
    )

    data class Report(
        val total: Long,
        val buckets: List<Bucket>,
        val backups: List<File>,
        val logs: List<File>,
        val levelName: String,
        val deviceFree: Long,
        val deviceTotal: Long,
    )

    /** 扫描一个实例目录。调用方应放在 IO 线程。 */
    fun scan(ctx: Context, instanceId: String): Report {
        val dir = Paths.instanceDir(ctx, instanceId)
        val level = Datapacks.levelName(ctx, instanceId)

        var worldBytes = 0L
        var worldFiles = 0
        var dpBytes = 0L
        var dpFiles = 0
        var pluginBytes = 0L
        var pluginFiles = 0
        var backupBytes = 0L
        var backupFiles = 0
        var logBytes = 0L
        var logFiles = 0
        var otherBytes = 0L
        var otherFiles = 0

        dir.listFiles()?.forEach { f ->
            when {
                f.name == "backups" -> {
                    sizeOf(f).let { backupBytes += it.first; backupFiles += it.second }
                }
                f.name == "plugins" -> {
                    sizeOf(f).let { pluginBytes += it.first; pluginFiles += it.second }
                }
                f.name == "logs" -> {
                    sizeOf(f).let { logBytes += it.first; logFiles += it.second }
                }
                isWorldDir(f.name, level) -> {
                    // 世界里的 datapacks 单独列一类，方便看清数据包到底吃了多少
                    val dp = File(f, "datapacks")
                    val (dBytes, dFiles) = if (dp.isDirectory) sizeOf(dp) else 0L to 0
                    val (allBytes, allFiles) = sizeOf(f)
                    dpBytes += dBytes
                    dpFiles += dFiles
                    worldBytes += (allBytes - dBytes).coerceAtLeast(0L)
                    worldFiles += (allFiles - dFiles).coerceAtLeast(0)
                }
                else -> {
                    sizeOf(f).let { otherBytes += it.first; otherFiles += it.second }
                }
            }
        }

        val backups = BackupManager.list(ctx, instanceId)
        val logsDir = File(dir, "logs")
        val logs = logsDir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()

        val stat = runCatching { StatFs(ctx.filesDir.absolutePath) }.getOrNull()

        val buckets = listOf(
            Bucket(WORLD, worldBytes, worldFiles),
            Bucket(DATAPACK, dpBytes, dpFiles),
            Bucket(PLUGIN, pluginBytes, pluginFiles),
            Bucket(BACKUP, backupBytes, backupFiles, cleanable = true),
            Bucket(LOG, logBytes, logFiles, cleanable = true),
            Bucket(OTHER, otherBytes, otherFiles),
        )

        return Report(
            total = buckets.sumOf { it.bytes },
            buckets = buckets,
            backups = backups,
            logs = logs,
            levelName = level,
            deviceFree = stat?.availableBytes ?: 0L,
            deviceTotal = stat?.totalBytes ?: 0L,
        )
    }

    fun logsDir(ctx: Context, instanceId: String): File =
        File(Paths.instanceDir(ctx, instanceId), "logs")

    /** 删除指定备份，返回（成功个数, 释放字节）。 */
    fun deleteFiles(files: List<File>): Pair<Int, Long> {
        var count = 0
        var bytes = 0L
        files.forEach { f ->
            val size = if (f.isFile) f.length() else sizeOf(f).first
            if (runCatching { f.deleteRecursively() }.getOrDefault(false)) {
                count++
                bytes += size
            }
        }
        return count to bytes
    }

    /** 清空日志目录，返回（删除个数, 释放字节）。 */
    fun clearLogs(dir: File): Pair<Int, Long> {
        val files = dir.listFiles()?.toList() ?: return 0 to 0L
        return deleteFiles(files)
    }

    private fun isWorldDir(name: String, level: String): Boolean =
        name == level ||
            name.startsWith("${level}_") ||
            name == "world" ||
            name == "world_nether" ||
            name == "world_the_end" ||
            name == "world_end"

    private fun sizeOf(f: File): Pair<Long, Int> {
        if (f.isFile) return f.length() to 1
        var bytes = 0L
        var files = 0
        runCatching {
            f.walkTopDown().forEach { child ->
                if (child.isFile) {
                    bytes += child.length()
                    files++
                }
            }
        }
        return bytes to files
    }

    /** 人类可读的容量，例如 1.24 GB / 386 MB。 */
    fun formatBytes(bytes: Long): String {
        val kb = 1024.0
        val mb = kb * 1024
        val gb = mb * 1024
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}

package dev.tinymcserver.app.core.server

import android.content.Context
import dev.tinymcserver.app.core.model.ServerInstance
import dev.tinymcserver.app.core.net.Http
import dev.tinymcserver.app.core.storage.Paths
import dev.tinymcserver.app.core.storage.Settings
import dev.tinymcserver.app.core.util.HashUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import dev.tinymcserver.app.core.i18n.t

/** 服务端 jar 下载 */
object ServerInstaller {

    suspend fun install(
        ctx: Context,
        instance: ServerInstance,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float, String) -> Unit = { _, _ -> },
    ): File = withContext(Dispatchers.IO) {
        Settings.attach(ctx)
        val dir = Paths.instanceDir(ctx, instance.id)
        val jar = File(dir, instance.jarFile)
        onProgress(0f, t("解析下载地址…"))
        val info = ServerProvider.serverDownload(instance.config.type, instance.config.mcVersion)
        val url = withMirror(info.url)
        onProgress(0.02f, t("下载 %s %s", instance.config.type.display, instance.config.mcVersion))
        Http.download(url, jar, isCancelled, expectedSize = info.size) { read, total ->
            val p = if (total > 0) read.toFloat() / total else 0f
            val totalTxt = if (total > 0) "${total / 1048576}MB" else "?"
            onProgress(p.coerceAtMost(0.95f), t("下载中 %sMB / %s", read / 1048576, totalTxt))
        }

        // 与上游公布的摘要比对；不一致就删掉，避免把损坏/被篡改的 jar 当成可用资源
        if (info.checksum.isNotBlank() && info.algorithm.isNotBlank()) {
            onProgress(0.97f, t("校验文件完整性（%s）…", info.algorithm))
            val ok = HashUtil.verify(jar, info.checksum, info.algorithm)
            if (ok == false) {
                runCatching { jar.delete() }
                throw RuntimeException(
                    t("服务端文件校验失败（%s 不匹配），已删除，请重试", info.algorithm)
                )
            }
        }

        onProgress(1f, t("完成"))
        jar
    }

    /**
     * 需要时给出实际下载地址：
     *  1. GitHub 上的文件（Gale 的 jar 就在 GitHub Releases）先套「GitHub 代理」，
     *     因为国内直连经常很慢甚至失败；
     *  2. 若还配置了通用镜像前缀，再整体加在最前面（留空则用官方源）。
     */
    private fun withMirror(url: String): String {
        val proxied = if (url.contains("github.com") && Settings.ghProxy.isNotBlank()) {
            Settings.ghProxy.trimEnd('/') + "/" + url
        } else {
            url
        }
        val m = Settings.mirrorBase.trimEnd('/')
        return if (m.isBlank()) proxied else "$m/$proxied"
    }
}

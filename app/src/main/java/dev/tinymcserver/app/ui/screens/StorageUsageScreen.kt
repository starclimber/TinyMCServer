package dev.tinymcserver.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import dev.tinymcserver.app.core.i18n.t
import dev.tinymcserver.app.core.storage.StorageUsage
import dev.tinymcserver.app.ui.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val WorldColor = Color(0xFF4C8DFF)
private val DatapackColor = Color(0xFF9B6BFF)
private val PluginColor = Color(0xFFFF9F45)
private val BackupColor = Color(0xFF7CB342)
private val LogColor = Color(0xFFF2C94C)
private val OtherColor = Color(0xFF7C8794)

private fun bucketColor(key: String): Color = when (key) {
    StorageUsage.WORLD -> WorldColor
    StorageUsage.DATAPACK -> DatapackColor
    StorageUsage.PLUGIN -> PluginColor
    StorageUsage.BACKUP -> BackupColor
    StorageUsage.LOG -> LogColor
    else -> OtherColor
}

@Composable
private fun bucketLabel(key: String): String = when (key) {
    StorageUsage.WORLD -> t("世界")
    StorageUsage.DATAPACK -> t("数据包")
    StorageUsage.PLUGIN -> t("插件")
    StorageUsage.BACKUP -> t("备份")
    StorageUsage.LOG -> t("日志")
    else -> t("服务端与其他")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageUsageScreen(vm: AppViewModel, nav: NavController, id: String) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val inst = vm.instances.collectAsState().value.firstOrNull { it.id == id }
    if (inst == null) {
        Text(t("实例不存在"), Modifier.padding(16.dp))
        return
    }

    var report by remember { mutableStateOf<StorageUsage.Report?>(null) }
    var scanning by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var confirmLogs by remember { mutableStateOf(false) }
    var confirmPrune by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        scanning = true
        val r = withContext(Dispatchers.IO) {
            runCatching { StorageUsage.scan(ctx, id) }.getOrNull()
        }
        report = r
        val keep = selected
        if (keep == null || r?.buckets?.any { it.key == keep && it.bytes > 0 } != true) {
            selected = r?.buckets?.maxByOrNull { it.bytes }?.key
        }
        scanning = false
    }

    fun deleteBackups(files: List<File>) {
        if (files.isEmpty()) return
        scope.launch {
            val (n, freed) = withContext(Dispatchers.IO) { StorageUsage.deleteFiles(files) }
            if (n > 0) {
                vm.toast(t("已删除 %s 个备份，释放 %s", n, StorageUsage.formatBytes(freed)))
                reload++
            } else {
                vm.toast(t("删除失败"))
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("存储用量")) },
                navigationIcon = {
                    IconButton(onClick = { if (nav.previousBackStackEntry != null) nav.popBackStack() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = t("返回"))
                    }
                },
            )
        },
    ) { pad ->
        val r = report
        Box(Modifier.fillMaxSize().padding(pad)) {
            when {
                r == null && scanning -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(t("正在统计占用…"), style = MaterialTheme.typography.bodySmall)
                }

                r == null -> Text(t("统计失败，请重试"), Modifier.padding(16.dp))

                else -> {
                    val sel = r.buckets.firstOrNull { it.key == selected }
                        ?: r.buckets.maxByOrNull { it.bytes }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(
                                        t("实例共占用"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        StorageUsage.formatBytes(r.total),
                                        style = MaterialTheme.typography.displaySmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (r.deviceTotal > 0) {
                                        Text(
                                            t("设备剩余 %s / 共 %s",
                                                StorageUsage.formatBytes(r.deviceFree),
                                                StorageUsage.formatBytes(r.deviceTotal)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.height(14.dp))
                                    if (sel != null && sel.bytes > 0) {
                                        val pct = String.format(Locale.US, "%.1f%%", sel.bytes * 100.0 / r.total.coerceAtLeast(1))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                Modifier.size(10.dp).clip(CircleShape)
                                                    .background(bucketColor(sel.key))
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "${bucketLabel(sel.key)} · ${StorageUsage.formatBytes(sel.bytes)}",
                                                style = MaterialTheme.typography.labelLarge,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                t("占 %s", pct),
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    } else {
                                        Text(
                                            t("点击色块查看各类占用"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    // 与系统存储页一致：左边彩色是已占用，右边灰色是未使用。
                                    // 实例相对整机通常很小，给彩色区一个下限，否则色块会缩成一条短线。
                                    val usedFraction = if (r.deviceTotal > 0) {
                                        (r.total.toDouble() / r.deviceTotal).toFloat().coerceIn(0.25f, 0.85f)
                                    } else 1f
                                    // 未使用段用实心灰块，和卡片底色拉开对比，而不是透出背景
                                    val idleColor = if (isSystemInDarkTheme())
                                        Color(0xFF3F4A55) else Color(0xFFE2E6EA)
                                    Row(
                                        Modifier.fillMaxWidth().height(14.dp)
                                            .border(
                                                0.5.dp,
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                                                RoundedCornerShape(7.dp),
                                            )
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(idleColor)
                                    ) {
                                        r.buckets.filter { it.bytes > 0 }.forEach { b ->
                                            val active = sel?.key == b.key
                                            val share = (b.bytes.toDouble() / r.total.coerceAtLeast(1)).toFloat()
                                            Box(
                                                Modifier.weight((share * usedFraction).coerceAtLeast(0.0001f))
                                                    .fillMaxHeight()
                                                    .background(bucketColor(b.key))
                                                    .alpha(if (sel == null || active) 1f else 0.4f)
                                                    .clickable { selected = b.key }
                                            )
                                        }
                                        // 未使用：灰块（Row 的底色）
                                        Box(
                                            Modifier.weight((1f - usedFraction).coerceAtLeast(0.0001f))
                                                .fillMaxHeight()
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column {
                                    r.buckets.forEachIndexed { index, b ->
                                        val active = sel?.key == b.key
                                        Row(
                                            Modifier.fillMaxWidth()
                                                .clickable { selected = b.key }
                                                .background(
                                                    if (active) bucketColor(b.key).copy(alpha = 0.14f)
                                                    else Color.Transparent
                                                )
                                                .padding(horizontal = 14.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                Modifier.size(10.dp).clip(CircleShape)
                                                    .background(bucketColor(b.key))
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Text(
                                                bucketLabel(b.key),
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (b.cleanable && b.bytes > 0) {
                                                Text(
                                                    t("可清理"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = bucketColor(b.key),
                                                    modifier = Modifier.padding(end = 8.dp),
                                                )
                                            }
                                            Text(
                                                StorageUsage.formatBytes(b.bytes),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                            )
                                        }
                                        if (index != r.buckets.lastIndex) {
                                            HorizontalDivider(
                                                thickness = 0.5.dp,
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (sel?.key == StorageUsage.BACKUP) {
                            item {
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                t("旧备份清理"),
                                                style = MaterialTheme.typography.titleSmall,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                StorageUsage.formatBytes(sel.bytes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            t("共 %s 个备份。保留最近 3 个，删除较早的即可释放空间。", r.backups.size),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Button(
                                            onClick = { confirmPrune = true },
                                            enabled = r.backups.size > 3,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text(t("只保留最近 3 个")) }
                                        Spacer(Modifier.height(6.dp))
                                        r.backups.take(30).forEach { zip ->
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    zip.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    StorageUsage.formatBytes(zip.length()),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                IconButton(onClick = { deleteBackups(listOf(zip)) }) {
                                                    Icon(Icons.Filled.Delete, contentDescription = t("删除"))
                                                }
                                            }
                                        }
                                        if (r.backups.size > 30) {
                                            Text(
                                                t("仅列出前 30 个"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (sel?.key == StorageUsage.LOG) {
                            item {
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                t("日志清理"),
                                                style = MaterialTheme.typography.titleSmall,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                StorageUsage.formatBytes(sel.bytes),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            t("共 %s 个文件。清空后不影响正在运行的服务端，新日志会继续写入。", r.logs.size),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 4.dp),
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        Button(
                                            onClick = { confirmLogs = true },
                                            enabled = r.logs.isNotEmpty(),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text(t("清空日志")) }
                                        Spacer(Modifier.height(6.dp))
                                        r.logs.take(20).forEach { f ->
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    f.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    StorageUsage.formatBytes(f.length()),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (r.logs.size > 20) {
                                            Text(
                                                t("仅列出前 20 个"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val logs = r?.logs.orEmpty()
        if (confirmLogs) {
            AlertDialog(
                onDismissRequest = { confirmLogs = false },
                title = { Text(t("清空日志")) },
                text = {
                    Text(t("将删除 logs 目录下的全部文件，共 %s 个。", logs.size))
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmLogs = false
                        scope.launch {
                            val (n, freed) = withContext(Dispatchers.IO) {
                                StorageUsage.clearLogs(StorageUsage.logsDir(ctx, id))
                            }
                            if (n > 0) {
                                vm.toast(t("已清空日志，释放 %s", StorageUsage.formatBytes(freed)))
                                reload++
                            } else {
                                vm.toast(t("没有可清理的内容"))
                            }
                        }
                    }) { Text(t("确定")) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmLogs = false }) { Text(t("取消")) }
                },
            )
        }

        val backups = r?.backups.orEmpty()
        if (confirmPrune) {
            val older = backups.drop(3)
            AlertDialog(
                onDismissRequest = { confirmPrune = false },
                title = { Text(t("旧备份清理")) },
                text = {
                    Text(t("将删除 %s 个较旧的备份，保留最近 3 个。", older.size))
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmPrune = false
                        deleteBackups(older)
                    }) { Text(t("确定")) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmPrune = false }) { Text(t("取消")) }
                },
            )
        }
    }
}

package dev.decaf.launcher.ui.settings

import android.app.Activity
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.decaf.launcher.core.backup.BackupImportResult
import dev.decaf.launcher.core.backup.BackupRestoreResult
import dev.decaf.launcher.core.backup.LayoutBackupManager
import dev.decaf.launcher.core.backup.LayoutBackupMetadata
import dev.decaf.launcher.core.theme.DecafCornerTokens
import dev.decaf.launcher.core.theme.HctColorEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LayoutBackupScreen(
    backupManager: LayoutBackupManager,
    currentColumns: Int,
    currentRows: Int,
    currentPageCount: Int,
    currentItemCount: Int,
    currentFolderCount: Int,
    currentUseDrawerMode: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val backups by backupManager.backups.collectAsStateWithLifecycle()

    var isBusy by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<LayoutBackupMetadata?>(null) }
    var pendingRename by remember { mutableStateOf<LayoutBackupMetadata?>(null) }
    var pendingDelete by remember { mutableStateOf<LayoutBackupMetadata?>(null) }
    var importedPrompt by remember { mutableStateOf<LayoutBackupMetadata?>(null) }
    var pendingExportBackupId by rememberSaveable { mutableStateOf<String?>(null) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        backupManager.refreshBackups()
    }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val backupId = pendingExportBackupId
        pendingExportBackupId = null
        if (uri == null || backupId == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            val message = try {
                val content = backupManager.readBackupJson(backupId)
                if (content == null) {
                    "操作失败：备份文件不存在"
                } else {
                    val written = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(content.toByteArray(Charsets.UTF_8))
                                out.flush()
                            } ?: error("无法打开目标文件")
                            true
                        }
                    }
                    if (written.isSuccess) {
                        "已导出备份文件"
                    } else {
                        "导出失败：${written.exceptionOrNull()?.message ?: "写入出错"}"
                    }
                }
            } finally {
                isBusy = false
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            var errorMessage: String? = null
            try {
                val raw = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            input.readBytes().toString(Charsets.UTF_8)
                        }
                    }.getOrNull()
                }
                if (raw.isNullOrBlank()) {
                    errorMessage = "文件格式无效或内容为空"
                } else {
                    when (val result = backupManager.importBackupJson(raw)) {
                        is BackupImportResult.Success -> importedPrompt = result.metadata
                        is BackupImportResult.Error -> errorMessage = result.message
                    }
                }
            } finally {
                isBusy = false
            }
            errorMessage?.let { msg ->
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    PredictiveBackHandler(enabled = !isBusy) { progressFlow: Flow<BackEventCompat> ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress = event.progress
            }
            predictiveBackProgress = 0f
            onDismiss()
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val isSurfaceLight = remember(surfaceColor) {
        !HctColorEngine.isDarkPlate(surfaceColor.toArgb())
    }
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = isSurfaceLight
        controller.isAppearanceLightNavigationBars = isSurfaceLight
    }

    val performRestore: (LayoutBackupMetadata) -> Unit = { target ->
        scope.launch {
            isBusy = true
            val message = try {
                when (val result = backupManager.restoreBackup(target.id)) {
                    is BackupRestoreResult.Success -> "已恢复「${result.metadata.name}」"
                    is BackupRestoreResult.Error -> "恢复失败：${result.message}"
                }
            } finally {
                isBusy = false
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    Surface(
        color = surfaceColor,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = predictiveBackProgress.coerceIn(0f, 1f)
                val scale = 1f - 0.05f * p
                scaleX = scale
                scaleY = scale
                translationX = p * 36.dp.toPx()
                alpha = (1f - 0.2f * p).coerceIn(0f, 1f)
            },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    IconButton(onClick = onDismiss, enabled = !isBusy) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "桌面布局与配置备份",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isBusy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.5.dp,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .size(22.dp),
                        )
                    }
                }

                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 28.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    item(key = "current_summary_card") {
                        CurrentLayoutSummaryCard(
                            columns = currentColumns,
                            rows = currentRows,
                            pageCount = currentPageCount,
                            itemCount = currentItemCount,
                            folderCount = currentFolderCount,
                            useDrawerMode = currentUseDrawerMode,
                            enabled = !isBusy,
                            onCreateClick = { showCreateDialog = true },
                            onImportClick = {
                                importDocumentLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                            },
                        )
                    }

                    item(key = "backup_list_header") {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "本地备份（${backups.size}）",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "自动快照最多保留 8 份",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (backups.isEmpty()) {
                        item(key = "empty_state") {
                            Surface(
                                shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
                                    ),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                    Text(
                                        text = "暂无备份记录",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "点击上方「立即备份」保存当前桌面布局、壁纸、时钟与全部设置；切换网格布局或恢复前也会自动生成快照。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    } else {
                        items(items = backups, key = { it.id }) { item ->
                            BackupEntryCard(
                                item = item,
                                enabled = !isBusy,
                                onRestore = { pendingRestore = item },
                                onExport = {
                                    pendingExportBackupId = item.id
                                    exportDocumentLauncher.launch(LayoutBackupManager.suggestedExportFileName(item))
                                },
                                onRename = { pendingRename = item },
                                onDelete = { pendingDelete = item },
                            )
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            )
        }
    }

    if (showCreateDialog) {
        val defaultName = remember(currentColumns, currentRows) {
            LayoutBackupManager.defaultManualBackupName(
                columns = currentColumns,
                rows = currentRows,
                timestampMs = System.currentTimeMillis(),
            )
        }
        var nameInput by remember(defaultName) { mutableStateOf(defaultName) }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("新建桌面布局备份") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(64) },
                    label = { Text("备份名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalName = nameInput.trim().ifEmpty { defaultName }
                        showCreateDialog = false
                        scope.launch {
                            isBusy = true
                            val message = try {
                                val res = backupManager.createBackup(name = finalName, isAuto = false)
                                if (res.isSuccess) {
                                    "布局与配置已备份"
                                } else {
                                    "备份失败：${res.exceptionOrNull()?.message ?: "未知错误"}"
                                }
                            } finally {
                                isBusy = false
                            }
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(message)
                        }
                    },
                ) {
                    Text("保存备份")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("取消")
                }
            },
        )
    }

    pendingRestore?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("恢复桌面布局与配置") },
            text = {
                Text(
                    "确定恢复「${target.name}」吗？\n\n" +
                        "目标模式：${if (target.useDrawerMode) "标准抽屉" else "极简无抽屉"} · ${target.columns}×${target.rows}\n" +
                        "包含内容：${target.pageCount} 页 · ${target.itemCount} 项 · ${target.folderCount} 个文件夹\n\n" +
                        "恢复前会自动备份当前布局，恢复后将立即刷新桌面。",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestore = null
                        performRestore(target)
                    },
                ) {
                    Text("确认恢复")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("取消")
                }
            },
        )
    }

    pendingRename?.let { target ->
        var nameInput by remember(target.id, target.name) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { pendingRename = null },
            title = { Text("重命名备份") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(64) },
                    label = { Text("备份名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = nameInput.isNotBlank(),
                    onClick = {
                        val updatedName = nameInput.trim()
                        pendingRename = null
                        scope.launch {
                            val res = backupManager.renameBackup(target.id, updatedName)
                            snackbarHostState.showSnackbar(
                                if (res.isSuccess) "已重命名" else "重命名失败",
                            )
                        }
                    },
                ) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRename = null }) {
                    Text("取消")
                }
            },
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除备份") },
            text = { Text("确定永久删除备份「${target.name}」吗？") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        pendingDelete = null
                        scope.launch {
                            val ok = backupManager.deleteBackup(target.id)
                            snackbarHostState.showSnackbar(if (ok) "已删除备份" else "删除失败")
                        }
                    },
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消")
                }
            },
        )
    }

    importedPrompt?.let { imported ->
        AlertDialog(
            onDismissRequest = { importedPrompt = null },
            title = { Text("导入成功") },
            text = {
                Text(
                    "已将「${imported.name}」（${imported.columns}×${imported.rows}）加入本地备份列表，是否立即恢复此布局？",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        importedPrompt = null
                        performRestore(imported)
                    },
                ) {
                    Text("立即恢复")
                }
            },
            dismissButton = {
                TextButton(onClick = { importedPrompt = null }) {
                    Text("稍后")
                }
            },
        )
    }
}

@Composable
private fun CurrentLayoutSummaryCard(
    columns: Int,
    rows: Int,
    pageCount: Int,
    itemCount: Int,
    folderCount: Int,
    useDrawerMode: Boolean,
    enabled: Boolean,
    onCreateClick: () -> Unit,
    onImportClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(DecafCornerTokens.Medium))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Backup,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    val modeLabel = if (useDrawerMode) "标准抽屉" else "极简无抽屉"
                    Text(
                        text = "当前布局 · $modeLabel $columns×$rows",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$pageCount 页 · $itemCount 项 · $folderCount 个文件夹",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "包含桌面图标与文件夹、热区、小组件位置、壁纸与时钟样式及全部偏好设置。切换网格布局或恢复备份前均会自动保留快照。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onCreateClick,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("立即备份")
                }
                FilledTonalButton(
                    onClick = onImportClick,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("导入文件")
                }
            }
        }
    }
}

@Composable
private fun BackupEntryCard(
    item: LayoutBackupMetadata,
    enabled: Boolean,
    onRestore: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val timeLabel = remember(item.createdAtMs) { formatBackupTime(item.createdAtMs) }

    Surface(
        shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                shape = RoundedCornerShape(DecafCornerTokens.LargeIncreased),
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isAuto) {
                        Text(
                            text = "自动",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "$timeLabel · ${item.columns}×${item.rows}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${if (item.useDrawerMode) "标准抽屉" else "极简无抽屉"} · ${item.pageCount} 页 · ${item.itemCount} 项 · ${item.folderCount} 文件夹",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FilledTonalButton(
                onClick = onRestore,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Restore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("恢复")
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    enabled = enabled,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "更多操作",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("导出到文件 (.json)") },
                        leadingIcon = { Icon(Icons.Rounded.FileUpload, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onExport()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("重命名") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "删除",
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

private fun formatBackupTime(epochMs: Long): String {
    if (epochMs <= 0L) return "未知时间"
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMs))
}

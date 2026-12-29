package dev.decaf.launcher.core.backup

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserManager
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.db.FeedCardType
import dev.decaf.launcher.core.data.workspace.DesktopSortMode
import dev.decaf.launcher.core.data.workspace.WorkspaceRepository
import dev.decaf.launcher.core.feed.FeedRepository
import dev.decaf.launcher.core.icons.IconPackManager
import dev.decaf.launcher.core.wallpaper.WallpaperRepository
import dev.decaf.launcher.core.widgets.SafeAppWidgetHost
import dev.decaf.launcher.ui.settings.LauncherSettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface BackupRestoreResult {
    data class Success(val metadata: LayoutBackupMetadata) : BackupRestoreResult
    data class Error(val message: String) : BackupRestoreResult
}

sealed interface BackupImportResult {
    data class Success(val metadata: LayoutBackupMetadata) : BackupImportResult
    data class Error(val message: String) : BackupImportResult
}

class LayoutBackupManager(
    context: Context,
    private val workspaceRepository: WorkspaceRepository,
    private val settingsStore: LauncherSettingsStore,
    private val wallpaperRepository: WallpaperRepository,
    private val iconPackManager: IconPackManager,
    private val feedRepository: FeedRepository,
    private val appsRepository: LauncherAppsRepository,
    private val widgetHost: SafeAppWidgetHost,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val backupDir by lazy { File(appContext.filesDir, "layout_backups") }
    private val mutex = Mutex()

    private val _backups = MutableStateFlow<List<LayoutBackupMetadata>>(emptyList())
    val backups: StateFlow<List<LayoutBackupMetadata>> = _backups.asStateFlow()

    init {
        scope.launch(ioDispatcher) {
            refreshBackups()
        }
    }

    private fun ensureBackupDir(): File = backupDir.apply {
        if (!exists()) mkdirs()
    }

    private fun backupFileFor(id: String): File {
        val safeId = id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(ensureBackupDir(), "$safeId.json")
    }

    suspend fun refreshBackups(): List<LayoutBackupMetadata> = withContext(ioDispatcher) {
        mutex.withLock {
            loadBackupListLocked()
        }
    }

    private fun loadBackupListLocked(): List<LayoutBackupMetadata> {
        val dir = ensureBackupDir()
        val files = dir.listFiles { file -> file.isFile && file.extension == "json" }.orEmpty()
        val entries = ArrayList<LayoutBackupMetadata>(files.size)
        for (file in files) {
            val raw = runCatching { file.readText() }.getOrNull() ?: continue
            val payload = LayoutBackupCodec.decode(raw) ?: continue
            val id = file.nameWithoutExtension
            entries += LayoutBackupCodec.buildMetadata(id, payload)
        }
        entries.sortWith(
            compareByDescending<LayoutBackupMetadata> { it.createdAtMs }
                .thenByDescending { it.id },
        )
        _backups.value = entries
        return entries
    }

    private fun writeAtomic(target: File, content: String) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeText(content)
        if (target.exists() && !target.delete()) {
            temp.delete()
            target.writeText(content)
            return
        }
        if (!temp.renameTo(target)) {
            target.writeText(content)
            temp.delete()
        }
    }

    suspend fun createBackup(
        name: String? = null,
        isAuto: Boolean = false,
    ): Result<LayoutBackupMetadata> = withContext(ioDispatcher) {
        runCatching {
            settingsStore.awaitHydrated()
            workspaceRepository.awaitHydrated()
            feedRepository.awaitHydrated()

            val settings = settingsStore.settings.value
            val preset = settings.activeGridPreset
            val now = System.currentTimeMillis()
            val resolvedName = name?.trim()?.takeIf { it.isNotEmpty() }
                ?: defaultManualBackupName(preset.columns, preset.rows, now)

            val (items, folderApps) = workspaceRepository.getSnapshotRecords()
            val layoutSnapshots = workspaceRepository.getAllLayoutSnapshots()
            val feedSnapshot = feedRepository.getBackupSnapshot()

            val payload = LayoutBackupPayload(
                format = LayoutBackupPayload.FORMAT,
                version = LayoutBackupPayload.VERSION,
                name = resolvedName,
                createdAtMs = now,
                isAuto = isAuto,
                settings = settings,
                workspacePrefs = workspaceRepository.launcherPreferences.value,
                hotseatKeys = workspaceRepository.hotseatKeys.value,
                homeItems = items,
                folderApps = folderApps,
                layoutSnapshots = layoutSnapshots,
                homeWidgets = feedSnapshot.homeWidgets,
                wallpaperConfig = wallpaperRepository.renderBundle.value.config,
                iconPackPackage = iconPackManager.selectedPackPackage.value,
                feedPreferences = feedSnapshot.preferences,
                feedCards = feedSnapshot.feedCards,
                notes = feedSnapshot.notes,
            )

            val id = "${if (isAuto) "auto" else "manual"}_${now}_${UUID.randomUUID().toString().take(8)}"
            val encoded = LayoutBackupCodec.encode(payload)
            val metadata = mutex.withLock {
                writeAtomic(backupFileFor(id), encoded)
                val updatedList = loadBackupListLocked()
                val toPrune = LayoutBackupCodec.selectAutoBackupsToPrune(
                    entries = updatedList,
                    maxAutoBackups = LayoutBackupPayload.MAX_AUTO_BACKUPS,
                )
                if (toPrune.isNotEmpty()) {
                    for (pruneId in toPrune) {
                        runCatching { backupFileFor(pruneId).delete() }
                    }
                    loadBackupListLocked()
                }
                LayoutBackupCodec.buildMetadata(id, payload)
            }
            metadata
        }
    }

    suspend fun createAutoBackupBeforeGridSwitch(
        fromCols: Int,
        fromRows: Int,
        toCols: Int,
        toRows: Int,
    ): Result<LayoutBackupMetadata> {
        val label = "切换前自动备份 (${fromCols}×${fromRows} → ${toCols}×${toRows})"
        return createBackup(name = label, isAuto = true)
    }

    suspend fun createAutoBackupBeforeSort(
        targetMode: DesktopSortMode,
    ): Result<LayoutBackupMetadata> {
        val label = "排序前自动备份 (→ ${targetMode.label})"
        return createBackup(name = label, isAuto = true)
    }

    suspend fun restoreBackup(id: String): BackupRestoreResult = withContext(ioDispatcher) {
        val raw = mutex.withLock {
            val file = backupFileFor(id)
            if (!file.exists()) return@withContext BackupRestoreResult.Error("备份文件不存在")
            runCatching { file.readText() }.getOrElse {
                return@withContext BackupRestoreResult.Error("无法读取备份文件")
            }
        }
        val payload = LayoutBackupCodec.decode(raw)
            ?: return@withContext BackupRestoreResult.Error("备份格式无效或版本不受支持")

        val currentPreset = settingsStore.settings.value.activeGridPreset
        createBackup(
            name = "恢复前自动备份 (${currentPreset.columns}×${currentPreset.rows})",
            isAuto = true,
        )

        val activeAppKeys = appsRepository.apps.value.keys
        val primaryUserSerial = resolvePrimaryUserSerial()
        val remapped = LayoutBackupCodec.remapUserSerials(
            items = payload.homeItems,
            folderApps = payload.folderApps,
            hotseatKeys = payload.hotseatKeys,
            activeAppKeys = activeAppKeys,
            primaryUserSerial = primaryUserSerial,
        )

        val aliveHomeWidgets = payload.homeWidgets.filter { widgetHost.isWidgetAlive(it.appWidgetId) }
        val aliveFeedCards = payload.feedCards.filter { card ->
            card.cardType != FeedCardType.APP_WIDGET.name ||
                (card.appWidgetId != null && widgetHost.isWidgetAlive(card.appWidgetId))
        }

        val alignedSettings = payload.settings.normalized()
        val alignedWorkspacePrefs = payload.workspacePrefs.copy(
            hideLabels = alignedSettings.hideLabels,
            preferStandardMotion = alignedSettings.preferStandardMotion,
            minimalGridPreset = alignedSettings.minimalGridPreset,
            drawerGridPreset = alignedSettings.drawerGridPreset,
        )
        val alignedFeedPrefs = payload.feedPreferences.copy(
            weatherEnabled = alignedSettings.weatherEnabled,
            weatherCity = alignedSettings.weatherCity,
        )

        val targetIconPack = payload.iconPackPackage?.takeIf(::isPackageInstalled)
        val targetPreset = alignedSettings.activeGridPreset

        runCatching {
            settingsStore.replaceAll(alignedSettings)
            feedRepository.applyRestoredFeed(
                preferences = alignedFeedPrefs,
                notes = payload.notes,
                feedCards = aliveFeedCards,
                homeWidgets = aliveHomeWidgets,
            )
            workspaceRepository.applyRestoredWorkspace(
                items = remapped.items,
                folderApps = remapped.folderApps,
                layoutSnapshots = payload.layoutSnapshots,
                preferences = alignedWorkspacePrefs,
                hotseatKeys = remapped.hotseatKeys,
                columns = targetPreset.columns,
                rows = targetPreset.rows,
                useDrawerMode = alignedSettings.useDrawerMode,
                autoAddNewApps = alignedSettings.autoAddNewApps,
                widgetsEnabled = alignedSettings.enableWidgets,
            )
            wallpaperRepository.applyRestoredConfig(payload.wallpaperConfig)
            iconPackManager.selectIconPack(targetIconPack)
            BackupRestoreResult.Success(LayoutBackupCodec.buildMetadata(id, payload))
        }.getOrElse { err ->
            BackupRestoreResult.Error(err.message ?: "恢复过程中发生错误")
        }
    }

    suspend fun renameBackup(id: String, newName: String): Result<LayoutBackupMetadata> = withContext(ioDispatcher) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("备份名称不能为空"))
        }
        mutex.withLock {
            runCatching {
                val file = backupFileFor(id)
                if (!file.exists()) error("备份文件不存在")
                val payload = LayoutBackupCodec.decode(file.readText())
                    ?: error("备份文件格式无效")
                val updated = payload.copy(name = cleanName)
                writeAtomic(file, LayoutBackupCodec.encode(updated))
                loadBackupListLocked()
                LayoutBackupCodec.buildMetadata(id, updated)
            }
        }
    }

    suspend fun deleteBackup(id: String): Boolean = withContext(ioDispatcher) {
        mutex.withLock {
            val deleted = runCatching { backupFileFor(id).delete() }.getOrDefault(false)
            loadBackupListLocked()
            deleted
        }
    }

    suspend fun readBackupJson(id: String): String? = withContext(ioDispatcher) {
        mutex.withLock {
            val file = backupFileFor(id)
            if (!file.exists()) return@withLock null
            runCatching { file.readText() }.getOrNull()
        }
    }

    suspend fun importBackupJson(rawJson: String): BackupImportResult = withContext(ioDispatcher) {
        val decoded = LayoutBackupCodec.decode(rawJson)
            ?: return@withContext BackupImportResult.Error("文件格式无效或不是桌面布局备份")
        val now = if (decoded.createdAtMs > 0L) decoded.createdAtMs else System.currentTimeMillis()
        val preset = decoded.settings.activeGridPreset
        val cleanPayload = decoded.copy(
            createdAtMs = now,
            isAuto = false,
            name = decoded.name.ifBlank { defaultManualBackupName(preset.columns, preset.rows, now) },
        )
        val id = "import_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        mutex.withLock {
            runCatching {
                writeAtomic(backupFileFor(id), LayoutBackupCodec.encode(cleanPayload))
                loadBackupListLocked()
                BackupImportResult.Success(LayoutBackupCodec.buildMetadata(id, cleanPayload))
            }.getOrElse { err ->
                BackupImportResult.Error(err.message ?: "无法保存导入的备份")
            }
        }
    }

    private fun resolvePrimaryUserSerial(): Long = runCatching {
        val um = appContext.getSystemService(UserManager::class.java) ?: return@runCatching 0L
        um.getSerialNumberForUser(Process.myUserHandle())
    }.getOrDefault(0L)

    private fun isPackageInstalled(packageName: String): Boolean = runCatching {
        val pm = appContext.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
        }
        true
    }.getOrDefault(false)

    companion object {
        fun defaultManualBackupName(columns: Int, rows: Int, timestampMs: Long): String {
            val stamp = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestampMs))
            return "${columns}×${rows} 布局备份 $stamp"
        }

        fun suggestedExportFileName(metadata: LayoutBackupMetadata): String {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.getDefault()).format(Date(metadata.createdAtMs))
            return "decaf-layout-${metadata.columns}x${metadata.rows}-$stamp.json"
        }
    }
}

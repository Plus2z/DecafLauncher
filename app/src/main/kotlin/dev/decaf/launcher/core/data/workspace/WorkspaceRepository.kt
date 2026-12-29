package dev.decaf.launcher.core.data.workspace

import android.content.Context
import androidx.room.withTransaction
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.db.FolderAppEntity
import dev.decaf.launcher.core.data.db.HomeItemEntity
import dev.decaf.launcher.core.data.db.HomeWidgetDao
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.core.data.db.LauncherDao
import dev.decaf.launcher.core.data.db.LauncherDatabase
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class WorkspaceUiState(
    val pages: List<List<WorkspaceCellItem>> = listOf(emptyList()),
    val folders: List<WorkspaceCellItem.FolderItem> = emptyList(),
    val columns: Int = WorkspaceReconciler.DEFAULT_COLUMNS,
    val rows: Int = WorkspaceReconciler.DEFAULT_ROWS,
)

data class WorkspaceModeConfig(
    val useDrawerMode: Boolean = false,
    val autoAddNewApps: Boolean = true,
    val widgetsEnabled: Boolean = true,
)

data class DesktopSortApplyOutcome(
    val mode: DesktopSortMode,
    val colorPageCount: Int = 0,
    val overflowFolderCount: Int = 0,
    val secondaryAppCount: Int = 0,
    val restoredCustomBackup: Boolean = false,
    val changed: Boolean = false,
)

@OptIn(FlowPreview::class)
class WorkspaceRepository(
    context: Context,
    private val dao: LauncherDao,
    private val appsRepository: LauncherAppsRepository,
    private val scope: CoroutineScope,
    private val homeWidgetDao: HomeWidgetDao? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val database: LauncherDatabase? = null,
) {
    private val appContext = context.applicationContext
    private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val layoutDir by lazy { File(appContext.filesDir, "workspace_layouts") }
    private val customSortBackupDir by lazy { File(appContext.filesDir, "workspace_custom_sort_backups") }
    private val dbMutex = Mutex()
    private val prefsPersistMutex = Mutex()
    private val hotseatMutex = Mutex()
    private val prefsLock = Any()
    private val hydrationDeferred = CompletableDeferred<Unit>()
    private var prefsHydrated = false
    private val pendingPrefTransforms = ArrayList<(LauncherPreferences) -> LauncherPreferences>()
    private val pendingHotseatTransforms = ArrayList<(List<ComponentKey?>) -> List<ComponentKey?>>()

    private val _gridSpec = MutableStateFlow(
        WorkspaceReconciler.DEFAULT_COLUMNS to WorkspaceReconciler.DEFAULT_ROWS,
    )
    private val _modeConfig = MutableStateFlow(WorkspaceModeConfig())

    private val _launcherPreferences = MutableStateFlow(LauncherPreferences())
    val launcherPreferences: StateFlow<LauncherPreferences> = _launcherPreferences.asStateFlow()

    private val _hotseatKeys = MutableStateFlow<List<ComponentKey?>>(
        List(HotseatSlotManager.APP_SLOT_COUNT) { null },
    )
    val hotseatKeys: StateFlow<List<ComponentKey?>> = _hotseatKeys.asStateFlow()

    val workspaceState: StateFlow<WorkspaceUiState> = buildWorkspaceStateFlow(
        homeItemsFlow = dao.observeHomeItems(),
        folderAppsFlow = dao.observeFolderApps(),
        activeAppsFlow = appsRepository.apps,
        gridSpecFlow = _gridSpec,
        scope = scope,
        defaultDispatcher = defaultDispatcher,
    )

    init {
        val widgetFlow = (homeWidgetDao?.observeHomeWidgets() ?: flowOf(emptyList()))
        val configFlow = combine(_gridSpec, _modeConfig) { spec, mode ->
            spec to mode
        }.distinctUntilChanged().debounce(40L)

        scope.launch(ioDispatcher) {
            hydrateFromPrefs()
            combine(
                appsRepository.apps,
                configFlow,
                widgetFlow,
            ) { activeApps, (spec, mode), widgets ->
                Triple(activeApps, spec to mode, widgets)
            }.collect { (activeApps, specAndMode, _) ->
                if (activeApps.isNotEmpty()) {
                    sanitizeHotseatKeys(activeApps.keys)
                    val (spec, mode) = specAndMode
                    reconcileWithDatabase(
                        activeApps = activeApps,
                        cols = spec.first,
                        rows = spec.second,
                        mode = mode,
                    )
                }
            }
        }
    }

    suspend fun awaitHydrated() {
        hydrationDeferred.await()
    }

    private suspend fun hydrateFromPrefs() {
        val loadedPrefs = loadPreferences()
        val loadedHotseat = loadHotseatKeys()
        val (prefsDirty, hotseatDirty) = synchronized(prefsLock) {
            var mergedPrefs = loadedPrefs
            for (transform in pendingPrefTransforms) {
                mergedPrefs = transform(mergedPrefs)
            }
            var mergedHotseat = loadedHotseat
            for (transform in pendingHotseatTransforms) {
                mergedHotseat = transform(mergedHotseat)
            }
            val pDirty = pendingPrefTransforms.isNotEmpty()
            val hDirty = pendingHotseatTransforms.isNotEmpty()
            pendingPrefTransforms.clear()
            pendingHotseatTransforms.clear()
            prefsHydrated = true
            _launcherPreferences.value = mergedPrefs
            _hotseatKeys.value = mergedHotseat
            pDirty to hDirty
        }
        if (prefsDirty) {
            prefsPersistMutex.withLock {
                savePreferences(_launcherPreferences.value)
            }
        }
        if (hotseatDirty) {
            hotseatMutex.withLock {
                saveHotseatKeys(_hotseatKeys.value, markInitialized = true)
            }
        }
        hydrationDeferred.complete(Unit)
    }

    private fun ensureLayoutDir(): File = layoutDir.apply {
        if (!exists()) mkdirs()
    }

    fun updateGridColumns(columns: Int, rows: Int = WorkspaceReconciler.DEFAULT_ROWS) {
        val safeCols = columns.coerceIn(3, 6)
        val safeRows = rows.coerceIn(4, 7)
        if (_gridSpec.value == (safeCols to safeRows)) return
        _gridSpec.value = safeCols to safeRows
    }

    fun updateModeConfig(
        useDrawerMode: Boolean,
        autoAddNewApps: Boolean,
        widgetsEnabled: Boolean,
    ) {
        val next = WorkspaceModeConfig(
            useDrawerMode = useDrawerMode,
            autoAddNewApps = autoAddNewApps,
            widgetsEnabled = widgetsEnabled,
        )
        if (_modeConfig.value == next) return
        _modeConfig.value = next
    }

    fun reconcileNow() {
        val activeApps = appsRepository.apps.value
        if (activeApps.isEmpty()) return
        val (cols, rows) = _gridSpec.value
        val mode = _modeConfig.value
        scope.launch(Dispatchers.IO) {
            reconcileWithDatabase(activeApps, cols, rows, mode)
        }
    }

    fun updatePreferences(transform: (LauncherPreferences) -> LauncherPreferences) {
        synchronized(prefsLock) {
            if (!prefsHydrated) {
                pendingPrefTransforms.add(transform)
                _launcherPreferences.value = transform(_launcherPreferences.value)
                return
            }
            val updated = transform(_launcherPreferences.value)
            if (updated == _launcherPreferences.value) return
            _launcherPreferences.value = updated
        }
        scope.launch(ioDispatcher) {
            prefsPersistMutex.withLock {
                savePreferences(_launcherPreferences.value)
            }
        }
    }

    suspend fun ensureHotseatInitialized(topFrequentKeys: List<ComponentKey>) {
        awaitHydrated()
        hotseatMutex.withLock {
            val alreadyInitialized = withContext(ioDispatcher) {
                prefs.getBoolean(KEY_HOTSEAT_INITIALIZED, false)
            }
            if (alreadyInitialized) return
            val activeApps = appsRepository.apps.value
            if (activeApps.isEmpty()) return
            val firstPageKeys = workspaceState.value.pages.firstOrNull().orEmpty()
                .filterIsInstance<WorkspaceCellItem.AppItem>()
                .map { it.entry.key }
            val initialized = withContext(defaultDispatcher) {
                val allOrdered = activeApps.values
                    .sortedBy { it.label.lowercase() }
                    .map { it.key }
                HotseatSlotManager.initializeDefaultSlots(
                    topFrequentKeys = topFrequentKeys,
                    firstPageAppKeys = firstPageKeys,
                    allKeysOrdered = allOrdered,
                )
            }
            _hotseatKeys.value = initialized
            withContext(ioDispatcher) {
                saveHotseatKeys(initialized, markInitialized = true)
            }
        }
    }

    fun pinToHotseat(key: ComponentKey, preferredSlot: Int? = null) {
        val transform: (List<ComponentKey?>) -> List<ComponentKey?> = { slots ->
            HotseatSlotManager.pinApp(slots, key, preferredSlot)
        }
        synchronized(prefsLock) {
            if (!prefsHydrated) {
                pendingHotseatTransforms.add(transform)
                _hotseatKeys.value = transform(_hotseatKeys.value)
                return
            }
            _hotseatKeys.value = transform(_hotseatKeys.value)
        }
        scope.launch(ioDispatcher) {
            hotseatMutex.withLock {
                saveHotseatKeys(_hotseatKeys.value, markInitialized = true)
            }
        }
    }

    fun unpinFromHotseat(key: ComponentKey) {
        val transform: (List<ComponentKey?>) -> List<ComponentKey?> = { slots ->
            HotseatSlotManager.unpinApp(slots, key)
        }
        synchronized(prefsLock) {
            if (!prefsHydrated) {
                pendingHotseatTransforms.add(transform)
                _hotseatKeys.value = transform(_hotseatKeys.value)
                return
            }
            val next = transform(_hotseatKeys.value)
            if (next == _hotseatKeys.value) return
            _hotseatKeys.value = next
        }
        scope.launch(ioDispatcher) {
            hotseatMutex.withLock {
                saveHotseatKeys(_hotseatKeys.value, markInitialized = true)
            }
        }
    }

    fun moveItem(itemId: String, targetPage: Int, targetRow: Int, targetCol: Int) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val moved = WorkspaceReconciler.moveOrSwap(
                    items = currentItems,
                    draggedId = itemId,
                    targetPage = targetPage,
                    targetRow = targetRow,
                    targetCol = targetCol,
                    columns = cols,
                    rows = rows,
                    blockedSlots = blocked,
                )
                val reconciled = persistReconciled(moved, currentFolderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    fun removeHomeItem(itemId: String) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val (nextItems, nextFolderApps) = WorkspaceReconciler.removeItem(
                    items = currentItems,
                    folderApps = currentFolderApps,
                    itemId = itemId,
                )
                val reconciled = persistReconciled(nextItems, nextFolderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    fun removeAppFromFolder(folderId: String, appKey: ComponentKey) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val (nextItems, nextFolderApps) = WorkspaceReconciler.removeAppFromFolder(
                    items = currentItems,
                    folderApps = currentFolderApps,
                    folderId = folderId,
                    appKey = appKey,
                )
                val reconciled = persistReconciled(nextItems, nextFolderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    fun addAppToHome(appKey: ComponentKey, preferredPage: Int = 0) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val alreadyOnHome = currentItems.any { it.type == ItemType.APP && it.key == appKey } ||
                    currentFolderApps.any { it.key == appKey }
                if (alreadyOnHome) return@withLock

                val occupied = currentItems.mapTo(HashSet()) { Triple(it.page, it.row, it.col) }
                occupied.addAll(blocked)
                val slot = WorkspaceReconciler.findFirstFreeSlot(
                    occupied = occupied,
                    columns = cols,
                    rows = rows,
                    startPage = preferredPage,
                )
                val added = HomeItemRecord(
                    id = "app_${appKey.storageKey}",
                    type = ItemType.APP,
                    page = slot.first,
                    row = slot.second,
                    col = slot.third,
                    key = appKey,
                )
                val reconciled = persistReconciled(currentItems + added, currentFolderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    fun mergeIntoFolder(draggedId: String, targetId: String) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val (nextItems, nextFolderApps) = WorkspaceReconciler.mergeIntoFolder(
                    items = currentItems,
                    folderApps = currentFolderApps,
                    draggedItemId = draggedId,
                    targetItemId = targetId,
                )
                val reconciled = persistReconciled(nextItems, nextFolderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    fun extractFromFolder(
        folderId: String,
        appKey: ComponentKey,
        targetPage: Int,
        targetRow: Int?,
        targetCol: Int?,
    ) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val (nextItems, nextFolderApps) = WorkspaceReconciler.extractFromFolder(
                    items = currentItems,
                    folderApps = currentFolderApps,
                    folderId = folderId,
                    extractedKey = appKey,
                    targetPage = targetPage,
                    targetRow = targetRow,
                    targetCol = targetCol,
                    columns = cols,
                    rows = rows,
                    blockedSlots = blocked,
                )
                val reconciled = persistReconciled(nextItems, nextFolderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    fun extractAndMerge(
        sourceFolderId: String,
        appKey: ComponentKey,
        targetItemId: String,
    ) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val (nextItems, nextFolderApps) = WorkspaceReconciler.extractAndMerge(
                    items = currentItems,
                    folderApps = currentFolderApps,
                    sourceFolderId = sourceFolderId,
                    extractedKey = appKey,
                    targetItemId = targetItemId,
                )
                val reconciled = persistReconciled(nextItems, nextFolderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    fun renameFolder(folderId: String, title: String) {
        val clean = title.trim().ifEmpty { "文件夹" }
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                dao.updateFolderTitle(folderId, clean)
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val profile = layoutProfileKey(mode.useDrawerMode, cols, rows)
                val items = dao.getHomeItemsOnce().map { it.toRecord() }
                val folderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                saveLayoutSnapshot(profile, items, folderApps)
            }
        }
    }

    suspend fun getSnapshotRecords(): Pair<List<HomeItemRecord>, List<FolderAppRecord>> =
        dbMutex.withLock {
            val items = dao.getHomeItemsOnce().map { it.toRecord() }
            val folderApps = dao.getFolderAppsOnce().map { it.toRecord() }
            items to folderApps
        }

    fun buildUiStateFromRecords(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ): WorkspaceUiState {
        val (cols, rows) = _gridSpec.value
        return buildWorkspaceUiState(
            entities = items.map { it.toEntity() },
            folderAppEntities = folderApps.sortedBy { it.position }.map { it.toEntity() },
            activeApps = appsRepository.apps.value,
            cols = cols,
            rows = rows,
        )
    }

    fun batchCreateFolder(
        keys: List<ComponentKey>,
        targetPage: Int,
        targetRow: Int,
        targetCol: Int,
        folderTitle: String = "新建文件夹",
    ) {
        if (keys.size < 2) return
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val (nextItems, nextFolderApps) = WorkspaceReconciler.batchCreateFolder(
                    items = currentItems,
                    folderApps = currentFolderApps,
                    keys = keys,
                    targetPage = targetPage,
                    targetRow = targetRow,
                    targetCol = targetCol,
                    columns = cols,
                    rows = rows,
                    defaultFolderTitle = folderTitle,
                    blockedSlots = blocked,
                )
                val reconciled = persistReconciled(nextItems, nextFolderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    fun setDefaultHomePage(pageIndex: Int) {
        val safePage = pageIndex.coerceAtLeast(0)
        updatePreferences { it.copy(defaultHomePage = safePage) }
    }

    fun applyBatchOrganizerResult(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ) {
        scope.launch(Dispatchers.IO) {
            dbMutex.withLock {
                val (cols, rows) = _gridSpec.value
                val mode = _modeConfig.value
                val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
                val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
                val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
                val reconciled = persistReconciled(items, folderApps, cols, rows, mode, blocked)
                revertSortModeIfSecondaryEdited(
                    beforeItems = currentItems,
                    beforeFolderApps = currentFolderApps,
                    afterItems = reconciled.items,
                    afterFolderApps = reconciled.folderApps,
                    profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
                )
            }
        }
    }

    suspend fun applyDesktopSortMode(
        targetMode: DesktopSortMode,
        usageMetrics: Map<ComponentKey, AppUsageMetric> = emptyMap(),
        colorSignatures: Map<ComponentKey, IconColorSignature> = emptyMap(),
    ): DesktopSortApplyOutcome = withContext(ioDispatcher) {
        awaitHydrated()
        dbMutex.withLock {
            val (cols, rows) = _gridSpec.value
            val mode = _modeConfig.value
            val profile = layoutProfileKey(mode.useDrawerMode, cols, rows)
            val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
            val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
            val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
            val currentSortMode = _launcherPreferences.value.sortMode
            val appsByKey = appsRepository.apps.value

            when (targetMode) {
                DesktopSortMode.CUSTOM -> {
                    val saved = loadCustomSortBackup(profile)
                    if (saved != null) {
                        val restored = DesktopSortEngine.restoreCustomLayoutPreservingHome(
                            currentItems = currentItems,
                            currentFolderApps = currentFolderApps,
                            savedCustomItems = saved.first,
                            savedCustomFolderApps = saved.second,
                            columns = cols,
                            rows = rows,
                            blockedSlots = blocked,
                            homePage = 0,
                        )
                        persistReconciled(restored.items, restored.folderApps, cols, rows, mode, blocked)
                        deleteCustomSortBackup(profile)
                        updatePreferences { it.copy(sortMode = DesktopSortMode.CUSTOM) }
                        DesktopSortApplyOutcome(
                            mode = DesktopSortMode.CUSTOM,
                            secondaryAppCount = restored.secondaryAppCount,
                            restoredCustomBackup = true,
                            changed = restored.changed,
                        )
                    } else {
                        updatePreferences { it.copy(sortMode = DesktopSortMode.CUSTOM) }
                        DesktopSortApplyOutcome(
                            mode = DesktopSortMode.CUSTOM,
                            secondaryAppCount = DesktopSortEngine.extractSecondaryAppKeys(
                                currentItems,
                                currentFolderApps,
                            ).size,
                            restoredCustomBackup = false,
                            changed = currentSortMode != DesktopSortMode.CUSTOM,
                        )
                    }
                }
                DesktopSortMode.USAGE_FREQUENCY -> {
                    val plan = DesktopSortEngine.sortByUsageFrequency(
                        items = currentItems,
                        folderApps = currentFolderApps,
                        appsByKey = appsByKey,
                        usageMetrics = usageMetrics,
                        columns = cols,
                        rows = rows,
                        blockedSlots = blocked,
                        homePage = 0,
                    )
                    if (plan.secondaryAppCount == 0) {
                        return@withLock DesktopSortApplyOutcome(
                            mode = DesktopSortMode.USAGE_FREQUENCY,
                            secondaryAppCount = 0,
                            changed = false,
                        )
                    }
                    if (currentSortMode == DesktopSortMode.CUSTOM) {
                        saveCustomSortBackup(profile, currentItems, currentFolderApps)
                    }
                    persistReconciled(plan.items, plan.folderApps, cols, rows, mode, blocked)
                    updatePreferences { it.copy(sortMode = DesktopSortMode.USAGE_FREQUENCY) }
                    DesktopSortApplyOutcome(
                        mode = DesktopSortMode.USAGE_FREQUENCY,
                        secondaryAppCount = plan.secondaryAppCount,
                        changed = plan.changed || currentSortMode != DesktopSortMode.USAGE_FREQUENCY,
                    )
                }
                DesktopSortMode.ICON_COLOR -> {
                    val plan = DesktopSortEngine.sortByIconColor(
                        items = currentItems,
                        folderApps = currentFolderApps,
                        appsByKey = appsByKey,
                        colorSignatures = colorSignatures,
                        usageMetrics = usageMetrics,
                        columns = cols,
                        rows = rows,
                        blockedSlots = blocked,
                        homePage = 0,
                    )
                    if (plan.secondaryAppCount == 0) {
                        return@withLock DesktopSortApplyOutcome(
                            mode = DesktopSortMode.ICON_COLOR,
                            secondaryAppCount = 0,
                            changed = false,
                        )
                    }
                    if (currentSortMode == DesktopSortMode.CUSTOM) {
                        saveCustomSortBackup(profile, currentItems, currentFolderApps)
                    }
                    persistReconciled(plan.items, plan.folderApps, cols, rows, mode, blocked)
                    updatePreferences { it.copy(sortMode = DesktopSortMode.ICON_COLOR) }
                    DesktopSortApplyOutcome(
                        mode = DesktopSortMode.ICON_COLOR,
                        colorPageCount = plan.colorPageCount,
                        overflowFolderCount = plan.overflowFolderCount,
                        secondaryAppCount = plan.secondaryAppCount,
                        changed = plan.changed || currentSortMode != DesktopSortMode.ICON_COLOR,
                    )
                }
            }
        }
    }

    suspend fun moveWorkspacePage(
        fromPage: Int,
        toPage: Int,
        totalPages: Int,
    ): PageMutationResult = withContext(ioDispatcher) {
        dbMutex.withLock {
            val (cols, rows) = _gridSpec.value
            val mode = _modeConfig.value
            val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
            val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
            val currentWidgetEntities = homeWidgetDao?.getHomeWidgetsOnce().orEmpty()
            val widgetBounds = currentWidgetEntities.map { it.toWidgetBounds() }

            val result = WorkspacePageManager.movePage(
                items = currentItems,
                widgets = widgetBounds,
                fromPage = fromPage,
                toPage = toPage,
                totalPages = totalPages,
                defaultHomePage = _launcherPreferences.value.defaultHomePage,
                columns = cols,
                rows = rows,
            )
            if (!result.changed) return@withLock result

            persistWorkspacePageMutation(
                currentItems = currentItems,
                currentFolderApps = currentFolderApps,
                currentWidgetEntities = currentWidgetEntities,
                result = result,
                cols = cols,
                rows = rows,
                mode = mode,
            )
            result
        }
    }

    suspend fun reorderWorkspacePage(
        fromPage: Int,
        toPage: Int,
        totalPages: Int,
    ): PageMutationResult = withContext(ioDispatcher) {
        dbMutex.withLock {
            val (cols, rows) = _gridSpec.value
            val mode = _modeConfig.value
            val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
            val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
            val currentWidgetEntities = homeWidgetDao?.getHomeWidgetsOnce().orEmpty()
            val widgetBounds = currentWidgetEntities.map { it.toWidgetBounds() }

            val result = WorkspacePageManager.reorderPage(
                items = currentItems,
                widgets = widgetBounds,
                fromPage = fromPage,
                toPage = toPage,
                totalPages = totalPages,
                defaultHomePage = _launcherPreferences.value.defaultHomePage,
                columns = cols,
                rows = rows,
                followDefaultHomePage = false,
            )
            if (!result.changed) return@withLock result

            persistWorkspacePageMutation(
                currentItems = currentItems,
                currentFolderApps = currentFolderApps,
                currentWidgetEntities = currentWidgetEntities,
                result = result,
                cols = cols,
                rows = rows,
                mode = mode,
            )
            result
        }
    }

    private suspend fun persistWorkspacePageMutation(
        currentItems: List<HomeItemRecord>,
        currentFolderApps: List<FolderAppRecord>,
        currentWidgetEntities: List<HomeWidgetEntity>,
        result: PageMutationResult,
        cols: Int,
        rows: Int,
        mode: WorkspaceModeConfig,
    ) {
        val widgetById = currentWidgetEntities.associateBy { it.appWidgetId }
        val updatedWidgetEntities = result.widgets.mapNotNull { bounds ->
            widgetById[bounds.appWidgetId]?.copy(
                page = bounds.page,
                row = bounds.row,
                col = bounds.col,
                spanX = bounds.spanX,
                spanY = bounds.spanY,
            )
        }
        val nextBlocked = if (mode.widgetsEnabled) {
            WorkspaceReconciler.occupiedWidgetSlots(result.widgets, cols, rows)
        } else {
            emptySet()
        }

        lateinit var reconciled: ReconciledWorkspace
        runAtomicTransaction {
            homeWidgetDao?.replaceAll(updatedWidgetEntities)
            reconciled = persistReconciled(result.items, currentFolderApps, cols, rows, mode, nextBlocked)
        }
        revertSortModeIfSecondaryEdited(
            beforeItems = currentItems,
            beforeFolderApps = currentFolderApps,
            afterItems = reconciled.items,
            afterFolderApps = reconciled.folderApps,
            profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
        )
        if (result.defaultHomePage != _launcherPreferences.value.defaultHomePage) {
            setDefaultHomePage(result.defaultHomePage)
        }
    }

    suspend fun deleteEmptyWorkspacePage(
        pageIndex: Int,
        totalPages: Int,
    ): DeletePageResult = withContext(ioDispatcher) {
        dbMutex.withLock {
            val (cols, rows) = _gridSpec.value
            val mode = _modeConfig.value
            val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
            val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
            val currentWidgetEntities = homeWidgetDao?.getHomeWidgetsOnce().orEmpty()
            val widgetById = currentWidgetEntities.associateBy { it.appWidgetId }
            val widgetBounds = currentWidgetEntities.map { it.toWidgetBounds() }

            val result = WorkspacePageManager.deleteEmptyPage(
                items = currentItems,
                widgets = widgetBounds,
                pageIndex = pageIndex,
                totalPages = totalPages,
                defaultHomePage = _launcherPreferences.value.defaultHomePage,
                columns = cols,
                rows = rows,
            )
            if (!result.deleted) return@withLock result

            val updatedWidgetEntities = result.widgets.mapNotNull { bounds ->
                widgetById[bounds.appWidgetId]?.copy(
                    page = bounds.page,
                    row = bounds.row,
                    col = bounds.col,
                    spanX = bounds.spanX,
                    spanY = bounds.spanY,
                )
            }
            val nextBlocked = if (mode.widgetsEnabled) {
                WorkspaceReconciler.occupiedWidgetSlots(result.widgets, cols, rows)
            } else {
                emptySet()
            }

            lateinit var reconciled: ReconciledWorkspace
            runAtomicTransaction {
                homeWidgetDao?.replaceAll(updatedWidgetEntities)
                reconciled = persistReconciled(result.items, currentFolderApps, cols, rows, mode, nextBlocked)
            }
            revertSortModeIfSecondaryEdited(
                beforeItems = currentItems,
                beforeFolderApps = currentFolderApps,
                afterItems = reconciled.items,
                afterFolderApps = reconciled.folderApps,
                profileKey = layoutProfileKey(mode.useDrawerMode, cols, rows),
            )
            if (result.defaultHomePage != _launcherPreferences.value.defaultHomePage) {
                setDefaultHomePage(result.defaultHomePage)
            }
            result
        }
    }

    suspend fun tidyWorkspacePage(
        pageIndex: Int,
        alignment: TidyAlignment = TidyAlignment.BOTTOM,
    ): Boolean = withContext(ioDispatcher) {
        dbMutex.withLock {
            val (cols, rows) = _gridSpec.value
            val mode = _modeConfig.value
            val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
            val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
            val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
            val tidiedItems = WorkspacePageManager.tidyPage(
                items = currentItems,
                pageIndex = pageIndex,
                columns = cols,
                rows = rows,
                blockedSlots = blocked,
                alignment = alignment,
            )
            if (tidiedItems == currentItems) return@withLock false
            persistReconciled(tidiedItems, currentFolderApps, cols, rows, mode, blocked)
            true
        }
    }

    suspend fun tidyWorkspacePageToggle(pageIndex: Int): TidyPageResult = withContext(ioDispatcher) {
        dbMutex.withLock {
            val (cols, rows) = _gridSpec.value
            val mode = _modeConfig.value
            val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
            val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
            val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }
            val result = WorkspacePageManager.tidyPageToggle(
                items = currentItems,
                pageIndex = pageIndex,
                columns = cols,
                rows = rows,
                blockedSlots = blocked,
            )
            if (result.changed) {
                persistReconciled(result.items, currentFolderApps, cols, rows, mode, blocked)
            }
            result
        }
    }

    suspend fun getAllLayoutSnapshots(): Map<String, Pair<List<HomeItemRecord>, List<FolderAppRecord>>> =
        withContext(ioDispatcher) {
            dbMutex.withLock {
                val files = layoutDir.listFiles { file -> file.isFile && file.extension == "layout" }.orEmpty()
                val result = LinkedHashMap<String, Pair<List<HomeItemRecord>, List<FolderAppRecord>>>(files.size)
                for (file in files) {
                    val snapshot = runCatching {
                        WorkspaceLayoutSnapshotCodec.deserialize(file.readText())
                    }.getOrNull() ?: continue
                    result[file.nameWithoutExtension] = snapshot
                }
                result
            }
        }

    suspend fun applyRestoredWorkspace(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        layoutSnapshots: Map<String, Pair<List<HomeItemRecord>, List<FolderAppRecord>>>,
        preferences: LauncherPreferences,
        hotseatKeys: List<ComponentKey?>,
        columns: Int,
        rows: Int,
        useDrawerMode: Boolean,
        autoAddNewApps: Boolean,
        widgetsEnabled: Boolean,
    ) = withContext(ioDispatcher) {
        val safeCols = columns.coerceIn(3, 6)
        val safeRows = rows.coerceIn(4, 7)
        val nextMode = WorkspaceModeConfig(
            useDrawerMode = useDrawerMode,
            autoAddNewApps = autoAddNewApps,
            widgetsEnabled = widgetsEnabled,
        )
        val targetProfile = layoutProfileKey(useDrawerMode, safeCols, safeRows)

        dbMutex.withLock {
            // Write active profile key BEFORE updating _gridSpec/_modeConfig so reconcileWithDatabase
            // never loads an older on-disk .layout file and overwrites the restored items.
            prefs.edit().putString(KEY_ACTIVE_LAYOUT_PROFILE, targetProfile).commit()
            for ((profileKey, pair) in layoutSnapshots) {
                val safeKey = profileKey.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                saveLayoutSnapshot(safeKey, pair.first, pair.second)
            }
            saveLayoutSnapshot(targetProfile, items, folderApps)

            _gridSpec.value = safeCols to safeRows
            _modeConfig.value = nextMode

            synchronized(prefsLock) {
                pendingPrefTransforms.clear()
                pendingHotseatTransforms.clear()
                prefsHydrated = true
                _launcherPreferences.value = preferences
                _hotseatKeys.value = List(HotseatSlotManager.APP_SLOT_COUNT) { idx ->
                    hotseatKeys.getOrNull(idx)
                }
            }
            prefsPersistMutex.withLock {
                savePreferences(preferences)
            }
            hotseatMutex.withLock {
                val activeKeys = appsRepository.apps.value.keys
                val sanitizedHotseat = if (activeKeys.isNotEmpty()) {
                    HotseatSlotManager.sanitize(_hotseatKeys.value, activeKeys)
                } else {
                    _hotseatKeys.value
                }
                _hotseatKeys.value = sanitizedHotseat
                saveHotseatKeys(sanitizedHotseat, markInitialized = true)
            }

            val blocked = currentBlockedWidgetSlots(safeCols, safeRows, widgetsEnabled)
            val activeMap = appsRepository.apps.value
            if (activeMap.isNotEmpty()) {
                persistReconciled(items, folderApps, safeCols, safeRows, nextMode, blocked)
            } else {
                dao.replaceAll(
                    items = items.map { it.toEntity() },
                    folderApps = folderApps.map { it.toEntity() },
                )
            }
        }
    }

    private suspend fun runAtomicTransaction(block: suspend () -> Unit) {
        val db = database
        if (db != null) {
            db.withTransaction { block() }
        } else {
            block()
        }
    }

    private fun HomeWidgetEntity.toWidgetBounds(): WidgetBounds = WidgetBounds(
        appWidgetId = appWidgetId,
        page = page,
        row = row,
        col = col,
        spanX = spanX,
        spanY = spanY,
    )

    private suspend fun currentBlockedWidgetSlots(
        cols: Int,
        rows: Int,
        widgetsEnabled: Boolean,
    ): Set<Triple<Int, Int, Int>> {
        if (!widgetsEnabled || homeWidgetDao == null) return emptySet()
        val bounds = homeWidgetDao.getHomeWidgetsOnce().map { hw ->
            WidgetBounds(
                appWidgetId = hw.appWidgetId,
                page = hw.page,
                row = hw.row,
                col = hw.col,
                spanX = hw.spanX,
                spanY = hw.spanY,
            )
        }
        return WorkspaceReconciler.occupiedWidgetSlots(bounds, cols, rows)
    }

    private suspend fun reconcileWithDatabase(
        activeApps: Map<ComponentKey, AppEntry>,
        cols: Int,
        rows: Int,
        mode: WorkspaceModeConfig,
    ) {
        dbMutex.withLock {
            val currentItems = dao.getHomeItemsOnce().map { it.toRecord() }
            val currentFolderApps = dao.getFolderAppsOnce().map { it.toRecord() }

            val desiredProfile = layoutProfileKey(mode.useDrawerMode, cols, rows)
            val previousProfile = prefs.getString(KEY_ACTIVE_LAYOUT_PROFILE, null)

            val (baseItems, baseFolderApps) = if (
                previousProfile != null && previousProfile != desiredProfile
            ) {
                saveLayoutSnapshot(previousProfile, currentItems, currentFolderApps)
                prefs.edit().putString(KEY_ACTIVE_LAYOUT_PROFILE, desiredProfile).apply()
                if (_launcherPreferences.value.sortMode != DesktopSortMode.CUSTOM) {
                    updatePreferences { it.copy(sortMode = DesktopSortMode.CUSTOM) }
                }
                loadLayoutSnapshot(desiredProfile) ?: (currentItems to currentFolderApps)
            } else {
                if (previousProfile == null) {
                    prefs.edit().putString(KEY_ACTIVE_LAYOUT_PROFILE, desiredProfile).apply()
                }
                currentItems to currentFolderApps
            }

            val blocked = currentBlockedWidgetSlots(cols, rows, mode.widgetsEnabled)
            val orderedKeys = activeApps.values
                .sortedBy { it.label.lowercase() }
                .map { it.key }
            val knownInitialized = prefs.getBoolean(KEY_KNOWN_APPS_INITIALIZED, false)
            val knownKeys = if (knownInitialized) loadKnownAppKeys() else emptySet()

            val reconciled = WorkspaceReconciler.reconcile(
                activeAppsOrdered = orderedKeys,
                existingItems = baseItems,
                existingFolderApps = baseFolderApps,
                columns = cols,
                rows = rows,
                blockedSlots = blocked,
                addAllMissingApps = !mode.useDrawerMode,
                autoAddNewApps = mode.autoAddNewApps,
                knownAppKeys = knownKeys,
            )

            if (reconciled.items != currentItems || reconciled.folderApps != currentFolderApps) {
                dao.replaceAll(
                    items = reconciled.items.map { it.toEntity() },
                    folderApps = reconciled.folderApps.map { it.toEntity() },
                )
            }
            saveLayoutSnapshot(desiredProfile, reconciled.items, reconciled.folderApps)
            saveKnownAppKeys(activeApps.keys)
        }
    }

    private suspend fun persistReconciled(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
        cols: Int,
        rows: Int,
        mode: WorkspaceModeConfig,
        blockedSlots: Set<Triple<Int, Int, Int>>,
    ): ReconciledWorkspace {
        val activeMap = appsRepository.apps.value
        val activeOrdered = activeMap.values
            .sortedBy { it.label.lowercase() }
            .map { it.key }
        val reconciled = WorkspaceReconciler.reconcile(
            activeAppsOrdered = activeOrdered,
            existingItems = items,
            existingFolderApps = folderApps,
            columns = cols,
            rows = rows,
            blockedSlots = blockedSlots,
            addAllMissingApps = !mode.useDrawerMode,
            autoAddNewApps = mode.autoAddNewApps,
            knownAppKeys = activeMap.keys,
        )
        dao.replaceAll(
            items = reconciled.items.map { it.toEntity() },
            folderApps = reconciled.folderApps.map { it.toEntity() },
        )
        val profile = layoutProfileKey(mode.useDrawerMode, cols, rows)
        prefs.edit().putString(KEY_ACTIVE_LAYOUT_PROFILE, profile).apply()
        saveLayoutSnapshot(profile, reconciled.items, reconciled.folderApps)
        if (activeMap.isNotEmpty()) {
            saveKnownAppKeys(activeMap.keys)
        }
        return reconciled
    }

    private fun revertSortModeIfSecondaryEdited(
        beforeItems: List<HomeItemRecord>,
        beforeFolderApps: List<FolderAppRecord>,
        afterItems: List<HomeItemRecord>,
        afterFolderApps: List<FolderAppRecord>,
        profileKey: String,
    ) {
        if (_launcherPreferences.value.sortMode == DesktopSortMode.CUSTOM) return
        val beforeSig = extractSecondarySignature(beforeItems, beforeFolderApps)
        val afterSig = extractSecondarySignature(afterItems, afterFolderApps)
        if (beforeSig != afterSig) {
            deleteCustomSortBackup(profileKey)
            updatePreferences { it.copy(sortMode = DesktopSortMode.CUSTOM) }
        }
    }

    private fun extractSecondarySignature(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>> {
        val secondaryItems = items.filter { it.page != 0 }
            .sortedWith(compareBy({ it.page }, { it.row }, { it.col }, { it.id }))
        val secondaryFolderIds = secondaryItems.mapNotNullTo(HashSet()) { item ->
            if (item.type == ItemType.FOLDER) item.id else null
        }
        val secondaryFolderApps = folderApps.filter { it.folderId in secondaryFolderIds }
            .sortedWith(compareBy({ it.folderId }, { it.position }, { it.key.storageKey }))
        return secondaryItems to secondaryFolderApps
    }

    private fun sanitizeHotseatKeys(activeKeys: Set<ComponentKey>) {
        val current = _hotseatKeys.value
        val sanitized = HotseatSlotManager.sanitize(current, activeKeys)
        if (sanitized != current) {
            _hotseatKeys.value = sanitized
            saveHotseatKeys(
                slots = sanitized,
                markInitialized = prefs.getBoolean(KEY_HOTSEAT_INITIALIZED, false),
            )
        }
    }

    private fun layoutProfileKey(useDrawerMode: Boolean, cols: Int, rows: Int): String {
        val modeTag = if (useDrawerMode) "drawer" else "minimal"
        return "${modeTag}_${cols}x${rows}"
    }

    private fun saveLayoutSnapshot(
        profileKey: String,
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ) {
        runCatching {
            val file = File(ensureLayoutDir(), "$profileKey.layout")
            file.writeText(WorkspaceLayoutSnapshotCodec.serialize(items, folderApps))
        }
    }

    private fun loadLayoutSnapshot(
        profileKey: String,
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>>? {
        val file = File(layoutDir, "$profileKey.layout")
        if (!file.exists()) return null
        return runCatching {
            WorkspaceLayoutSnapshotCodec.deserialize(file.readText())
        }.getOrNull()
    }

    private fun ensureCustomSortBackupDir(): File = customSortBackupDir.apply {
        if (!exists()) mkdirs()
    }

    private fun saveCustomSortBackup(
        profileKey: String,
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ) {
        runCatching {
            val file = File(ensureCustomSortBackupDir(), "$profileKey.layout")
            file.writeText(WorkspaceLayoutSnapshotCodec.serialize(items, folderApps))
        }
    }

    private fun loadCustomSortBackup(
        profileKey: String,
    ): Pair<List<HomeItemRecord>, List<FolderAppRecord>>? {
        val file = File(customSortBackupDir, "$profileKey.layout")
        if (!file.exists()) return null
        return runCatching {
            WorkspaceLayoutSnapshotCodec.deserialize(file.readText())
        }.getOrNull()
    }

    private fun deleteCustomSortBackup(profileKey: String) {
        runCatching {
            val file = File(customSortBackupDir, "$profileKey.layout")
            if (file.exists()) file.delete()
        }
    }

    private fun loadKnownAppKeys(): Set<ComponentKey> {
        val raw = prefs.getString(KEY_KNOWN_APP_KEYS, null) ?: return emptySet()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull(::parseComponentStorageKey)
            .toSet()
    }

    private fun saveKnownAppKeys(keys: Set<ComponentKey>) {
        val serialized = keys.joinToString(separator = "\n") { it.storageKey }
        prefs.edit()
            .putString(KEY_KNOWN_APP_KEYS, serialized)
            .putBoolean(KEY_KNOWN_APPS_INITIALIZED, true)
            .apply()
    }

    private fun loadHotseatKeys(): List<ComponentKey?> {
        val raw = prefs.getString(KEY_HOTSEAT_SLOTS, null)
            ?: return List(HotseatSlotManager.APP_SLOT_COUNT) { null }
        val lines = raw.split('\n')
        return List(HotseatSlotManager.APP_SLOT_COUNT) { idx ->
            lines.getOrNull(idx)?.takeIf { it.isNotBlank() }?.let(::parseComponentStorageKey)
        }
    }

    private fun saveHotseatKeys(slots: List<ComponentKey?>, markInitialized: Boolean) {
        val serialized = List(HotseatSlotManager.APP_SLOT_COUNT) { idx ->
            slots.getOrNull(idx)?.storageKey.orEmpty()
        }.joinToString(separator = "\n")
        prefs.edit()
            .putString(KEY_HOTSEAT_SLOTS, serialized)
            .putBoolean(KEY_HOTSEAT_INITIALIZED, markInitialized)
            .apply()
    }

    private fun HomeItemEntity.toRecord(): HomeItemRecord = HomeItemRecord(
        id = id,
        type = if (type == ItemType.FOLDER.name) ItemType.FOLDER else ItemType.APP,
        page = page,
        row = row,
        col = col,
        key = if (type == ItemType.APP.name) ComponentKey(packageName, className, userSerial) else null,
        folderTitle = folderTitle,
        sortOrder = sortOrder,
    )

    private fun FolderAppEntity.toRecord(): FolderAppRecord = FolderAppRecord(
        folderId = folderId,
        key = ComponentKey(packageName, className, userSerial),
        position = position,
    )

    private fun HomeItemRecord.toEntity(): HomeItemEntity = HomeItemEntity(
        id = id,
        type = type.name,
        page = page,
        row = row,
        col = col,
        packageName = key?.packageName.orEmpty(),
        className = key?.className.orEmpty(),
        userSerial = key?.userSerial ?: 0L,
        folderTitle = folderTitle,
        sortOrder = sortOrder,
    )

    private fun FolderAppRecord.toEntity(): FolderAppEntity = FolderAppEntity(
        folderId = folderId,
        packageName = key.packageName,
        className = key.className,
        userSerial = key.userSerial,
        position = position,
    )

    private fun savePreferences(p: LauncherPreferences) {
        prefs.edit()
            .putBoolean(KEY_HIDE_LABELS, p.hideLabels)
            .putBoolean(KEY_STANDARD_MOTION, p.preferStandardMotion)
            .putString(KEY_CLOCK_STYLE, p.clockStyle.name)
            .putString(KEY_ICON_SHAPE, p.iconShape.name)
            .putFloat(KEY_ICON_SCALE, p.iconScale)
            .putInt(KEY_DEFAULT_HOME_PAGE, p.defaultHomePage.coerceAtLeast(0))
            .putString(KEY_MINIMAL_GRID_PRESET, p.minimalGridPreset.name)
            .putString(KEY_DRAWER_GRID_PRESET, p.drawerGridPreset.name)
            .putFloat(KEY_CLOCK_OFFSET_X, p.clockOffsetX.let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f })
            .putFloat(KEY_CLOCK_OFFSET_Y, p.clockOffsetY.let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f })
            .putString(KEY_SORT_MODE, p.sortMode.name)
            .apply()
    }

    private fun loadPreferences(): LauncherPreferences = LauncherPreferences(
        hideLabels = prefs.getBoolean(KEY_HIDE_LABELS, false),
        preferStandardMotion = prefs.getBoolean(KEY_STANDARD_MOTION, false),
        clockStyle = runCatching {
            ClockStyleId.valueOf(prefs.getString(KEY_CLOCK_STYLE, ClockStyleId.HORIZON_PILL.name)!!)
        }.getOrDefault(ClockStyleId.HORIZON_PILL),
        iconShape = runCatching {
            ExpressiveIconShape.valueOf(prefs.getString(KEY_ICON_SHAPE, ExpressiveIconShape.SYSTEM_DEFAULT.name)!!)
        }.getOrDefault(ExpressiveIconShape.SYSTEM_DEFAULT),
        iconScale = prefs.getFloat(KEY_ICON_SCALE, 1.0f).coerceIn(0.8f, 1.2f),
        defaultHomePage = prefs.getInt(KEY_DEFAULT_HOME_PAGE, 0).coerceAtLeast(0),
        minimalGridPreset = DesktopGridPreset.fromNameOrNull(
            prefs.getString(KEY_MINIMAL_GRID_PRESET, null),
        ) ?: DesktopGridPreset.GRID_3X5,
        drawerGridPreset = DesktopGridPreset.fromNameOrNull(
            prefs.getString(KEY_DRAWER_GRID_PRESET, null),
        ) ?: DesktopGridPreset.GRID_4X5,
        clockOffsetX = prefs.getFloat(KEY_CLOCK_OFFSET_X, 0f).let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f },
        clockOffsetY = prefs.getFloat(KEY_CLOCK_OFFSET_Y, 0f).let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f },
        sortMode = DesktopSortMode.fromNameOrNull(
            prefs.getString(KEY_SORT_MODE, null),
        ) ?: DesktopSortMode.CUSTOM,
    )

    companion object {
        private const val PREFS_NAME = "decaf_launcher_prefs"
        private const val KEY_HIDE_LABELS = "hide_labels"
        private const val KEY_STANDARD_MOTION = "prefer_standard_motion"
        private const val KEY_CLOCK_STYLE = "clock_style"
        private const val KEY_ICON_SHAPE = "icon_shape"
        private const val KEY_ICON_SCALE = "icon_scale"
        private const val KEY_DEFAULT_HOME_PAGE = "default_home_page"
        private const val KEY_MINIMAL_GRID_PRESET = "minimal_grid_preset"
        private const val KEY_DRAWER_GRID_PRESET = "drawer_grid_preset"
        private const val KEY_CLOCK_OFFSET_X = "clock_offset_x"
        private const val KEY_CLOCK_OFFSET_Y = "clock_offset_y"
        private const val KEY_SORT_MODE = "desktop_sort_mode"
        private const val KEY_KNOWN_APP_KEYS = "known_app_keys_v1"
        private const val KEY_KNOWN_APPS_INITIALIZED = "known_apps_initialized_v1"
        private const val KEY_HOTSEAT_SLOTS = "hotseat_slots_v1"
        private const val KEY_HOTSEAT_INITIALIZED = "hotseat_initialized_v1"
        private const val KEY_ACTIVE_LAYOUT_PROFILE = "active_layout_profile_v1"

        internal fun buildWorkspaceStateFlow(
            homeItemsFlow: Flow<List<HomeItemEntity>>,
            folderAppsFlow: Flow<List<FolderAppEntity>>,
            activeAppsFlow: Flow<Map<ComponentKey, AppEntry>>,
            gridSpecFlow: Flow<Pair<Int, Int>>,
            scope: CoroutineScope,
            defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ): StateFlow<WorkspaceUiState> = combine(
            homeItemsFlow,
            folderAppsFlow,
            activeAppsFlow,
            gridSpecFlow,
        ) { items, folderApps, activeApps, (cols, rows) ->
            buildWorkspaceUiState(items, folderApps, activeApps, cols, rows)
        }
            .flowOn(defaultDispatcher)
            .stateIn(
                scope = scope,
                started = SharingStarted.Eagerly,
                initialValue = WorkspaceUiState(),
            )

        internal fun buildWorkspaceUiState(
            entities: List<HomeItemEntity>,
            folderAppEntities: List<FolderAppEntity>,
            activeApps: Map<ComponentKey, AppEntry>,
            cols: Int,
            rows: Int,
        ): WorkspaceUiState {
            val folderAppsGrouped = folderAppEntities
                .groupBy { it.folderId }

            val resolvedItems = ArrayList<WorkspaceCellItem>(entities.size)
            val folders = ArrayList<WorkspaceCellItem.FolderItem>()

            for (entity in entities) {
                if (entity.type == ItemType.FOLDER.name) {
                    val apps = folderAppsGrouped[entity.id].orEmpty().mapNotNull { fa ->
                        activeApps[ComponentKey(fa.packageName, fa.className, fa.userSerial)]
                    }
                    if (apps.isNotEmpty()) {
                        val folderItem = WorkspaceCellItem.FolderItem(
                            id = entity.id,
                            page = entity.page,
                            row = entity.row,
                            col = entity.col,
                            title = entity.folderTitle.ifBlank { "文件夹" },
                            apps = apps,
                        )
                        resolvedItems += folderItem
                        folders += folderItem
                    }
                } else {
                    val entry = activeApps[
                        ComponentKey(entity.packageName, entity.className, entity.userSerial),
                    ] ?: continue
                    resolvedItems += WorkspaceCellItem.AppItem(
                        id = entity.id,
                        page = entity.page,
                        row = entity.row,
                        col = entity.col,
                        entry = entry,
                    )
                }
            }

            var maxPage = 0
            for (item in resolvedItems) {
                if (item.page > maxPage) maxPage = item.page
            }
            val pageCount = maxOf(1, maxPage + 1)
            val buckets = Array(pageCount) { ArrayList<WorkspaceCellItem>() }
            for (item in resolvedItems) {
                if (item.page in 0 until pageCount) {
                    buckets[item.page].add(item)
                }
            }
            val pages = List(pageCount) { pageIdx -> buckets[pageIdx] }
            return WorkspaceUiState(
                pages = pages,
                folders = folders,
                columns = cols,
                rows = rows,
            )
        }
    }
}

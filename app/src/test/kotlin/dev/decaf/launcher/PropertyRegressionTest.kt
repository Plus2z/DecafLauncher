package dev.decaf.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import dev.decaf.launcher.core.blur.StackBlurEngine
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.apps.IconLoadCoordinator
import dev.decaf.launcher.core.data.apps.firstNonNullFromTiers
import dev.decaf.launcher.core.data.db.FeedCardType
import dev.decaf.launcher.core.data.db.NoteEntity
import dev.decaf.launcher.core.data.workspace.FolderAppRecord
import dev.decaf.launcher.core.data.workspace.HomeItemRecord
import dev.decaf.launcher.core.data.workspace.HotseatSlotManager
import dev.decaf.launcher.core.data.workspace.ItemType
import dev.decaf.launcher.core.data.workspace.WidgetBounds
import dev.decaf.launcher.core.data.workspace.WorkspaceLayoutSnapshotCodec
import dev.decaf.launcher.core.data.workspace.WorkspaceReconciler
import dev.decaf.launcher.core.feed.FeedCardRules
import dev.decaf.launcher.core.icons.AppFilterMap
import dev.decaf.launcher.core.search.SearchIndexEngine
import dev.decaf.launcher.core.search.SearchQueryMode
import dev.decaf.launcher.core.theme.ExpressiveIconShape
import dev.decaf.launcher.core.theme.HctColorEngine
import dev.decaf.launcher.core.theme.HctMood
import dev.decaf.launcher.core.wallpaper.ClockStyleId
import dev.decaf.launcher.core.wallpaper.WallpaperConfig
import dev.decaf.launcher.core.wallpaper.WallpaperCropMath
import dev.decaf.launcher.core.wallpaper.WallpaperMode
import dev.decaf.launcher.ui.customizer.CustomizerDraftState
import dev.decaf.launcher.ui.customizer.CustomizerSnapshot
import dev.decaf.launcher.ui.customizer.WallpaperSyncTarget
import dev.decaf.launcher.ui.feed.FeedResizeMath
import dev.decaf.launcher.ui.organizer.BatchOrganizerStateMachine
import dev.decaf.launcher.ui.settings.LauncherSettings
import dev.decaf.launcher.ui.settings.LauncherSettingsCodec
import dev.decaf.launcher.ui.workspace.GridGeometry
import com.materialkolor.hct.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

class PropertyRegressionTest {

    private inline fun forAll(
        trials: Int,
        baseSeed: Long,
        block: (trial: Int, rng: Random) -> Unit,
    ) {
        for (trial in 0 until trials) {
            val seed = baseSeed + trial * 0x9E3779B97F4A7C15UL.toLong()
            val rng = Random(seed)
            try {
                block(trial, rng)
            } catch (t: Throwable) {
                throw AssertionError("Property failed at trial=$trial seed=$seed: ${t.message}", t)
            }
        }
    }

    private fun key(id: Int): ComponentKey =
        ComponentKey("dev.pkg$id", "dev.pkg$id.MainActivity", (id % 3).toLong())

    private fun extractAllKeys(
        items: List<HomeItemRecord>,
        folderApps: List<FolderAppRecord>,
    ): Set<ComponentKey> {
        val result = HashSet<ComponentKey>()
        for (item in items) {
            if (item.type == ItemType.APP && item.key != null) {
                result.add(item.key)
            }
        }
        for (fa in folderApps) {
            result.add(fa.key)
        }
        return result
    }

    private fun randomNonOverlappingWidgets(
        rng: Random,
        columns: Int,
        rows: Int,
        maxWidgets: Int = 3,
    ): List<WidgetBounds> {
        val list = ArrayList<WidgetBounds>()
        val count = rng.nextInt(0, maxWidgets + 1)
        for (idx in 0 until count) {
            val page = rng.nextInt(0, 3)
            val minRow = WorkspaceReconciler.minRowForPage(page)
            if (minRow >= rows) continue
            val spanX = rng.nextInt(1, min(3, columns) + 1)
            val spanY = rng.nextInt(1, min(3, rows - minRow) + 1)
            val row = rng.nextInt(minRow, rows - spanY + 1)
            val col = rng.nextInt(0, columns - spanX + 1)
            val candidate = WidgetBounds(
                appWidgetId = 100 + idx,
                page = page,
                row = row,
                col = col,
                spanX = spanX,
                spanY = spanY,
            )
            if (WorkspaceReconciler.canPlaceWidget(candidate, columns, rows, list)) {
                list.add(candidate)
            }
        }
        return list
    }

    @Test
    fun prop_widgetAndAppSlotsNeverOverlapAcrossAllOps() {
        forAll(trials = 300, baseSeed = 101L) { _, rng ->
            val cols = rng.nextInt(3, 6)
            val rows = rng.nextInt(4, 7)
            val widgets = randomNonOverlappingWidgets(rng, cols, rows)
            val blocked = WorkspaceReconciler.occupiedWidgetSlots(widgets, cols, rows)

            val appCount = rng.nextInt(3, 18)
            val keys = (0 until appCount).map { key(it) }
            val existingItems = keys.mapIndexed { idx, k ->
                HomeItemRecord(
                    id = "app_${k.storageKey}",
                    type = ItemType.APP,
                    page = rng.nextInt(0, 2),
                    row = rng.nextInt(0, rows),
                    col = rng.nextInt(0, cols),
                    key = k,
                )
            }

            val reconciled = WorkspaceReconciler.reconcile(
                activeAppsOrdered = keys,
                existingItems = existingItems,
                existingFolderApps = emptyList(),
                columns = cols,
                rows = rows,
                blockedSlots = blocked,
            )

            assertEquals(keys.toSet(), extractAllKeys(reconciled.items, reconciled.folderApps))
            val occupiedSlots = HashSet<Triple<Int, Int, Int>>()
            for (item in reconciled.items) {
                val slot = Triple(item.page, item.row, item.col)
                assertTrue(WorkspaceReconciler.isValidSlot(item.page, item.row, item.col, cols, rows))
                assertFalse(slot in blocked)
                assertTrue(occupiedSlots.add(slot))
            }

            if (reconciled.items.size >= 2) {
                val dragged = reconciled.items[rng.nextInt(reconciled.items.size)]
                val targetPage = rng.nextInt(0, 2)
                val targetRow = rng.nextInt(0, rows)
                val targetCol = rng.nextInt(0, cols)
                val moved = WorkspaceReconciler.moveOrSwap(
                    items = reconciled.items,
                    draggedId = dragged.id,
                    targetPage = targetPage,
                    targetRow = targetRow,
                    targetCol = targetCol,
                    columns = cols,
                    rows = rows,
                    blockedSlots = blocked,
                )
                for (item in moved) {
                    val slot = Triple(item.page, item.row, item.col)
                    assertTrue(WorkspaceReconciler.isValidSlot(item.page, item.row, item.col, cols, rows))
                    assertFalse(slot in blocked)
                }

                val packKeys = keys.shuffled(rng).take(rng.nextInt(2, min(4, keys.size) + 1))
                val (batchedItems, batchedFolderApps) = WorkspaceReconciler.batchCreateFolder(
                    items = moved,
                    folderApps = reconciled.folderApps,
                    keys = packKeys,
                    targetPage = rng.nextInt(0, 2),
                    targetRow = rng.nextInt(0, rows),
                    targetCol = rng.nextInt(0, cols),
                    columns = cols,
                    rows = rows,
                    blockedSlots = blocked,
                )
                assertEquals(keys.toSet(), extractAllKeys(batchedItems, batchedFolderApps))
                for (item in batchedItems) {
                    assertFalse(Triple(item.page, item.row, item.col) in blocked)
                }
            }
        }
    }

    @Test
    fun prop_findBestWidgetPlacementValidAndDisjointFromWidgets() {
        forAll(trials = 300, baseSeed = 202L) { _, rng ->
            val cols = rng.nextInt(1, 6)
            val rows = rng.nextInt(1, 7)
            val existingWidgets = randomNonOverlappingWidgets(rng, cols, rows, maxWidgets = 4)
            val preferredPage = rng.nextInt(-1, 3)
            val spanX = rng.nextInt(1, cols + 2)
            val spanY = rng.nextInt(1, rows + 2)
            val occupiedByApps = (0 until rng.nextInt(0, 8)).mapTo(HashSet()) {
                Triple(rng.nextInt(0, 3), rng.nextInt(0, rows), rng.nextInt(0, cols))
            }

            val (p, r, c) = WorkspaceReconciler.findBestWidgetPlacement(
                preferredPage = preferredPage,
                rows = rows,
                columns = cols,
                spanX = spanX,
                spanY = spanY,
                existingWidgets = existingWidgets,
                occupiedByApps = occupiedByApps,
            )

            val placed = WidgetBounds(
                appWidgetId = 999,
                page = p,
                row = r,
                col = c,
                spanX = spanX.coerceIn(1, cols),
                spanY = spanY.coerceIn(1, rows),
            )
            assertTrue(p >= preferredPage.coerceAtLeast(0))
            assertTrue(
                WorkspaceReconciler.canPlaceWidget(
                    candidate = placed,
                    columns = cols,
                    rows = rows,
                    existingWidgets = existingWidgets,
                    checkApps = false,
                ),
            )
        }
    }

    @Test
    fun prop_drawerModeAutoAddAndKnownApps() {
        forAll(trials = 300, baseSeed = 303L) { _, rng ->
            val universe = (0 until 15).map { key(it) }
            val active = universe.filter { rng.nextBoolean() }.ifEmpty { listOf(universe.first()) }
            val known = active.filter { rng.nextBoolean() }.toSet()
            val homeSubset = active.filter { it in known && rng.nextBoolean() }
            val existingItems = homeSubset.mapIndexed { idx, k ->
                HomeItemRecord("app_${k.storageKey}", ItemType.APP, 0, 2 + idx / 4, idx % 4, k)
            }
            val addAllMissing = rng.nextBoolean()
            val autoAddNew = rng.nextBoolean()

            val result = WorkspaceReconciler.reconcile(
                activeAppsOrdered = active,
                existingItems = existingItems,
                existingFolderApps = emptyList(),
                columns = 4,
                rows = 5,
                addAllMissingApps = addAllMissing,
                autoAddNewApps = autoAddNew,
                knownAppKeys = known,
            )

            val resultKeys = extractAllKeys(result.items, result.folderApps)
            val activeSet = active.toSet()
            assertTrue(resultKeys.all { it in activeSet })
            for (k in homeSubset) {
                assertTrue(k in resultKeys)
            }
            for (k in active) {
                if (k !in homeSubset) {
                    val expectedPresent = addAllMissing || (autoAddNew && k !in known)
                    assertEquals(expectedPresent, k in resultKeys)
                }
            }
        }
    }

    @Test
    fun prop_customizerSyncTargetRollbackAndCommit() {
        forAll(trials = 300, baseSeed = 404L) { _, rng ->
            val initialConfig = WallpaperConfig(
                mode = WallpaperMode.entries[rng.nextInt(WallpaperMode.entries.size)],
                mood = HctMood.entries[rng.nextInt(HctMood.entries.size)],
                selectedSeedArgb = rng.nextInt() or (0xFF shl 24),
                syncToSystemWallpaper = true,
                syncLockScreen = rng.nextBoolean(),
            )
            val initialSnap = CustomizerSnapshot(
                wallpaperConfig = initialConfig,
                launcherPreferences = dev.decaf.launcher.core.data.workspace.LauncherPreferences(
                    clockStyle = ClockStyleId.entries[rng.nextInt(ClockStyleId.entries.size)],
                    iconShape = ExpressiveIconShape.entries[rng.nextInt(ExpressiveIconShape.entries.size)],
                ),
            )

            var state = CustomizerDraftState(initialSnap)
            val steps = rng.nextInt(1, 8)
            repeat(steps) {
                when (rng.nextInt(5)) {
                    0 -> {
                        val target = if (rng.nextBoolean()) WallpaperSyncTarget.HOME_ONLY else WallpaperSyncTarget.HOME_AND_LOCK
                        state = state.setSyncTarget(target)
                        assertTrue(state.draft.wallpaperConfig.syncToSystemWallpaper)
                        assertEquals(target == WallpaperSyncTarget.HOME_AND_LOCK, state.draft.wallpaperConfig.syncLockScreen)
                    }
                    1 -> state = state.stagePickedImage("content://media/${rng.nextInt(1000)}")
                    2 -> state = state.setMood(HctMood.entries[rng.nextInt(HctMood.entries.size)])
                    3 -> state = state.setClockStyle(ClockStyleId.entries[rng.nextInt(ClockStyleId.entries.size)])
                    4 -> state = state.setFixed64FrostedMask(rng.nextBoolean())
                }
            }

            val rolledBack = state.rollback()
            assertFalse(rolledBack.hasUnsavedChanges)
            assertEquals(initialSnap, rolledBack.draft)
            assertNull(rolledBack.draft.pendingPickedImageUri)

            val committed = state.commit()
            assertFalse(committed.nextState.hasUnsavedChanges)
            assertNull(committed.nextState.initial.pendingPickedImageUri)
        }
    }

    @Test
    fun prop_gridGeometryInverseScaleRoundTripAndBlockedSlots() {
        forAll(trials = 500, baseSeed = 505L) { _, rng ->
            val cols = rng.nextInt(3, 6)
            val rows = rng.nextInt(4, 7)
            val viewportW = rng.nextInt(720, 1441).toFloat()
            val viewportH = rng.nextInt(1400, 3201).toFloat()
            val leftPx = rng.nextDouble(16.0, 64.0).toFloat()
            val topPx = rng.nextDouble(120.0, 420.0).toFloat()
            val cellW = (viewportW - leftPx * 2f) / cols
            val cellH = (viewportH - topPx - 120f) / rows
            val scale = rng.nextDouble(0.45, 1.0).toFloat()

            val geom = GridGeometry(
                columns = cols,
                rows = rows,
                leftPx = leftPx,
                topPx = topPx,
                cellWidthPx = cellW,
                cellHeightPx = cellH,
                iconSizeDp = 52.dp,
            )

            val page = rng.nextInt(0, 3)
            val minRow = WorkspaceReconciler.minRowForPage(page)
            val row = rng.nextInt(minRow, rows)
            val col = rng.nextInt(0, cols)
            val layoutCenter = geom.slotCenter(row, col)

            val cx = viewportW * 0.5f
            val cy = viewportH * 0.5f
            val scaledRootPointer = Offset(
                x = cx + (layoutCenter.x - cx) * scale,
                y = cy + (layoutCenter.y - cy) * scale,
            )

            val mappedBack = geom.mapRootPointerToGridSpace(scaledRootPointer, viewportW, viewportH, scale)
            assertEquals(layoutCenter.x, mappedBack.x, 0.05f)
            assertEquals(layoutCenter.y, mappedBack.y, 0.05f)
            assertEquals(Triple(page, row, col), geom.hitTestSlot(page, mappedBack))
            assertNull(geom.hitTestSlot(page, mappedBack, blockedSlots = setOf(Triple(page, row, col))))
        }
    }

    @Test
    fun prop_homeWidgetCanPlaceExactEquivalence() {
        forAll(trials = 500, baseSeed = 606L) { _, rng ->
            val minRow = rng.nextInt(0, 3)
            val totalRows = rng.nextInt(4, 7)
            val totalCols = rng.nextInt(3, 6)
            val row = rng.nextInt(-1, totalRows + 1)
            val col = rng.nextInt(-1, totalCols + 1)
            val spanX = rng.nextInt(0, totalCols + 2)
            val spanY = rng.nextInt(0, totalRows + 2)
            val blocked = (0 until rng.nextInt(0, 6)).mapTo(HashSet()) {
                rng.nextInt(0, totalRows) to rng.nextInt(0, totalCols)
            }

            val actual = FeedResizeMath.canPlaceHomeWidget(row, col, spanX, spanY, minRow, totalRows, totalCols, blocked)
            val expected = spanX >= 1 &&
                spanY >= 1 &&
                row >= minRow &&
                col >= 0 &&
                row + spanY <= totalRows &&
                col + spanX <= totalCols &&
                (row until row + spanY).all { r -> (col until col + spanX).none { c -> (r to c) in blocked } }

            assertEquals(expected, actual)
        }
    }

    @Test
    fun prop_hotseatStabilityNoDuplicatesNoSiblingShift() {
        forAll(trials = 300, baseSeed = 707L) { _, rng ->
            val keys = (0 until 10).map { key(it) }
            var slots = HotseatSlotManager.initializeDefaultSlots(
                topFrequentKeys = keys.shuffled(rng).take(3),
                firstPageAppKeys = keys.shuffled(rng).take(4),
                allKeysOrdered = keys,
            )

            repeat(15) {
                val before = slots
                when (rng.nextInt(3)) {
                    0 -> {
                        val k = keys[rng.nextInt(keys.size)]
                        val pref = if (rng.nextBoolean()) rng.nextInt(4) else null
                        slots = HotseatSlotManager.pinApp(slots, k, pref)
                    }
                    1 -> {
                        val k = keys[rng.nextInt(keys.size)]
                        slots = HotseatSlotManager.unpinApp(slots, k)
                        for (idx in 0 until HotseatSlotManager.APP_SLOT_COUNT) {
                            if (before[idx] != k) {
                                assertEquals(before[idx], slots[idx])
                            } else {
                                assertNull(slots[idx])
                            }
                        }
                    }
                    2 -> {
                        val active = keys.filter { rng.nextBoolean() }.toSet()
                        slots = HotseatSlotManager.sanitize(slots, active)
                        for (idx in 0 until HotseatSlotManager.APP_SLOT_COUNT) {
                            val b = before[idx]
                            if (b != null && b in active) {
                                assertEquals(b, slots[idx])
                            } else {
                                assertNull(slots[idx])
                            }
                        }
                    }
                }
                assertEquals(HotseatSlotManager.APP_SLOT_COUNT, slots.size)
                val nonNull = slots.filterNotNull()
                assertEquals(nonNull.toSet().size, nonNull.size)
            }
        }
    }

    @Test
    fun prop_notePendingRemindersFilter() {
        forAll(trials = 300, baseSeed = 808L) { _, rng ->
            val now = 1_700_000_000_000L + rng.nextLong(0L, 1_000_000L)
            val notes = (0 until rng.nextInt(0, 16)).map { idx ->
                val content = when (rng.nextInt(4)) {
                    0 -> ""
                    1 -> "   \t\n "
                    else -> "Note $idx"
                }
                val reminder = when (rng.nextInt(4)) {
                    0 -> null
                    1 -> now - rng.nextLong(1L, 50_000L)
                    2 -> now
                    else -> now + rng.nextLong(1L, 50_000L)
                }
                NoteEntity("note_$idx", content, reminder, now, now)
            }
            val result = FeedCardRules.findPendingReminders(notes, now)
            val expectedIds = notes
                .filter { it.content.isNotBlank() && it.reminderEpochMs != null && it.reminderEpochMs > now }
                .map { it.id }
            assertEquals(expectedIds, result.map { it.id })
        }
    }

    @Test
    fun prop_layoutSnapshotCodecRoundTripWithSpecialChars() {
        val specialChars = arrayOf("|", "\\", "\n", "\r", "\\p", "中文", "🚀", " ", "a")
        forAll(trials = 300, baseSeed = 909L) { _, rng ->
            val items = ArrayList<HomeItemRecord>()
            val folderApps = ArrayList<FolderAppRecord>()
            val itemCount = rng.nextInt(0, 12)
            for (i in 0 until itemCount) {
                val isFolder = rng.nextBoolean()
                val title = buildString {
                    repeat(rng.nextInt(0, 6)) {
                        append(specialChars[rng.nextInt(specialChars.size)])
                    }
                }
                val id = if (isFolder) "folder_$i|x\\y" else "app_${key(i).storageKey}"
                items.add(
                    HomeItemRecord(
                        id = id,
                        type = if (isFolder) ItemType.FOLDER else ItemType.APP,
                        page = rng.nextInt(0, 4),
                        row = rng.nextInt(0, 5),
                        col = rng.nextInt(0, 5),
                        key = if (isFolder) null else key(i),
                        folderTitle = if (isFolder) title else "",
                        sortOrder = rng.nextInt(0, 20),
                    ),
                )
                if (isFolder) {
                    repeat(rng.nextInt(0, 4)) { pos ->
                        folderApps.add(FolderAppRecord(id, key(20 + i * 5 + pos), pos))
                    }
                }
            }

            val encoded = WorkspaceLayoutSnapshotCodec.serialize(items, folderApps)
            val (decodedItems, decodedFolderApps) = WorkspaceLayoutSnapshotCodec.deserialize(encoded)
            assertEquals(items, decodedItems)
            assertEquals(folderApps, decodedFolderApps)
        }
    }

    @Test
    fun prop_folderExtractAndMergeConservesKeys() {
        forAll(trials = 300, baseSeed = 1010L) { _, rng ->
            val srcSize = rng.nextInt(2, 6)
            val srcKeys = (0 until srcSize).map { key(it) }
            val extraKeys = (srcSize until srcSize + 3).map { key(it) }
            val allKeys = (srcKeys + extraKeys).toSet()

            val items = ArrayList<HomeItemRecord>()
            items.add(HomeItemRecord("folder_src", ItemType.FOLDER, 0, 2, 0, folderTitle = "Src"))
            val folderApps = ArrayList<FolderAppRecord>()
            srcKeys.forEachIndexed { idx, k -> folderApps.add(FolderAppRecord("folder_src", k, idx)) }

            val targetIsFolder = rng.nextBoolean() && extraKeys.size >= 2
            if (targetIsFolder) {
                items.add(HomeItemRecord("folder_dst", ItemType.FOLDER, 0, 2, 1, folderTitle = "Dst"))
                extraKeys.forEachIndexed { idx, k -> folderApps.add(FolderAppRecord("folder_dst", k, idx)) }
            } else {
                extraKeys.forEachIndexed { idx, k ->
                    items.add(HomeItemRecord("app_${k.storageKey}", ItemType.APP, 0, 2 + idx / 2, 1 + idx % 2, k))
                }
            }

            val pickedKey = srcKeys[rng.nextInt(srcKeys.size)]
            val (extItems, extFolderApps) = WorkspaceReconciler.extractFromFolder(
                items = items,
                folderApps = folderApps,
                folderId = "folder_src",
                extractedKey = pickedKey,
                targetPage = rng.nextInt(0, 2),
                targetRow = null,
                targetCol = null,
                columns = 3,
                rows = 5,
            )
            assertEquals(allKeys, extractAllKeys(extItems, extFolderApps))

            val targetItem = items.first { it.id != "folder_src" }
            val (mergedItems, mergedFolderApps) = WorkspaceReconciler.extractAndMerge(
                items = items,
                folderApps = folderApps,
                sourceFolderId = "folder_src",
                extractedKey = pickedKey,
                targetItemId = targetItem.id,
            )
            assertEquals(allKeys, extractAllKeys(mergedItems, mergedFolderApps))
        }
    }

    @Test
    fun prop_batchOrganizerKeyConservationAndZeroWidgetOverlap() {
        forAll(trials = 300, baseSeed = 1111L) { _, rng ->
            val cols = rng.nextInt(3, 6)
            val rows = rng.nextInt(4, 6)
            val widgets = randomNonOverlappingWidgets(rng, cols, rows, maxWidgets = 2)
            val blocked = WorkspaceReconciler.occupiedWidgetSlots(widgets, cols, rows)

            val keys = (0 until rng.nextInt(3, 12)).map { key(it) }
            val reconciled = WorkspaceReconciler.reconcile(
                activeAppsOrdered = keys,
                existingItems = emptyList(),
                existingFolderApps = emptyList(),
                columns = cols,
                rows = rows,
                blockedSlots = blocked,
            )
            val expectedKeys = keys.toSet()

            var session = BatchOrganizerStateMachine.enter(
                items = reconciled.items,
                folderApps = reconciled.folderApps,
                columns = cols,
                rows = rows,
                blockedSlots = blocked,
            )

            repeat(rng.nextInt(3, 15)) {
                when (rng.nextInt(4)) {
                    0 -> {
                        val k = keys[rng.nextInt(keys.size)]
                        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k, "App")
                    }
                    1 -> {
                        if (session.trayItems.isNotEmpty()) {
                            val t = session.trayItems[rng.nextInt(session.trayItems.size)]
                            session = BatchOrganizerStateMachine.releaseToSlot(
                                session = session,
                                appKey = t.key,
                                targetPage = rng.nextInt(0, 2),
                                targetRow = if (rng.nextBoolean()) rng.nextInt(0, rows) else null,
                                targetCol = if (rng.nextBoolean()) rng.nextInt(0, cols) else null,
                            )
                        }
                    }
                    2 -> {
                        val folders = session.items.filter { it.type == ItemType.FOLDER }
                        if (folders.isNotEmpty() && session.trayItems.isNotEmpty()) {
                            val f = folders[rng.nextInt(folders.size)]
                            val t = session.trayItems[rng.nextInt(session.trayItems.size)]
                            session = BatchOrganizerStateMachine.releaseToFolder(session, t.key, f.id)
                        }
                    }
                    3 -> {
                        if (session.trayItems.isNotEmpty()) {
                            session = BatchOrganizerStateMachine.packTrayIntoNewFolder(
                                session = session,
                                targetPage = rng.nextInt(0, 2),
                            )
                        }
                    }
                }
                val totalInState = extractAllKeys(session.items, session.folderApps) +
                    session.trayItems.map { it.key }.toSet()
                assertEquals(expectedKeys, totalInState)
                assertTrue(session.items.none { Triple(it.page, it.row, it.col) in blocked })
            }

            val exit = BatchOrganizerStateMachine.exitSafely(session)
            assertEquals(expectedKeys, extractAllKeys(exit.items, exit.folderApps))
            val usedSlots = HashSet<Triple<Int, Int, Int>>()
            for (item in exit.items) {
                val slot = Triple(item.page, item.row, item.col)
                assertTrue(WorkspaceReconciler.isValidSlot(item.page, item.row, item.col, cols, rows))
                assertFalse(slot in blocked)
                assertTrue(usedSlots.add(slot))
            }
        }
    }

    @Test
    fun prop_hctBottomPlateDeadZoneAndWcagSymmetryAndLutExactness() {
        val rng = Random(1212L)
        repeat(2000) { idx ->
            val argb = (rng.nextInt() and 0x00FFFFFF) or (0xFF shl 24)
            val argb2 = (rng.nextInt() and 0x00FFFFFF) or (0xFF shl 24)

            val lightPlate = HctColorEngine.computeBottomPlateColor(argb, HctMood.LIGHT_PAPER)
            val lightTone = Hct.fromInt(lightPlate).tone
            assertTrue("Trial $idx LIGHT tone=$lightTone", lightTone in 88.0..98.0)

            val darkPlate = HctColorEngine.computeBottomPlateColor(argb, HctMood.DARK_INK)
            val darkTone = Hct.fromInt(darkPlate).tone
            assertTrue("Trial $idx DARK tone=$darkTone", darkTone in 8.0..20.0)

            val boldPlate = HctColorEngine.computeBottomPlateColor(argb, HctMood.EXPRESSIVE_BOLD)
            val boldTone = Hct.fromInt(boldPlate).tone
            assertFalse("Trial $idx BOLD tone=$boldTone fell in dead zone", boldTone in 45.0..65.0)

            val c12 = HctColorEngine.wcagContrast(argb, argb2)
            val c21 = HctColorEngine.wcagContrast(argb2, argb)
            assertEquals(c12, c21, 1e-12)
            assertTrue(c12 in 1.0..21.0)

            val expectedLum = refRelativeLuminance(argb)
            assertEquals(expectedLum, HctColorEngine.relativeLuminance(argb), 1e-12)
        }

        forAll(trials = 100, baseSeed = 1213L) { _, pRng ->
            val pixels = IntArray(pRng.nextInt(1, 256)) { (pRng.nextInt() and 0x00FFFFFF) or (0xFF shl 24) }
            val actual = HctColorEngine.evaluatePixelArrayContrast(pixels)
            var wl = 0
            var bl = 0
            for (p in pixels) {
                if (HctColorEngine.wcagContrast(0xFFFFFFFF.toInt(), p) >= HctColorEngine.WCAG_LEGIBILITY_THRESHOLD) wl++
                if (HctColorEngine.wcagContrast(0xFF000000.toInt(), p) >= HctColorEngine.WCAG_LEGIBILITY_THRESHOLD) bl++
            }
            val wu = wl <= pixels.size - wl
            val bu = bl <= pixels.size - bl
            assertEquals(wu, actual.isExtremelyLight)
            assertEquals(bu, actual.isExtremelyDark)
            assertEquals(!wu, actual.preferLightForeground)
        }
    }

    private fun refRelativeLuminance(argb: Int): Double {
        fun lin(c: Double): Double = if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        return 0.2126 * lin(((argb ushr 16) and 0xFF) / 255.0) +
            0.7152 * lin(((argb ushr 8) and 0xFF) / 255.0) +
            0.0722 * lin((argb and 0xFF) / 255.0)
    }

    @Test
    fun prop_stackBlurMultiplyShiftExhaustiveAndConstantFieldAndNanSafety() {
        val maxSum = 255 * 225
        for (sum in 0..maxSum) {
            val fast = (sum * StackBlurEngine.DEFAULT_MUL_FACTOR) ushr StackBlurEngine.DEFAULT_MUL_SHIFT
            val exact = sum / 225
            assertEquals("Mismatch at sum=$sum", exact, fast)
        }

        val rng = Random(1313L)
        repeat(50) {
            val w = rng.nextInt(4, 36)
            val h = rng.nextInt(4, 36)
            val color = (rng.nextInt() and 0x00FFFFFF) or (0xFF shl 24)
            val pixels = IntArray(w * h) { color }
            StackBlurEngine.blurPixelsInPlace(pixels, w, h, radius = 14)
            for (p in pixels) {
                assertEquals(color, p)
            }
        }

        val edgeFloats = floatArrayOf(
            Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY,
            -10f, 0f, 0.001f, 0.36f, 0.44f, 0.52f, 1f, 10f,
        )
        for (f in edgeFloats) {
            val alpha = StackBlurEngine.computeSecondaryBlurAlpha(f)
            assertTrue(alpha in 0..255)
            val factor = StackBlurEngine.fixed64MaskAlphaFactor(f)
            assertTrue(factor.isFinite() && factor in 0f..1f)
        }
        assertEquals(0, StackBlurEngine.computeSecondaryBlurAlpha(Float.NaN))
        assertEquals(0, StackBlurEngine.computeSecondaryBlurAlpha(Float.POSITIVE_INFINITY))
        assertEquals(0f, StackBlurEngine.fixed64MaskAlphaFactor(Float.NaN), 0f)
        assertEquals(1f, StackBlurEngine.fixed64MaskAlphaFactor(Float.POSITIVE_INFINITY), 0f)
    }

    @Test
    fun prop_wallpaperCropBoundsAndInSampleSizePowerOfTwo() {
        forAll(trials = 500, baseSeed = 1414L) { _, rng ->
            val srcW = rng.nextInt(-10, 4096)
            val srcH = rng.nextInt(-10, 4096)
            val dstW = rng.nextInt(-10, 2000)
            val dstH = rng.nextInt(-10, 3000)
            val maxEdge = rng.nextInt(-5, 8192)

            val crop = WallpaperCropMath.computeCenterCropRect(srcW, srcH, dstW, dstH)
            if (srcW > 0 && srcH > 0 && dstW > 0 && dstH > 0) {
                assertTrue(crop.left >= 0)
                assertTrue(crop.top >= 0)
                assertTrue(crop.right <= srcW)
                assertTrue(crop.bottom <= srcH)
                assertTrue(crop.width >= 1 && crop.height >= 1)
            }

            val sample = WallpaperCropMath.computeInSampleSize(srcW, srcH, dstW, dstH, maxEdge)
            assertTrue(sample >= 1)
            assertEquals(0, sample and (sample - 1))
        }
    }

    @Test
    fun prop_searchRankingOrderAndHighlightBoundsIncludingTurkishI() {
        val samplePool = arrayOf(
            "WeChat 微信", "银行", "Google Chrome", "İnstagram", "İ",
            "PDFReader2", "高德地图", "哔哩哔哩", "App Beta", "12306", "Mi Home",
        )
        val engine = SearchIndexEngine()
        val entries = samplePool.mapIndexed { idx, label ->
            engine.indexEntry(key(idx), label)
        }

        val queries = arrayOf(
            "a", "w", "yh", "wx", "gc", "i", "İ", "2", "94", "4338", "247", "123", "we", "yin",
        )
        forAll(trials = 200, baseSeed = 1515L) { _, rng ->
            val q = queries[rng.nextInt(queries.size)]
            val mode = SearchQueryMode.entries[rng.nextInt(SearchQueryMode.entries.size)]
            val results = engine.search(q, entries, mode)
            for (i in 0 until results.lastIndex) {
                val a = results[i]
                val b = results[i + 1]
                val cmp = compareValuesBy(
                    a,
                    b,
                    { it.rank.priority },
                    { it.subScore },
                    { it.label.length },
                    { it.label.lowercase() },
                )
                assertTrue("Search order violation for q=$q between ${a.label} and ${b.label}", cmp <= 0)
            }
            for (hit in results) {
                var prevLast = -1
                for (range in hit.highlightRanges) {
                    assertTrue(range.first >= 0)
                    assertTrue(range.first <= range.last)
                    assertTrue("Out-of-bounds range $range on '${hit.label}'", range.last < hit.label.length)
                    assertTrue(range.first > prevLast)
                    prevLast = range.last
                }
            }
        }
    }

    @Test
    fun prop_settingsNormalizedIdempotentAndCodecRoundTrip() {
        forAll(trials = 500, baseSeed = 1616L) { _, rng ->
            val city = when (rng.nextInt(5)) {
                0 -> ""
                1 -> "   \t "
                2 -> " ".repeat(5) + "A".repeat(63) + "   "
                3 -> "上海\\北京\n深圳\r"
                else -> "City_${rng.nextInt(1000)}"
            }
            val actions = dev.decaf.launcher.ui.settings.GestureAction.entries
            val raw = LauncherSettings(
                enableMinusOneFeed = rng.nextBoolean(),
                swipeUpAction = actions[rng.nextInt(actions.size)],
                swipeDownAction = actions[rng.nextInt(actions.size)],
                doubleTapAction = actions[rng.nextInt(actions.size)],
                pinchOutAction = actions[rng.nextInt(actions.size)],
                homePressAction = actions[rng.nextInt(actions.size)],
                enableWidgets = rng.nextBoolean(),
                allowRotation = rng.nextBoolean(),
                useDrawerMode = rng.nextBoolean(),
                hideLabels = rng.nextBoolean(),
                autoAddNewApps = rng.nextBoolean(),
                preferStandardMotion = rng.nextBoolean(),
                weatherEnabled = rng.nextBoolean(),
                weatherCity = city,
            )
            val norm1 = raw.normalized()
            val norm2 = norm1.normalized()
            assertEquals(norm1, norm2)
            assertTrue(norm1.weatherCity.isNotBlank())
            assertTrue(norm1.weatherCity.length <= LauncherSettings.MAX_CITY_LENGTH)

            val roundTrip = LauncherSettingsCodec.deserialize(LauncherSettingsCodec.serialize(raw))
            assertEquals(norm1, roundTrip)
        }
    }

    @Test
    fun prop_reconcileIdempotentAndTerminatesOnNonPositiveDims() {
        forAll(trials = 200, baseSeed = 1717L) { _, rng ->
            val keys = (0 until rng.nextInt(1, 10)).map { key(it) }
            val cols = rng.nextInt(-1, 6)
            val rows = rng.nextInt(-1, 6)

            val r1 = WorkspaceReconciler.reconcile(
                activeAppsOrdered = keys,
                existingItems = emptyList(),
                existingFolderApps = emptyList(),
                columns = cols,
                rows = rows,
            )
            val r2 = WorkspaceReconciler.reconcile(
                activeAppsOrdered = keys,
                existingItems = r1.items,
                existingFolderApps = r1.folderApps,
                columns = cols,
                rows = rows,
            )
            assertEquals(r1, r2)
        }
    }

    @Test
    fun prop_moveOrSwapNeverMovesOccupantToInvalidOrBlockedSlot() {
        forAll(trials = 300, baseSeed = 1818L) { _, rng ->
            val blocked = setOf(Triple(0, 2, 0), Triple(0, 2, 1))
            val k1 = key(1)
            val k2 = key(2)
            val items = listOf(
                HomeItemRecord("app_1", ItemType.APP, page = 0, row = 2, col = 0, key = k1),
                HomeItemRecord("app_2", ItemType.APP, page = 0, row = 2, col = 2, key = k2),
            )
            val targetCol = if (rng.nextBoolean()) 2 else 1
            val targetRow = if (rng.nextBoolean()) 2 else 3
            val moved = WorkspaceReconciler.moveOrSwap(
                items = items,
                draggedId = "app_1",
                targetPage = 0,
                targetRow = targetRow,
                targetCol = targetCol,
                columns = 3,
                rows = 5,
                blockedSlots = blocked,
            )
            val occupied = HashSet<Triple<Int, Int, Int>>()
            for (item in moved) {
                val slot = Triple(item.page, item.row, item.col)
                assertTrue(WorkspaceReconciler.isValidSlot(item.page, item.row, item.col, 3, 5))
                if (Triple(0, targetRow, targetCol) !in blocked) {
                    if (item.id == "app_2") {
                        assertFalse("Occupant must not swap into blocked origin slot", slot in blocked)
                    }
                }
                assertTrue(occupied.add(slot))
            }
        }
    }

    @Test
    fun prop_mergeAndIconPackEdgeCasesHold() {
        val k1 = key(1)
        val items = listOf(
            HomeItemRecord("item_a", ItemType.APP, 0, 2, 0, k1),
            HomeItemRecord("item_b", ItemType.APP, 0, 2, 1, k1),
        )
        val (mergedItems, mergedFolderApps) = WorkspaceReconciler.mergeIntoFolder(
            items = items,
            folderApps = emptyList(),
            draggedItemId = "item_a",
            targetItemId = "item_b",
        )
        assertEquals(items, mergedItems)
        assertTrue(mergedFolderApps.isEmpty())

        assertNull(AppFilterMap.normalizeComponent("com.example", "."))
        assertEquals("com.example/com.example.Main", AppFilterMap.normalizeComponent("com.example", ".Main"))

        for (type in FeedCardType.entries) {
            val hNan = FeedCardRules.clampHeight(Float.NaN, type)
            val hInf = FeedCardRules.clampHeight(Float.POSITIVE_INFINITY, type)
            assertTrue(hNan.isFinite() && hNan == FeedCardRules.minHeightFor(type))
            assertTrue(hInf.isFinite() && hInf == FeedCardRules.MAX_CARD_HEIGHT_DP)
        }
    }

    @Test
    fun counterexample_checkerboardPixelsAreSimultaneouslyExtremelyLightAndDark() {
        val checkerboard = IntArray(64) { idx ->
            if (idx % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        }
        val result = HctColorEngine.evaluatePixelArrayContrast(checkerboard)
        assertTrue(result.isExtremelyLight)
        assertTrue(result.isExtremelyDark)
    }

    @Test
    fun regression_batchOrganizerCollectAllFromTwoAppFolderRestoresFolder() {
        val k1 = key(1)
        val k2 = key(2)
        val initialItems = listOf(
            HomeItemRecord("folder_1", ItemType.FOLDER, page = 0, row = 2, col = 0, folderTitle = "KeepMe"),
        )
        val initialFolderApps = listOf(
            FolderAppRecord("folder_1", k1, 0),
            FolderAppRecord("folder_1", k2, 1),
        )
        var session = BatchOrganizerStateMachine.enter(initialItems, initialFolderApps, columns = 3, rows = 5)
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k1, "One")
        session = BatchOrganizerStateMachine.collectFromWorkspace(session, k2, "Two")
        val exit = BatchOrganizerStateMachine.exitSafely(session)

        assertEquals(setOf(k1, k2), extractAllKeys(exit.items, exit.folderApps))
        val restoredFolder = exit.items.single()
        assertEquals(ItemType.FOLDER, restoredFolder.type)
        assertEquals("folder_1", restoredFolder.id)
        assertEquals("KeepMe", restoredFolder.folderTitle)
        assertEquals(Triple(0, 2, 0), Triple(restoredFolder.page, restoredFolder.row, restoredFolder.col))
    }

    @Test
    fun iconLoadCoordinator_coalescesConcurrentLoads() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val coordinator = IconLoadCoordinator<String, String>(maxEntries = 16)
            val invocations = AtomicInteger(0)
            val gate = CompletableDeferred<Unit>()

            val jobs = (1..12).map {
                async(Dispatchers.Default) {
                    coordinator.getOrLoad("app_a", scope, Dispatchers.Default) {
                        invocations.incrementAndGet()
                        gate.await()
                        "bitmap_a"
                    }
                }
            }
            delay(40)
            gate.complete(Unit)
            val results = jobs.awaitAll()
            assertEquals(1, invocations.get())
            assertTrue(results.all { it == "bitmap_a" })
            assertEquals("bitmap_a", coordinator.getCached("app_a"))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun iconLoadCoordinator_callerCancellationDoesNotDropSharedLoad() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val coordinator = IconLoadCoordinator<String, String>(maxEntries = 16)
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()

            val caller1 = async {
                coordinator.getOrLoad("app_b", scope, Dispatchers.Default) {
                    started.complete(Unit)
                    gate.await()
                    "bitmap_b"
                }
            }
            started.await()
            caller1.cancel()
            gate.complete(Unit)

            val result2 = coordinator.getOrLoad("app_b", scope, Dispatchers.Default) {
                "fallback_should_not_run"
            }
            assertEquals("bitmap_b", result2)
            assertEquals("bitmap_b", coordinator.getCached("app_b"))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun iconLoadCoordinator_invalidatePreventsStaleWriteAndReloadsFresh() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val coordinator = IconLoadCoordinator<String, String>(maxEntries = 16)
            val gen1Started = CompletableDeferred<Unit>()
            val gen1Release = CompletableDeferred<Unit>()
            val loaderCompletedAfterInvalidate = CompletableDeferred<Unit>()
            val invocation = AtomicInteger(0)

            val gen1Call = async {
                coordinator.getOrLoad("app_c", scope, Dispatchers.Default) {
                    val attempt = invocation.incrementAndGet()
                    if (attempt == 1) {
                        withContext(NonCancellable) {
                            gen1Started.complete(Unit)
                            gen1Release.await()
                            loaderCompletedAfterInvalidate.complete(Unit)
                            "stale_v1"
                        }
                    } else {
                        "fresh_v2"
                    }
                }
            }
            gen1Started.await()
            val revBefore = coordinator.revision.value
            coordinator.invalidate()
            assertEquals(revBefore + 1L, coordinator.revision.value)
            assertNull(coordinator.getCached("app_c"))

            gen1Release.complete(Unit)
            loaderCompletedAfterInvalidate.await()
            delay(20)
            val fromCall1 = gen1Call.await()
            assertEquals("fresh_v2", fromCall1)
            assertEquals("fresh_v2", coordinator.getCached("app_c"))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun iconLoadCoordinator_notifyDataReadyKeepsCacheAndNullIsNeverCached() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val coordinator = IconLoadCoordinator<String, String>(maxEntries = 16)
            val initial = coordinator.getOrLoad("transient", scope, Dispatchers.Default) { null }
            assertNull(initial)
            assertNull(coordinator.getCached("transient"))

            val warm = coordinator.getOrLoad("stable", scope, Dispatchers.Default) { "cached_stable" }
            assertEquals("cached_stable", warm)

            val revBefore = coordinator.revision.value
            coordinator.notifyDataReady()
            assertEquals(revBefore + 1L, coordinator.revision.value)
            assertEquals("cached_stable", coordinator.getCached("stable"))

            val recovered = coordinator.getOrLoad("transient", scope, Dispatchers.Default) { "recovered_val" }
            assertEquals("recovered_val", recovered)
            assertEquals("recovered_val", coordinator.getCached("transient"))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun firstNonNullFromTiers_skipsFailuresAndNulls() {
        val skippedNull = AtomicInteger(0)
        val skippedThrow = AtomicInteger(0)
        val result = firstNonNullFromTiers(
            listOf(
                {
                    skippedNull.incrementAndGet()
                    null
                },
                {
                    skippedThrow.incrementAndGet()
                    error("transient binder failure")
                },
                { "tier3_ok" },
                { "tier4_unused" },
            ),
        )
        assertEquals("tier3_ok", result)
        assertEquals(1, skippedNull.get())
        assertEquals(1, skippedThrow.get())

        val allFail = firstNonNullFromTiers<String>(
            listOf(
                { null },
                { throw IllegalStateException("boom") },
            ),
        )
        assertNull(allFail)
    }

    @Test
    fun prop_iconLoadCoordinatorMonotonicRevisionAndNeverCachesNull() = runBlocking {
        forAll(trials = 60, baseSeed = 2026L) { _, rng ->
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val coordinator = IconLoadCoordinator<String, String>(maxEntries = 8)
                val keys = Array(12) { idx -> "k_$idx" }
                var lastRev = coordinator.revision.value

                repeat(25) { step ->
                    val k = keys[rng.nextInt(keys.size)]
                    when (rng.nextInt(4)) {
                        0, 1 -> {
                            val returnNull = rng.nextInt(4) == 0
                            val shouldThrow = !returnNull && rng.nextInt(5) == 0
                            val expectedVal = "val_${k}_$step"
                            val res = coordinator.getOrLoad(k, scope, Dispatchers.Default) {
                                if (shouldThrow) throw IllegalStateException("transient")
                                if (returnNull) null else expectedVal
                            }
                            if (res != null) {
                                assertTrue(res.startsWith("val_${k}_"))
                            }
                        }
                        2 -> {
                            coordinator.invalidate()
                            for (probe in keys) {
                                assertNull(coordinator.getCached(probe))
                            }
                        }
                        3 -> {
                            coordinator.notifyDataReady()
                        }
                    }
                    val currentRev = coordinator.revision.value
                    assertTrue("Revision decreased: $lastRev -> $currentRev", currentRev >= lastRev)
                    lastRev = currentRev
                }
            } finally {
                scope.cancel()
            }
        }
    }
}

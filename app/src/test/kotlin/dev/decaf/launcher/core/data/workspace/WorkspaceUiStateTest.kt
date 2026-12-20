package dev.decaf.launcher.core.data.workspace

import android.os.UserHandle
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.db.FolderAppEntity
import dev.decaf.launcher.core.data.db.HomeItemEntity
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sun.misc.Unsafe
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class WorkspaceUiStateTest {

    private fun testUserHandle(): UserHandle {
        val field = Unsafe::class.java.getDeclaredField("theUnsafe")
        field.isAccessible = true
        val unsafe = field.get(null) as Unsafe
        return unsafe.allocateInstance(UserHandle::class.java) as UserHandle
    }

    private fun makeApp(pkg: String, label: String, userHandle: UserHandle): AppEntry {
        val key = ComponentKey(pkg, "$pkg.Main", 0L)
        return AppEntry(
            key = key,
            label = label,
            userHandle = userHandle,
            isWorkOrManagedProfile = false,
        )
    }

    @Test
    fun `buildWorkspaceUiState preserves page buckets and SQL-ordered folder apps`() {
        val userHandle = testUserHandle()
        val appA = makeApp("com.test.a", "Alpha", userHandle)
        val appB = makeApp("com.test.b", "Beta", userHandle)
        val appC = makeApp("com.test.c", "Gamma", userHandle)
        val appD = makeApp("com.test.d", "Delta", userHandle)
        val activeApps = mapOf(
            appA.key to appA,
            appB.key to appB,
            appC.key to appC,
            appD.key to appD,
        )

        val entities = listOf(
            HomeItemEntity(
                id = "app_a",
                type = ItemType.APP.name,
                page = 0,
                row = 0,
                col = 0,
                packageName = appA.key.packageName,
                className = appA.key.className,
                userSerial = 0L,
            ),
            HomeItemEntity(
                id = "folder_1",
                type = ItemType.FOLDER.name,
                page = 0,
                row = 0,
                col = 1,
                folderTitle = "Tools",
            ),
            HomeItemEntity(
                id = "folder_empty",
                type = ItemType.FOLDER.name,
                page = 1,
                row = 0,
                col = 0,
                folderTitle = "Empty",
            ),
            HomeItemEntity(
                id = "app_missing",
                type = ItemType.APP.name,
                page = 1,
                row = 0,
                col = 1,
                packageName = "com.test.removed",
                className = "com.test.removed.Main",
                userSerial = 0L,
            ),
            HomeItemEntity(
                id = "app_d",
                type = ItemType.APP.name,
                page = 2,
                row = 1,
                col = 2,
                packageName = appD.key.packageName,
                className = appD.key.className,
                userSerial = 0L,
            ),
        )

        val folderAppsOrderedBySql = listOf(
            FolderAppEntity("folder_1", appC.key.packageName, appC.key.className, 0L, position = 0),
            FolderAppEntity("folder_1", appB.key.packageName, appB.key.className, 0L, position = 1),
        )

        val uiState = WorkspaceRepository.buildWorkspaceUiState(
            entities = entities,
            folderAppEntities = folderAppsOrderedBySql,
            activeApps = activeApps,
            cols = 4,
            rows = 5,
        )

        assertEquals(4, uiState.columns)
        assertEquals(5, uiState.rows)
        assertEquals(3, uiState.pages.size)
        assertEquals(2, uiState.pages[0].size)
        assertTrue(uiState.pages[1].isEmpty())
        assertEquals(1, uiState.pages[2].size)

        assertEquals(1, uiState.folders.size)
        val folder = uiState.folders.first()
        assertEquals("Tools", folder.title)
        assertEquals(listOf(appC, appB), folder.apps)
    }

    @Test
    fun `workspaceState flow maps state off the caller thread via defaultDispatcher`() = runBlocking {
        val callerThreadName = Thread.currentThread().name
        val workerExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "workspace-default-worker")
        }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        try {
            val userHandle = testUserHandle()
            val appA = makeApp("com.test.a", "Alpha", userHandle)
            val observedMappingThread = AtomicReference<String>()

            val homeItemsFlow = MutableStateFlow(
                listOf(
                    HomeItemEntity(
                        id = "app_a",
                        type = ItemType.APP.name,
                        page = 0,
                        row = 0,
                        col = 0,
                        packageName = appA.key.packageName,
                        className = appA.key.className,
                        userSerial = 0L,
                    ),
                ),
            )
            val folderAppsFlow = MutableStateFlow(emptyList<FolderAppEntity>())
            val activeAppsFlow = MutableStateFlow(mapOf(appA.key to appA))
            val gridSpecFlow = kotlinx.coroutines.flow.flow {
                observedMappingThread.set(Thread.currentThread().name)
                emit(4 to 5)
            }

            val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined)
            try {
                val stateFlow = WorkspaceRepository.buildWorkspaceStateFlow(
                    homeItemsFlow = homeItemsFlow,
                    folderAppsFlow = folderAppsFlow,
                    activeAppsFlow = activeAppsFlow,
                    gridSpecFlow = gridSpecFlow,
                    scope = scope,
                    defaultDispatcher = workerDispatcher,
                )

                val mapped = stateFlow.first { it.pages.firstOrNull()?.isNotEmpty() == true }
                assertEquals(1, mapped.pages[0].size)
                assertTrue(observedMappingThread.get().startsWith("workspace-default-worker"))
                assertNotEquals(callerThreadName, observedMappingThread.get())
            } finally {
                scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
            }
        } finally {
            workerExecutor.shutdownNow()
        }
    }
}

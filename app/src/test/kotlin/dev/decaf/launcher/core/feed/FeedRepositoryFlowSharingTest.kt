package dev.decaf.launcher.core.feed

import android.os.UserHandle
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.db.AppLaunchStatEntity
import dev.decaf.launcher.core.data.db.FeedCardEntity
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.core.data.db.NoteEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import sun.misc.Unsafe
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
class FeedRepositoryFlowSharingTest {

    private fun testUserHandle(): UserHandle {
        val field = Unsafe::class.java.getDeclaredField("theUnsafe")
        field.isAccessible = true
        val unsafe = field.get(null) as Unsafe
        return unsafe.allocateInstance(UserHandle::class.java) as UserHandle
    }

    @Test
    fun `room flows do not start until a collector subscribes`() = runTest {
        val cardsSubCount = AtomicInteger(0)
        val notesSubCount = AtomicInteger(0)
        val statsSubCount = AtomicInteger(0)
        val widgetsSubCount = AtomicInteger(0)

        val userHandle = testUserHandle()
        val key = ComponentKey("com.test.app", "com.test.app.Main", 0L)
        val entry = AppEntry(key, "TestApp", userHandle, false)

        val cardsSource = MutableStateFlow(
            listOf(FeedCardEntity("c1", "NOTE", 0, 148f, noteId = "n1")),
        ).onStart { cardsSubCount.incrementAndGet() }

        val notesSource = MutableStateFlow(
            listOf(NoteEntity("n1", "Hello", null, 1L, 1L)),
        ).onStart { notesSubCount.incrementAndGet() }

        val statsSource = MutableStateFlow(
            listOf(AppLaunchStatEntity(key.storageKey, key.packageName, key.className, 0L, 5, 100L)),
        ).onStart { statsSubCount.incrementAndGet() }

        val widgetsSource = MutableStateFlow(
            listOf(HomeWidgetEntity(42, 0, 0, 0, 2, 2, "com.w", "com.w.P")),
        ).onStart { widgetsSubCount.incrementAndGet() }

        val activeAppsSource = MutableStateFlow(mapOf(key to entry))

        val flows = FeedRepository.buildFeedStateFlows(
            feedCardsFlow = cardsSource,
            notesFlow = notesSource,
            topLaunchStatsFlow = statsSource,
            homeWidgetsFlow = widgetsSource,
            activeAppsFlow = activeAppsSource,
            scope = backgroundScope,
            defaultDispatcher = Dispatchers.Unconfined,
        )

        advanceUntilIdle()

        assertEquals(0, cardsSubCount.get())
        assertEquals(0, notesSubCount.get())
        assertEquals(0, statsSubCount.get())
        assertEquals(0, widgetsSubCount.get())

        val cards = flows.cards.first { it.isNotEmpty() }
        assertEquals(1, cards.size)
        assertEquals(1, cardsSubCount.get())
        assertEquals(0, notesSubCount.get())
        assertEquals(0, statsSubCount.get())
        assertEquals(0, widgetsSubCount.get())

        val notes = flows.notesById.first { it.isNotEmpty() }
        assertEquals("Hello", notes["n1"]?.content)
        assertEquals(1, notesSubCount.get())

        val frequentApps = flows.topFrequentApps.first { it.isNotEmpty() }
        assertEquals(listOf(entry), frequentApps)
        assertEquals(1, statsSubCount.get())

        val widgets = flows.homeWidgets.first { it.isNotEmpty() }
        assertEquals(1, widgets.size)
        assertEquals(1, widgetsSubCount.get())
    }

    @Test
    fun `notesById and topFrequentApps execute mapping on defaultDispatcher`() = runBlocking {
        val callerThread = Thread.currentThread().name
        val workerExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "feed-default-worker")
        }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        try {
            val notesThread = AtomicReference<String>()
            val frequentThread = AtomicReference<String>()
            val userHandle = testUserHandle()
            val key = ComponentKey("com.test.app", "com.test.app.Main", 0L)
            val entry = AppEntry(key, "TestApp", userHandle, false)

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val flows = FeedRepository.buildFeedStateFlows(
                    feedCardsFlow = MutableStateFlow(emptyList()),
                    notesFlow = flow {
                        notesThread.set(Thread.currentThread().name)
                        emit(listOf(NoteEntity("n1", "Note", null, 1L, 1L)))
                    },
                    topLaunchStatsFlow = MutableStateFlow(
                        listOf(AppLaunchStatEntity(key.storageKey, key.packageName, key.className, 0L, 3, 100L)),
                    ),
                    homeWidgetsFlow = MutableStateFlow(emptyList()),
                    activeAppsFlow = flow {
                        frequentThread.set(Thread.currentThread().name)
                        emit(mapOf(key to entry))
                    },
                    scope = scope,
                    defaultDispatcher = workerDispatcher,
                )

                val notes = flows.notesById.first { it.isNotEmpty() }
                assertEquals("Note", notes["n1"]?.content)
                assertTrue(notesThread.get().startsWith("feed-default-worker"))
                assertNotEquals(callerThread, notesThread.get())

                val frequent = flows.topFrequentApps.first { it.isNotEmpty() }
                assertEquals(listOf(entry), frequent)
                assertTrue(frequentThread.get().startsWith("feed-default-worker"))
                assertNotEquals(callerThread, frequentThread.get())
            } finally {
                scope.coroutineContext[Job]?.cancel()
            }
        } finally {
            workerExecutor.shutdownNow()
        }
    }
}

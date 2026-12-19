package dev.decaf.launcher.core.data.apps

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class IconLoadCoordinator<K : Any, V : Any>(
    private val maxEntries: Int = 320,
) {
    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<K, V>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
            return size > maxEntries
        }
    }

    private val generation = AtomicLong(0L)
    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    private val inFlight = ConcurrentHashMap<Pair<Long, K>, Deferred<V?>>()

    fun getCached(key: K): V? {
        synchronized(cacheLock) {
            return cache[key]
        }
    }

    fun invalidate() {
        generation.incrementAndGet()
        synchronized(cacheLock) {
            cache.clear()
        }
        val activeFlights = inFlight.entries.toList()
        for ((flightKey, deferred) in activeFlights) {
            if (inFlight.remove(flightKey, deferred)) {
                deferred.cancel()
            }
        }
        _revision.update { it + 1L }
    }

    fun notifyDataReady() {
        _revision.update { it + 1L }
    }

    suspend fun getOrLoad(
        key: K,
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        loader: suspend () -> V?,
    ): V? {
        getCached(key)?.let { return it }

        repeat(2) {
            val gen = generation.get()
            val flightKey = gen to key
            val deferred = inFlight.computeIfAbsent(flightKey) {
                scope.async(dispatcher, start = CoroutineStart.LAZY) {
                    if (generation.get() == gen) {
                        getCached(key)?.let { return@async it }
                    }
                    val loaded = runCatching { loader() }.getOrNull()
                    if (loaded != null && generation.get() == gen) {
                        synchronized(cacheLock) {
                            cache[key] = loaded
                        }
                    }
                    loaded
                }
            }
            deferred.invokeOnCompletion {
                inFlight.remove(flightKey, deferred)
            }
            deferred.start()
            try {
                return deferred.await()
            } catch (e: CancellationException) {
                if (!currentCoroutineContext().isActive) {
                    throw e
                }
            }
        }
        return null
    }
}

fun <T : Any> firstNonNullFromTiers(tiers: List<() -> T?>): T? {
    for (tier in tiers) {
        val result = runCatching { tier() }.getOrNull()
        if (result != null) return result
    }
    return null
}

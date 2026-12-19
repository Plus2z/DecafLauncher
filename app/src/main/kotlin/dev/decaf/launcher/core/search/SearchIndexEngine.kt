package dev.decaf.launcher.core.search

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchKeyboardMode(val storageValue: String) {
    T9("t9"),
    FULL_KEYBOARD("full_keyboard"),
    ;

    companion object {
        fun fromStorageValue(raw: String?): SearchKeyboardMode =
            entries.firstOrNull { it.storageValue == raw } ?: T9
    }
}

enum class SearchQueryMode {
    AUTO,
    TEXT,
    T9,
}

enum class MatchRank(val priority: Int) {
    PREFIX(0),
    INITIALS(1),
    SUBSTRING(2),
}

@Immutable
data class SearchIndexEntry(
    val key: ComponentKey,
    val label: String,
    val originalLower: String,
    val fullPinyin: String,
    val initials: String,
    val t9Full: String,
    val t9Initials: String,
    val isWorkOrManagedProfile: Boolean = false,
    val app: AppEntry? = null,
    internal val tokens: List<PinyinAndT9Engine.PinyinToken> = emptyList(),
) {
    internal val tokenFullStarts: IntArray
    internal val tokenT9Strings: Array<String>
    internal val tokenT9Starts: IntArray
    internal val indexedTokenSourceStarts: IntArray

    init {
        val count = tokens.size
        val fullStarts = IntArray(count)
        val t9Strs = Array(count) { "" }
        val t9Starts = IntArray(count)
        val initSourceList = ArrayList<Int>(count)

        var fullCursor = 0
        var t9Cursor = 0
        for (i in 0 until count) {
            val tok = tokens[i]
            val t9Str = PinyinAndT9Engine.toT9Digits(tok.text)
            t9Strs[i] = t9Str
            fullStarts[i] = if (tok.text.isEmpty()) -1 else fullCursor
            fullCursor += tok.text.length

            if (t9Str.isEmpty()) {
                t9Starts[i] = -1
            } else {
                t9Starts[i] = t9Cursor
                t9Cursor += t9Str.length
                if (tok.initial != null) {
                    initSourceList.add(tok.sourceStart)
                }
            }
        }
        tokenFullStarts = fullStarts
        tokenT9Strings = t9Strs
        tokenT9Starts = t9Starts
        indexedTokenSourceStarts = IntArray(initSourceList.size) { initSourceList[it] }
    }
}

@Immutable
data class SearchMatchResult(
    val key: ComponentKey,
    val label: String,
    val rank: MatchRank,
    val highlightRanges: List<IntRange>,
    val isWorkOrManagedProfile: Boolean = false,
    val app: AppEntry? = null,
    internal val subScore: Int = 0,
    internal val labelLower: String = label.lowercase(),
)

interface SearchPersistenceStore {
    fun loadRecentKeys(): List<ComponentKey>
    fun saveRecentKeys(keys: List<ComponentKey>)
    fun loadKeyboardMode(): SearchKeyboardMode
    fun saveKeyboardMode(mode: SearchKeyboardMode)
}

class InMemorySearchPersistenceStore(
    initialMode: SearchKeyboardMode = SearchKeyboardMode.T9,
    initialRecent: List<ComponentKey> = emptyList(),
) : SearchPersistenceStore {
    private var mode = initialMode
    private var recent = initialRecent.toList()

    override fun loadRecentKeys(): List<ComponentKey> = recent
    override fun saveRecentKeys(keys: List<ComponentKey>) {
        recent = keys.toList()
    }

    override fun loadKeyboardMode(): SearchKeyboardMode = mode
    override fun saveKeyboardMode(mode: SearchKeyboardMode) {
        this.mode = mode
    }
}

class SharedPreferencesSearchPersistenceStore(
    context: Context,
    prefsName: String = PREFS_NAME,
) : SearchPersistenceStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun loadRecentKeys(): List<ComponentKey> {
        val raw = prefs.getString(KEY_RECENT_APPS, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .mapNotNull { line -> parseStorageKey(line.trim()) }
            .toList()
    }

    override fun saveRecentKeys(keys: List<ComponentKey>) {
        val serialized = keys.joinToString(separator = "\n") { it.storageKey }
        prefs.edit().putString(KEY_RECENT_APPS, serialized).apply()
    }

    override fun loadKeyboardMode(): SearchKeyboardMode {
        return SearchKeyboardMode.fromStorageValue(prefs.getString(KEY_KEYBOARD_MODE, null))
    }

    override fun saveKeyboardMode(mode: SearchKeyboardMode) {
        prefs.edit().putString(KEY_KEYBOARD_MODE, mode.storageValue).apply()
    }

    companion object {
        private const val PREFS_NAME = "decaf_search_prefs"
        private const val KEY_RECENT_APPS = "recent_app_keys"
        private const val KEY_KEYBOARD_MODE = "preferred_keyboard_mode"

        internal fun parseStorageKey(storageKey: String): ComponentKey? {
            if (storageKey.isEmpty()) return null
            val firstSlash = storageKey.indexOf('/')
            val secondSlash = if (firstSlash >= 0) storageKey.indexOf('/', firstSlash + 1) else -1
            if (firstSlash <= 0 || secondSlash <= firstSlash + 1 || secondSlash >= storageKey.length - 1) {
                return null
            }
            val userSerial = storageKey.substring(0, firstSlash).toLongOrNull() ?: return null
            val packageName = storageKey.substring(firstSlash + 1, secondSlash)
            val className = storageKey.substring(secondSlash + 1)
            return ComponentKey(
                packageName = packageName,
                className = className,
                userSerial = userSerial,
            )
        }
    }
}

class SearchIndexEngine(
    private val persistenceStore: SearchPersistenceStore = InMemorySearchPersistenceStore(),
    private val maxRecentHistory: Int = DEFAULT_MAX_RECENT_HISTORY,
) {
    constructor(context: Context) : this(SharedPreferencesSearchPersistenceStore(context))

    private val _indexEntries = MutableStateFlow<List<SearchIndexEntry>>(emptyList())
    val indexEntries: StateFlow<List<SearchIndexEntry>> = _indexEntries.asStateFlow()

    private val _recentAppKeys = MutableStateFlow(persistenceStore.loadRecentKeys())
    val recentAppKeys: StateFlow<List<ComponentKey>> = _recentAppKeys.asStateFlow()

    private val _keyboardMode = MutableStateFlow(persistenceStore.loadKeyboardMode())
    val keyboardMode: StateFlow<SearchKeyboardMode> = _keyboardMode.asStateFlow()

    fun getPreferredKeyboardMode(): SearchKeyboardMode = _keyboardMode.value

    fun setPreferredKeyboardMode(mode: SearchKeyboardMode) {
        if (_keyboardMode.value != mode) {
            _keyboardMode.value = mode
            persistenceStore.saveKeyboardMode(mode)
        }
    }

    fun recordRecentApp(key: ComponentKey) {
        val updated = buildList {
            add(key)
            for (existing in _recentAppKeys.value) {
                if (existing != key && size < maxRecentHistory) {
                    add(existing)
                }
            }
        }
        _recentAppKeys.value = updated
        persistenceStore.saveRecentKeys(updated)
    }

    fun clearRecentApps() {
        _recentAppKeys.value = emptyList()
        persistenceStore.saveRecentKeys(emptyList())
    }

    fun pruneUninstalledRecentApps(installedKeys: Set<ComponentKey>) {
        val filtered = _recentAppKeys.value.filter { it in installedKeys }
        if (filtered.size != _recentAppKeys.value.size) {
            _recentAppKeys.value = filtered
            persistenceStore.saveRecentKeys(filtered)
        }
    }

    fun observeApps(
        appsFlow: StateFlow<Map<ComponentKey, AppEntry>>,
        scope: CoroutineScope,
    ): Job {
        return scope.launch {
            appsFlow.collect { appsMap ->
                rebuildIndex(appsMap.values)
                if (appsMap.isNotEmpty()) {
                    pruneUninstalledRecentApps(appsMap.keys)
                }
            }
        }
    }

    suspend fun rebuildIndex(apps: Collection<AppEntry>): List<SearchIndexEntry> {
        val built = withContext(Dispatchers.Default) {
            buildIndex(apps)
        }
        _indexEntries.value = built
        return built
    }

    fun buildIndex(apps: Collection<AppEntry>): List<SearchIndexEntry> {
        return apps
            .map { indexEntry(it) }
            .sortedWith(compareBy({ it.originalLower }, { it.key.storageKey }))
    }

    fun indexEntry(app: AppEntry): SearchIndexEntry {
        return indexEntry(
            key = app.key,
            label = app.label,
            isWorkOrManagedProfile = app.isWorkOrManagedProfile,
            app = app,
        )
    }

    fun indexEntry(
        key: ComponentKey,
        label: String,
        isWorkOrManagedProfile: Boolean = false,
        app: AppEntry? = null,
    ): SearchIndexEntry {
        val converted = PinyinAndT9Engine.convert(label)
        return SearchIndexEntry(
            key = key,
            label = label,
            originalLower = converted.originalLower,
            fullPinyin = converted.fullPinyin,
            initials = converted.initials,
            t9Full = converted.t9Full,
            t9Initials = converted.t9Initials,
            isWorkOrManagedProfile = isWorkOrManagedProfile,
            app = app,
            tokens = converted.tokens,
        )
    }

    fun search(
        query: String,
        entries: List<SearchIndexEntry> = _indexEntries.value,
        mode: SearchQueryMode = SearchQueryMode.AUTO,
    ): List<SearchMatchResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()

        val isT9Query = PinyinAndT9Engine.isT9NumericQuery(trimmed)
        val effectiveMode = when (mode) {
            SearchQueryMode.AUTO -> if (isT9Query) SearchQueryMode.T9 else SearchQueryMode.TEXT
            SearchQueryMode.T9 -> {
                if (!isT9Query) return emptyList()
                SearchQueryMode.T9
            }
            SearchQueryMode.TEXT -> SearchQueryMode.TEXT
        }

        val matches = ArrayList<SearchMatchResult>()
        if (effectiveMode == SearchQueryMode.T9) {
            for (entry in entries) {
                val match = matchT9(entry, trimmed)
                if (match != null) matches.add(match)
            }
        } else {
            val qLower = trimmed.lowercase()
            val qNorm = PinyinAndT9Engine.normalizeAscii(trimmed)
            for (entry in entries) {
                val match = matchText(entry, qLower, qNorm)
                if (match != null) matches.add(match)
            }
        }

        if (matches.size > 1) {
            matches.sortWith(RESULT_COMPARATOR)
        }
        return matches
    }

    private fun safeLabelSubRanges(label: String, startIdx: Int, queryLen: Int): List<IntRange> {
        if (label.isEmpty() || queryLen <= 0 || startIdx < 0 || startIdx >= label.length) {
            return emptyList()
        }
        val end = (startIdx + queryLen - 1).coerceIn(startIdx, label.lastIndex)
        return listOf(startIdx..end)
    }

    private fun matchText(entry: SearchIndexEntry, qLower: String, qNorm: String): SearchMatchResult? {
        if (entry.originalLower.startsWith(qLower)) {
            val ranges = safeLabelSubRanges(entry.label, 0, qLower.length)
            return result(entry, MatchRank.PREFIX, subScore = 0, ranges)
        }
        if (qNorm.isNotEmpty() && entry.fullPinyin.startsWith(qNorm)) {
            val ranges = mapFullSliceToHighlightRanges(
                entry = entry,
                startPos = 0,
                matchLen = qNorm.length,
                useT9 = false,
            )
            return result(entry, MatchRank.PREFIX, subScore = 1, ranges)
        }

        if (qNorm.isNotEmpty() && entry.initials.isNotEmpty()) {
            val initIdx = entry.initials.indexOf(qNorm)
            if (initIdx >= 0) {
                val ranges = mapInitialSliceToHighlightRanges(
                    entry = entry,
                    startIdx = initIdx,
                    matchLen = qNorm.length,
                )
                return result(entry, MatchRank.INITIALS, subScore = initIdx, ranges)
            }
        }

        val origIdx = entry.originalLower.indexOf(qLower)
        if (origIdx >= 0) {
            val isWordBoundary = origIdx == 0 ||
                !entry.originalLower[origIdx - 1].isLetterOrDigit() ||
                (origIdx < entry.label.length && entry.label[origIdx].isUpperCase())
            val subScore = if (isWordBoundary) origIdx else 1000 + origIdx
            val ranges = safeLabelSubRanges(entry.label, origIdx, qLower.length)
            return result(entry, MatchRank.SUBSTRING, subScore = subScore, ranges)
        }

        if (qNorm.isNotEmpty()) {
            val subIdx = entry.fullPinyin.indexOf(qNorm)
            if (subIdx >= 0) {
                val boundaryCursor = findTokenBoundaryMatch(
                    starts = entry.tokenFullStarts,
                    haystack = entry.fullPinyin,
                    needle = qNorm,
                    minCursor = subIdx,
                )
                if (boundaryCursor >= 0) {
                    val ranges = mapFullSliceToHighlightRanges(
                        entry = entry,
                        startPos = boundaryCursor,
                        matchLen = qNorm.length,
                        useT9 = false,
                    )
                    return result(entry, MatchRank.SUBSTRING, subScore = boundaryCursor, ranges)
                }
                val ranges = mapFullSliceToHighlightRanges(
                    entry = entry,
                    startPos = subIdx,
                    matchLen = qNorm.length,
                    useT9 = false,
                )
                return result(entry, MatchRank.SUBSTRING, subScore = 1000 + subIdx, ranges)
            }
        }

        return null
    }

    private fun matchT9(entry: SearchIndexEntry, digits: String): SearchMatchResult? {
        if (entry.originalLower.startsWith(digits)) {
            val ranges = safeLabelSubRanges(entry.label, 0, digits.length)
            return result(entry, MatchRank.PREFIX, subScore = 0, ranges)
        }
        if (entry.t9Full.startsWith(digits)) {
            val ranges = mapFullSliceToHighlightRanges(
                entry = entry,
                startPos = 0,
                matchLen = digits.length,
                useT9 = true,
            )
            return result(entry, MatchRank.PREFIX, subScore = 1, ranges)
        }

        if (entry.t9Initials.isNotEmpty()) {
            val initIdx = entry.t9Initials.indexOf(digits)
            if (initIdx >= 0) {
                val ranges = mapInitialSliceToHighlightRanges(
                    entry = entry,
                    startIdx = initIdx,
                    matchLen = digits.length,
                )
                return result(entry, MatchRank.INITIALS, subScore = initIdx, ranges)
            }
        }

        val t9Idx = entry.t9Full.indexOf(digits)
        if (t9Idx >= 0) {
            val boundaryCursor = findTokenBoundaryMatch(
                starts = entry.tokenT9Starts,
                haystack = entry.t9Full,
                needle = digits,
                minCursor = t9Idx,
            )
            if (boundaryCursor >= 0) {
                val ranges = mapFullSliceToHighlightRanges(
                    entry = entry,
                    startPos = boundaryCursor,
                    matchLen = digits.length,
                    useT9 = true,
                )
                return result(entry, MatchRank.SUBSTRING, subScore = boundaryCursor, ranges)
            }
            val ranges = mapFullSliceToHighlightRanges(
                entry = entry,
                startPos = t9Idx,
                matchLen = digits.length,
                useT9 = true,
            )
            return result(entry, MatchRank.SUBSTRING, subScore = 1000 + t9Idx, ranges)
        }

        val origIdx = entry.originalLower.indexOf(digits)
        if (origIdx >= 0) {
            val ranges = safeLabelSubRanges(entry.label, origIdx, digits.length)
            return result(entry, MatchRank.SUBSTRING, subScore = 1000 + origIdx, ranges)
        }

        return null
    }

    private fun findTokenBoundaryMatch(
        starts: IntArray,
        haystack: String,
        needle: String,
        minCursor: Int,
    ): Int {
        for (i in starts.indices) {
            val cursor = starts[i]
            if (cursor < minCursor) continue
            if (haystack.startsWith(needle, startIndex = cursor)) {
                return cursor
            }
        }
        return -1
    }

    private fun mapInitialSliceToHighlightRanges(
        entry: SearchIndexEntry,
        startIdx: Int,
        matchLen: Int,
    ): List<IntRange> {
        val starts = entry.indexedTokenSourceStarts
        if (entry.label.isEmpty() || startIdx < 0 || startIdx + matchLen > starts.size) return emptyList()
        val maxIdx = entry.label.lastIndex
        val raw = ArrayList<IntRange>(matchLen)
        for (i in startIdx until (startIdx + matchLen)) {
            val pos = starts[i].coerceIn(0, maxIdx)
            raw.add(pos..pos)
        }
        return mergeRanges(raw)
    }

    private fun mapFullSliceToHighlightRanges(
        entry: SearchIndexEntry,
        startPos: Int,
        matchLen: Int,
        useT9: Boolean,
    ): List<IntRange> {
        if (entry.label.isEmpty()) return emptyList()
        val maxLabelIdx = entry.label.lastIndex
        val matchEnd = startPos + matchLen
        val tokens = entry.tokens
        val t9Strings = entry.tokenT9Strings
        val raw = ArrayList<IntRange>()
        var cursor = 0

        for (i in tokens.indices) {
            val token = tokens[i]
            val tokenStr = if (useT9) t9Strings[i] else token.text
            if (tokenStr.isEmpty()) {
                if (!token.isHan) {
                    cursor += token.text.length
                }
                continue
            }
            val tokenEnd = cursor + tokenStr.length
            if (tokenEnd > startPos && cursor < matchEnd) {
                if (token.isHan) {
                    val s = token.sourceStart.coerceIn(0, maxLabelIdx)
                    val e = (token.sourceEnd - 1).coerceIn(s, maxLabelIdx)
                    raw.add(s..e)
                } else {
                    val localStart = (startPos - cursor).coerceAtLeast(0)
                    val localEnd = (matchEnd - cursor).coerceAtMost(tokenStr.length)
                    val srcStart = (token.sourceStart + localStart).coerceIn(0, maxLabelIdx)
                    val srcEnd = (token.sourceStart + localEnd - 1)
                        .coerceAtLeast(srcStart)
                        .coerceAtMost((token.sourceEnd - 1).coerceIn(srcStart, maxLabelIdx))
                    raw.add(srcStart..srcEnd)
                }
            }
            cursor = tokenEnd
        }

        return mergeRanges(raw)
    }

    private fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
        if (ranges.size <= 1) return ranges
        val sorted = ranges.sortedBy { it.first }
        val merged = ArrayList<IntRange>(sorted.size)
        var current = sorted[0]
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            current = if (next.first <= current.last + 1) {
                current.first..maxOf(current.last, next.last)
            } else {
                merged.add(current)
                next
            }
        }
        merged.add(current)
        return merged
    }

    private fun result(
        entry: SearchIndexEntry,
        rank: MatchRank,
        subScore: Int,
        highlightRanges: List<IntRange>,
    ): SearchMatchResult = SearchMatchResult(
        key = entry.key,
        label = entry.label,
        rank = rank,
        highlightRanges = highlightRanges,
        isWorkOrManagedProfile = entry.isWorkOrManagedProfile,
        app = entry.app,
        subScore = subScore,
        labelLower = entry.originalLower,
    )

    companion object {
        const val DEFAULT_MAX_RECENT_HISTORY = 10

        private val RESULT_COMPARATOR = Comparator<SearchMatchResult> { a, b ->
            val r = a.rank.priority - b.rank.priority
            if (r != 0) return@Comparator r
            val s = a.subScore - b.subScore
            if (s != 0) return@Comparator s
            val len = a.label.length - b.label.length
            if (len != 0) return@Comparator len
            a.labelLower.compareTo(b.labelLower)
        }
    }
}

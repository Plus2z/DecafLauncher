package dev.decaf.launcher.core.feed

import android.appwidget.AppWidgetManager
import android.content.Context
import dev.decaf.launcher.core.data.apps.AppEntry
import dev.decaf.launcher.core.data.apps.ComponentKey
import dev.decaf.launcher.core.data.apps.LauncherAppsRepository
import dev.decaf.launcher.core.data.db.AppLaunchStatDao
import dev.decaf.launcher.core.data.db.AppLaunchStatEntity
import dev.decaf.launcher.core.data.db.FeedCardDao
import dev.decaf.launcher.core.data.db.FeedCardEntity
import dev.decaf.launcher.core.data.db.FeedCardType
import dev.decaf.launcher.core.data.db.HomeWidgetDao
import dev.decaf.launcher.core.data.db.HomeWidgetEntity
import dev.decaf.launcher.core.data.db.NoteDao
import dev.decaf.launcher.core.data.db.NoteEntity
import dev.decaf.launcher.core.widgets.SafeAppWidgetHost
import dev.decaf.launcher.core.widgets.widgetPxToDp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

data class FeedBackupSnapshot(
    val preferences: FeedPreferences,
    val notes: List<NoteEntity>,
    val feedCards: List<FeedCardEntity>,
    val homeWidgets: List<HomeWidgetEntity>,
)

data class FeedPreferences(
    val greetingText: String = FeedRepository.DEFAULT_GREETING_TEXT,
    val largeGreeting: Boolean = false,
    val weatherEnabled: Boolean = true,
    val weatherCity: String = FeedRepository.DEFAULT_CITY_NAME,
    val customLatitude: Double? = null,
    val customLongitude: Double? = null,
    val transparentHeaderBackground: Boolean = false,
)

sealed interface FeedWeatherState {
    data object Disabled : FeedWeatherState
    data object Loading : FeedWeatherState
    data class Ready(val snapshot: WeatherSnapshot) : FeedWeatherState
    data class Error(val message: String) : FeedWeatherState
}

object FeedCardRules {
    const val MAX_NON_NOTE_CARDS = 16
    const val NOTE_MIN_HEIGHT_DP = 116f
    const val DEFAULT_MIN_HEIGHT_DP = 82f
    const val MAX_CARD_HEIGHT_DP = 360f

    fun widgetMinHeightDp(
        providerMinHeightDp: Int?,
        providerMinResizeHeightDp: Int?,
    ): Float {
        val validMin = providerMinHeightDp?.takeIf { it > 0 }
        val validResize = providerMinResizeHeightDp?.takeIf { it > 0 }
        val effectiveProviderDp = when {
            validMin != null && validResize != null -> minOf(validMin, validResize)
            validResize != null -> validResize
            validMin != null -> validMin
            else -> null
        }
        return (effectiveProviderDp?.toFloat() ?: DEFAULT_MIN_HEIGHT_DP)
            .coerceIn(DEFAULT_MIN_HEIGHT_DP, MAX_CARD_HEIGHT_DP)
    }

    fun widgetInitialHeightDp(
        providerMinHeightDp: Int?,
        providerMinResizeHeightDp: Int?,
        targetSpanY: Int? = null,
    ): Float {
        val minFloor = widgetMinHeightDp(
            providerMinHeightDp = providerMinHeightDp,
            providerMinResizeHeightDp = providerMinResizeHeightDp,
        )
        val providerPreferred = providerMinHeightDp?.takeIf { it > 0 }?.toFloat()
        val spanPreferred = targetSpanY?.takeIf { it > 0 }?.let { it * 86f }
        val preferred = when {
            providerPreferred != null && spanPreferred != null -> maxOf(providerPreferred, spanPreferred)
            spanPreferred != null -> spanPreferred
            providerPreferred != null -> providerPreferred
            else -> FeedRepository.DEFAULT_NON_NOTE_HEIGHT_DP
        }
        return maxOf(preferred, minFloor).coerceIn(minFloor, MAX_CARD_HEIGHT_DP)
    }

    fun minHeightFor(
        cardType: FeedCardType,
        providerMinHeightDp: Int? = null,
        providerMinResizeHeightDp: Int? = null,
    ): Float = when (cardType) {
        FeedCardType.NOTE -> NOTE_MIN_HEIGHT_DP
        FeedCardType.APP_WIDGET -> widgetMinHeightDp(
            providerMinHeightDp = providerMinHeightDp,
            providerMinResizeHeightDp = providerMinResizeHeightDp,
        )
        else -> DEFAULT_MIN_HEIGHT_DP
    }

    fun minHeightFor(
        cardTypeName: String,
        providerMinHeightDp: Int? = null,
        providerMinResizeHeightDp: Int? = null,
    ): Float = when (cardTypeName) {
        FeedCardType.NOTE.name -> NOTE_MIN_HEIGHT_DP
        FeedCardType.APP_WIDGET.name -> widgetMinHeightDp(
            providerMinHeightDp = providerMinHeightDp,
            providerMinResizeHeightDp = providerMinResizeHeightDp,
        )
        else -> DEFAULT_MIN_HEIGHT_DP
    }

    fun clampHeight(
        heightDp: Float,
        cardType: FeedCardType,
        providerMinHeightDp: Int? = null,
        providerMinResizeHeightDp: Int? = null,
    ): Float {
        val minHeight = minHeightFor(cardType, providerMinHeightDp, providerMinResizeHeightDp)
        if (heightDp.isNaN()) return minHeight
        return heightDp.coerceIn(minHeight, MAX_CARD_HEIGHT_DP)
    }

    fun clampHeight(
        heightDp: Float,
        cardTypeName: String,
        providerMinHeightDp: Int? = null,
        providerMinResizeHeightDp: Int? = null,
    ): Float {
        val minHeight = minHeightFor(cardTypeName, providerMinHeightDp, providerMinResizeHeightDp)
        if (heightDp.isNaN()) return minHeight
        return heightDp.coerceIn(minHeight, MAX_CARD_HEIGHT_DP)
    }

    fun countNonNoteCards(cards: List<FeedCardEntity>): Int =
        cards.count { it.cardType != FeedCardType.NOTE.name }

    fun canAddCard(existingCards: List<FeedCardEntity>, typeToAdd: FeedCardType): Boolean {
        if (typeToAdd == FeedCardType.NOTE) return true
        return countNonNoteCards(existingCards) < MAX_NON_NOTE_CARDS
    }

    fun normalizePositions(cards: List<FeedCardEntity>): List<FeedCardEntity> =
        cards.sortedBy { it.position }
            .mapIndexed { index, card ->
                if (card.position == index) card else card.copy(position = index)
            }

    fun reorderByIds(
        cards: List<FeedCardEntity>,
        orderedIds: List<String>,
    ): List<FeedCardEntity> {
        val byId = cards.associateBy { it.id }
        val result = ArrayList<FeedCardEntity>(cards.size)
        val seen = HashSet<String>(cards.size)

        for (id in orderedIds) {
            val card = byId[id] ?: continue
            if (seen.add(id)) {
                result += card.copy(position = result.size)
            }
        }
        for (card in cards.sortedBy { it.position }) {
            if (seen.add(card.id)) {
                result += card.copy(position = result.size)
            }
        }
        return result
    }

    fun moveCardByDelta(
        cards: List<FeedCardEntity>,
        cardId: String,
        delta: Int,
    ): List<FeedCardEntity> {
        if (delta == 0) return normalizePositions(cards)
        val sorted = cards.sortedBy { it.position }.toMutableList()
        val fromIdx = sorted.indexOfFirst { it.id == cardId }
        if (fromIdx < 0) return normalizePositions(cards)
        val toIdx = (fromIdx + delta).coerceIn(0, sorted.lastIndex)
        if (fromIdx == toIdx) return normalizePositions(sorted)
        val item = sorted.removeAt(fromIdx)
        sorted.add(toIdx, item)
        return sorted.mapIndexed { index, card -> card.copy(position = index) }
    }

    fun findPendingReminders(notes: List<NoteEntity>, nowMs: Long): List<NoteEntity> =
        notes.filter { note ->
            note.content.isNotBlank() &&
                note.reminderEpochMs != null &&
                note.reminderEpochMs > nowMs
        }
}

class FeedRepository(
    context: Context,
    private val noteDao: NoteDao,
    private val feedCardDao: FeedCardDao,
    private val appLaunchStatDao: AppLaunchStatDao,
    private val homeWidgetDao: HomeWidgetDao,
    private val widgetHost: SafeAppWidgetHost,
    private val appsRepository: LauncherAppsRepository? = null,
    private val weatherService: WeatherProvider = WeatherService(),
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val appContext = context.applicationContext
    private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val dbMutex = Mutex()
    private val prefsPersistMutex = Mutex()
    private val prefsLock = Any()
    private val hydrationDeferred = CompletableDeferred<Unit>()
    private var prefsHydrated = false
    private var weatherUpdatedBeforeHydration = false
    private val pendingPrefTransforms = ArrayList<(FeedPreferences) -> FeedPreferences>()
    private var weatherJob: Job? = null

    private val _preferences = MutableStateFlow(FeedPreferences())
    val preferences: StateFlow<FeedPreferences> = _preferences.asStateFlow()

    private val _weatherState = MutableStateFlow<FeedWeatherState>(FeedWeatherState.Loading)
    val weatherState: StateFlow<FeedWeatherState> = _weatherState.asStateFlow()

    private val _contacts = MutableStateFlow<List<ContactEntry>>(emptyList())
    val contacts: StateFlow<List<ContactEntry>> = _contacts.asStateFlow()

    private val sharedFlows = buildFeedStateFlows(
        feedCardsFlow = feedCardDao.observeFeedCards(),
        notesFlow = noteDao.observeNotes(),
        topLaunchStatsFlow = appLaunchStatDao.observeTopLaunched(DEFAULT_FREQUENT_APPS_LIMIT),
        homeWidgetsFlow = homeWidgetDao.observeHomeWidgets(),
        activeAppsFlow = appsRepository?.apps,
        scope = scope,
        defaultDispatcher = defaultDispatcher,
    )

    val cards: StateFlow<List<FeedCardEntity>> = sharedFlows.cards

    val notesById: StateFlow<Map<String, NoteEntity>> = sharedFlows.notesById

    val topLaunchStats: StateFlow<List<AppLaunchStatEntity>> = sharedFlows.topLaunchStats

    val topFrequentApps: StateFlow<List<AppEntry>> = sharedFlows.topFrequentApps

    val homeWidgets: StateFlow<List<HomeWidgetEntity>> = sharedFlows.homeWidgets

    init {
        scope.launch(ioDispatcher) {
            hydrateFromPrefs()
            pruneDeadWidgets()
            reschedulePendingNoteReminders()
        }
    }

    suspend fun awaitHydrated() {
        hydrationDeferred.await()
    }

    private suspend fun hydrateFromPrefs() {
        val loaded = loadPreferences()
        val (shouldPersist, hadPreHydrationWeatherUpdate) = synchronized(prefsLock) {
            var merged = loaded
            for (transform in pendingPrefTransforms) {
                merged = transform(merged)
            }
            val dirty = pendingPrefTransforms.isNotEmpty()
            val weatherDirty = weatherUpdatedBeforeHydration
            pendingPrefTransforms.clear()
            weatherUpdatedBeforeHydration = false
            prefsHydrated = true
            _preferences.value = merged
            dirty to weatherDirty
        }
        if (shouldPersist) {
            prefsPersistMutex.withLock {
                savePreferences(_preferences.value)
            }
        }
        hydrationDeferred.complete(Unit)
        if (!hadPreHydrationWeatherUpdate) {
            if (_preferences.value.weatherEnabled) {
                refreshWeather(enforceMinLoadingDelay = true)
            } else {
                _weatherState.value = FeedWeatherState.Disabled
            }
        }
    }

    suspend fun reschedulePendingNoteReminders(nowMs: Long = System.currentTimeMillis()): Int {
        val notes = runCatching { noteDao.getNotesOnce() }.getOrDefault(emptyList())
        val pending = FeedCardRules.findPendingReminders(notes, nowMs)
        var scheduledCount = 0
        for (note in pending) {
            val reminderMs = note.reminderEpochMs ?: continue
            if (NoteReminderScheduler.scheduleReminder(
                    context = appContext,
                    noteId = note.id,
                    content = note.content,
                    triggerAtMs = reminderMs,
                    nowMs = nowMs,
                )
            ) {
                scheduledCount++
            }
        }
        return scheduledCount
    }

    fun updateGreeting(
        text: String,
        largeGreeting: Boolean,
        transparentHeaderBackground: Boolean = _preferences.value.transparentHeaderBackground,
    ) {
        val clean = text.trim().ifEmpty { DEFAULT_GREETING_TEXT }
        val transform: (FeedPreferences) -> FeedPreferences = { current ->
            current.copy(
                greetingText = clean,
                largeGreeting = largeGreeting,
                transparentHeaderBackground = transparentHeaderBackground,
            )
        }
        synchronized(prefsLock) {
            if (!prefsHydrated) {
                pendingPrefTransforms.add(transform)
                _preferences.value = transform(_preferences.value)
                return
            }
            val updated = transform(_preferences.value)
            if (updated == _preferences.value) return
            _preferences.value = updated
        }
        schedulePersistPreferences()
    }

    fun updateWeatherConfig(
        enabled: Boolean,
        city: String,
        customLatitude: Double? = null,
        customLongitude: Double? = null,
    ) {
        val cleanCity = city.trim().ifEmpty { DEFAULT_CITY_NAME }
        val transform: (FeedPreferences) -> FeedPreferences = { current ->
            current.copy(
                weatherEnabled = enabled,
                weatherCity = cleanCity,
                customLatitude = customLatitude,
                customLongitude = customLongitude,
            )
        }
        val shouldPersistNow = synchronized(prefsLock) {
            if (!prefsHydrated) {
                pendingPrefTransforms.add(transform)
                weatherUpdatedBeforeHydration = true
                _preferences.value = transform(_preferences.value)
                false
            } else {
                _preferences.value = transform(_preferences.value)
                true
            }
        }
        if (shouldPersistNow) {
            schedulePersistPreferences()
        }
        if (!enabled) {
            weatherJob?.cancel()
            _weatherState.value = FeedWeatherState.Disabled
        } else {
            refreshWeather(enforceMinLoadingDelay = true)
        }
    }

    private fun schedulePersistPreferences() {
        scope.launch(ioDispatcher) {
            prefsPersistMutex.withLock {
                savePreferences(_preferences.value)
            }
        }
    }

    fun refreshWeather(enforceMinLoadingDelay: Boolean = true) {
        val current = _preferences.value
        if (!current.weatherEnabled) {
            _weatherState.value = FeedWeatherState.Disabled
            return
        }

        val preset = WeatherService.findCityPreset(current.weatherCity)
            ?: WeatherService.DEFAULT_CITY_PRESETS.first()
        val lat = current.customLatitude ?: preset.latitude
        val lon = current.customLongitude ?: preset.longitude
        val cityLabel = if (current.customLatitude != null && current.customLongitude != null) {
            current.weatherCity
        } else {
            preset.name
        }

        weatherJob?.cancel()
        weatherJob = scope.launch {
            _weatherState.value = FeedWeatherState.Loading
            when (
                val result = weatherService.fetchWeather(
                    latitude = lat,
                    longitude = lon,
                    cityLabel = cityLabel,
                    enforceMinLoadingDelay = enforceMinLoadingDelay,
                )
            ) {
                is WeatherFetchResult.Success -> {
                    _weatherState.value = FeedWeatherState.Ready(result.snapshot)
                }
                is WeatherFetchResult.Error -> {
                    _weatherState.value = FeedWeatherState.Error(result.message)
                }
            }
        }
    }

    fun refreshContacts(limit: Int = DEFAULT_CONTACTS_LIMIT) {
        scope.launch(Dispatchers.IO) {
            _contacts.value = ContactsHelper.loadFavoriteContacts(appContext, limit = limit)
        }
    }

    fun hasContactsPermission(): Boolean =
        ContactsHelper.hasContactsPermission(appContext)

    fun hasNotificationPermission(): Boolean =
        NoteReminderScheduler.hasNotificationPermission(appContext)

    suspend fun saveNote(
        noteId: String? = null,
        content: String,
        reminderEpochMs: Long? = null,
        initialHeightDp: Float = DEFAULT_NOTE_HEIGHT_DP,
    ): String? {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return null

        val now = System.currentTimeMillis()
        val resolvedId = noteId?.takeIf { it.isNotBlank() } ?: "note_${UUID.randomUUID()}"

        dbMutex.withLock {
            val existing = noteDao.getNoteById(resolvedId)
            val entity = NoteEntity(
                id = resolvedId,
                content = trimmed,
                reminderEpochMs = reminderEpochMs,
                createdAtMs = existing?.createdAtMs ?: now,
                updatedAtMs = now,
            )
            noteDao.upsertNote(entity)

            val currentCards = feedCardDao.getFeedCardsOnce()
            val hasLinkedCard = currentCards.any { it.noteId == resolvedId }
            if (!hasLinkedCard) {
                val nextPos = (currentCards.maxOfOrNull { it.position } ?: -1) + 1
                feedCardDao.upsertCard(
                    FeedCardEntity(
                        id = "card_$resolvedId",
                        cardType = FeedCardType.NOTE.name,
                        position = nextPos,
                        heightDp = FeedCardRules.clampHeight(initialHeightDp, FeedCardType.NOTE),
                        noteId = resolvedId,
                    ),
                )
            }
        }

        if (reminderEpochMs != null && reminderEpochMs > now) {
            NoteReminderScheduler.scheduleReminder(
                context = appContext,
                noteId = resolvedId,
                content = trimmed,
                triggerAtMs = reminderEpochMs,
                nowMs = now,
            )
        } else {
            NoteReminderScheduler.cancelReminder(appContext, resolvedId)
        }

        return resolvedId
    }

    suspend fun deleteNote(noteId: String) {
        if (noteId.isBlank()) return
        NoteReminderScheduler.cancelReminder(appContext, noteId)
        dbMutex.withLock {
            noteDao.deleteNoteById(noteId)
            feedCardDao.deleteCardsByNoteId(noteId)
            val normalized = FeedCardRules.normalizePositions(feedCardDao.getFeedCardsOnce())
            feedCardDao.replaceAll(normalized)
        }
    }

    suspend fun addNonNoteCard(
        type: FeedCardType,
        appWidgetId: Int? = null,
        initialHeightDp: Float = DEFAULT_NON_NOTE_HEIGHT_DP,
    ): FeedCardEntity? {
        if (type == FeedCardType.NOTE) return null
        if (type == FeedCardType.APP_WIDGET &&
            (appWidgetId == null || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID)
        ) {
            return null
        }

        return dbMutex.withLock {
            val current = feedCardDao.getFeedCardsOnce()
            if (!FeedCardRules.canAddCard(current, type)) {
                return@withLock null
            }
            val providerInfo = if (type == FeedCardType.APP_WIDGET && appWidgetId != null) {
                widgetHost.getProviderInfo(appWidgetId)
            } else {
                null
            }
            val density = appContext.resources.displayMetrics.density.coerceAtLeast(0.5f)
            val nextPos = (current.maxOfOrNull { it.position } ?: -1) + 1
            val card = FeedCardEntity(
                id = "card_${type.name.lowercase()}_${UUID.randomUUID()}",
                cardType = type.name,
                position = nextPos,
                heightDp = FeedCardRules.clampHeight(
                    heightDp = initialHeightDp,
                    cardType = type,
                    providerMinHeightDp = providerInfo?.let { widgetPxToDp(it.minHeight, density) },
                    providerMinResizeHeightDp = providerInfo?.let { widgetPxToDp(it.minResizeHeight, density) },
                ),
                appWidgetId = if (type == FeedCardType.APP_WIDGET) appWidgetId else null,
            )
            feedCardDao.upsertCard(card)
            card
        }
    }

    suspend fun resizeCard(
        cardId: String,
        newHeightDp: Float,
        hostWidthDp: Int? = null,
    ) {
        var widgetToUpdate: Int? = null
        var finalHeight = newHeightDp

        dbMutex.withLock {
            val card = feedCardDao.getCardById(cardId) ?: return@withLock
            val providerInfo = if (card.cardType == FeedCardType.APP_WIDGET.name) {
                card.appWidgetId?.let { widgetHost.getProviderInfo(it) }
            } else {
                null
            }
            val density = appContext.resources.displayMetrics.density.coerceAtLeast(0.5f)
            finalHeight = FeedCardRules.clampHeight(
                heightDp = newHeightDp,
                cardTypeName = card.cardType,
                providerMinHeightDp = providerInfo?.let { widgetPxToDp(it.minHeight, density) },
                providerMinResizeHeightDp = providerInfo?.let { widgetPxToDp(it.minResizeHeight, density) },
            )
            feedCardDao.updateCardHeight(cardId, finalHeight)
            if (card.cardType == FeedCardType.APP_WIDGET.name) {
                widgetToUpdate = card.appWidgetId
            }
        }

        val widgetId = widgetToUpdate
        if (widgetId != null && hostWidthDp != null && hostWidthDp > 0) {
            widgetHost.updateWidgetSizeSafe(
                widgetId = widgetId,
                widthDp = hostWidthDp,
                heightDp = finalHeight.roundToInt(),
                force = true,
            )
        }
    }

    suspend fun moveCardByDelta(cardId: String, delta: Int) {
        dbMutex.withLock {
            val current = feedCardDao.getFeedCardsOnce()
            val updated = FeedCardRules.moveCardByDelta(current, cardId, delta)
            if (updated != current) {
                feedCardDao.replaceAll(updated)
            }
        }
    }

    suspend fun reorderCards(orderedIds: List<String>) {
        dbMutex.withLock {
            val current = feedCardDao.getFeedCardsOnce()
            val updated = FeedCardRules.reorderByIds(current, orderedIds)
            if (updated != current) {
                feedCardDao.replaceAll(updated)
            }
        }
    }

    suspend fun deleteCard(cardId: String) {
        var noteIdToCancel: String? = null
        var widgetIdToDelete: Int? = null

        dbMutex.withLock {
            val card = feedCardDao.getCardById(cardId) ?: return@withLock
            feedCardDao.deleteCardById(cardId)
            if (card.cardType == FeedCardType.NOTE.name && !card.noteId.isNullOrBlank()) {
                noteIdToCancel = card.noteId
                noteDao.deleteNoteById(card.noteId)
            } else if (card.cardType == FeedCardType.APP_WIDGET.name && card.appWidgetId != null) {
                widgetIdToDelete = card.appWidgetId
            }
            val normalized = FeedCardRules.normalizePositions(feedCardDao.getFeedCardsOnce())
            feedCardDao.replaceAll(normalized)
        }

        noteIdToCancel?.let { NoteReminderScheduler.cancelReminder(appContext, it) }
        widgetIdToDelete?.let { widgetHost.deleteWidgetSafe(it) }
    }

    fun recordAppLaunch(key: ComponentKey) {
        val now = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            appLaunchStatDao.recordLaunch(
                storageKey = key.storageKey,
                packageName = key.packageName,
                className = key.className,
                userSerial = key.userSerial,
                timestampMs = now,
            )
        }
    }

    fun observeTopFrequentApps(limit: Int = DEFAULT_FREQUENT_APPS_LIMIT): Flow<List<AppLaunchStatEntity>> =
        appLaunchStatDao.observeTopLaunched(limit)

    suspend fun getAllLaunchStatsOnce(): List<AppLaunchStatEntity> = withContext(ioDispatcher) {
        runCatching { appLaunchStatDao.getAllStatsOnce() }.getOrDefault(emptyList())
    }

    suspend fun upsertHomeWidget(widget: HomeWidgetEntity) {
        dbMutex.withLock {
            homeWidgetDao.upsertWidget(widget)
        }
    }

    suspend fun updateHomeWidgetPlacement(
        appWidgetId: Int,
        page: Int,
        row: Int,
        col: Int,
        spanX: Int,
        spanY: Int,
    ) {
        dbMutex.withLock {
            homeWidgetDao.updatePlacement(appWidgetId, page, row, col, spanX, spanY)
        }
    }

    suspend fun removeHomeWidget(appWidgetId: Int) {
        dbMutex.withLock {
            homeWidgetDao.deleteWidget(appWidgetId)
        }
        widgetHost.deleteWidgetSafe(appWidgetId)
    }

    suspend fun getBackupSnapshot(): FeedBackupSnapshot = dbMutex.withLock {
        FeedBackupSnapshot(
            preferences = _preferences.value,
            notes = noteDao.getNotesOnce(),
            feedCards = feedCardDao.getFeedCardsOnce(),
            homeWidgets = homeWidgetDao.getHomeWidgetsOnce(),
        )
    }

    suspend fun applyRestoredFeed(
        preferences: FeedPreferences,
        notes: List<NoteEntity>,
        feedCards: List<FeedCardEntity>,
        homeWidgets: List<HomeWidgetEntity>,
    ) {
        val oldNotes = dbMutex.withLock {
            val previousNotes = noteDao.getNotesOnce()
            noteDao.replaceAll(notes)
            feedCardDao.replaceAll(FeedCardRules.normalizePositions(feedCards))
            homeWidgetDao.replaceAll(homeWidgets)
            previousNotes
        }
        for (old in oldNotes) {
            NoteReminderScheduler.cancelReminder(appContext, old.id)
        }
        synchronized(prefsLock) {
            pendingPrefTransforms.clear()
            weatherUpdatedBeforeHydration = false
            prefsHydrated = true
            _preferences.value = preferences
        }
        prefsPersistMutex.withLock {
            savePreferences(preferences)
        }
        if (!preferences.weatherEnabled) {
            weatherJob?.cancel()
            _weatherState.value = FeedWeatherState.Disabled
        } else {
            refreshWeather(enforceMinLoadingDelay = false)
        }
        reschedulePendingNoteReminders()
    }

    suspend fun pruneDeadWidgets() {
        val deadIds = ArrayList<Int>()
        dbMutex.withLock {
            val cards = feedCardDao.getFeedCardsOnce()
            var removedAnyCard = false
            for (card in cards) {
                if (card.cardType == FeedCardType.APP_WIDGET.name) {
                    val widgetId = card.appWidgetId
                    if (widgetId == null || !widgetHost.isWidgetAlive(widgetId)) {
                        feedCardDao.deleteCardById(card.id)
                        if (widgetId != null) deadIds += widgetId
                        removedAnyCard = true
                    }
                }
            }
            if (removedAnyCard) {
                val normalized = FeedCardRules.normalizePositions(feedCardDao.getFeedCardsOnce())
                feedCardDao.replaceAll(normalized)
            }

            val homeWidgets = homeWidgetDao.getHomeWidgetsOnce()
            for (hw in homeWidgets) {
                if (!widgetHost.isWidgetAlive(hw.appWidgetId)) {
                    homeWidgetDao.deleteWidget(hw.appWidgetId)
                    deadIds += hw.appWidgetId
                }
            }
        }
        for (deadId in deadIds.distinct()) {
            widgetHost.deleteWidgetSafe(deadId)
        }
    }

    private fun loadPreferences(): FeedPreferences {
        val hasCustomLat = prefs.contains(KEY_CUSTOM_LAT)
        val hasCustomLon = prefs.contains(KEY_CUSTOM_LON)
        return FeedPreferences(
            greetingText = prefs.getString(KEY_GREETING_TEXT, DEFAULT_GREETING_TEXT)
                ?.takeIf { it.isNotBlank() } ?: DEFAULT_GREETING_TEXT,
            largeGreeting = prefs.getBoolean(KEY_LARGE_GREETING, false),
            weatherEnabled = prefs.getBoolean(KEY_WEATHER_ENABLED, true),
            weatherCity = prefs.getString(KEY_WEATHER_CITY, DEFAULT_CITY_NAME)
                ?.takeIf { it.isNotBlank() } ?: DEFAULT_CITY_NAME,
            customLatitude = if (hasCustomLat && hasCustomLon) {
                Double.fromBits(prefs.getLong(KEY_CUSTOM_LAT, 0L))
            } else {
                null
            },
            customLongitude = if (hasCustomLat && hasCustomLon) {
                Double.fromBits(prefs.getLong(KEY_CUSTOM_LON, 0L))
            } else {
                null
            },
            transparentHeaderBackground = prefs.getBoolean(KEY_TRANSPARENT_HEADER_BG, false),
        )
    }

    private fun savePreferences(p: FeedPreferences) {
        val editor = prefs.edit()
            .putString(KEY_GREETING_TEXT, p.greetingText)
            .putBoolean(KEY_LARGE_GREETING, p.largeGreeting)
            .putBoolean(KEY_WEATHER_ENABLED, p.weatherEnabled)
            .putString(KEY_WEATHER_CITY, p.weatherCity)
            .putBoolean(KEY_TRANSPARENT_HEADER_BG, p.transparentHeaderBackground)

        if (p.customLatitude != null && p.customLongitude != null) {
            editor
                .putLong(KEY_CUSTOM_LAT, p.customLatitude.toRawBits())
                .putLong(KEY_CUSTOM_LON, p.customLongitude.toRawBits())
        } else {
            editor
                .remove(KEY_CUSTOM_LAT)
                .remove(KEY_CUSTOM_LON)
        }
        editor.apply()
    }

    companion object {
        const val DEFAULT_GREETING_TEXT = "你好，保持专注"
        const val DEFAULT_CITY_NAME = "上海"
        const val DEFAULT_NOTE_HEIGHT_DP = 148f
        const val DEFAULT_NON_NOTE_HEIGHT_DP = 176f
        const val DEFAULT_FREQUENT_APPS_LIMIT = 10
        const val DEFAULT_CONTACTS_LIMIT = 10
        const val FLOW_STOP_TIMEOUT_MS = 5_000L

        private const val PREFS_NAME = "decaf_feed_prefs"
        private const val KEY_GREETING_TEXT = "greeting_text"
        private const val KEY_LARGE_GREETING = "large_greeting"
        private const val KEY_WEATHER_ENABLED = "weather_enabled"
        private const val KEY_WEATHER_CITY = "weather_city"
        private const val KEY_CUSTOM_LAT = "custom_lat_bits"
        private const val KEY_CUSTOM_LON = "custom_lon_bits"
        private const val KEY_TRANSPARENT_HEADER_BG = "transparent_header_background"

        internal data class FeedStateFlows(
            val cards: StateFlow<List<FeedCardEntity>>,
            val notesById: StateFlow<Map<String, NoteEntity>>,
            val topLaunchStats: StateFlow<List<AppLaunchStatEntity>>,
            val topFrequentApps: StateFlow<List<AppEntry>>,
            val homeWidgets: StateFlow<List<HomeWidgetEntity>>,
        )

        internal fun buildFeedStateFlows(
            feedCardsFlow: Flow<List<FeedCardEntity>>,
            notesFlow: Flow<List<NoteEntity>>,
            topLaunchStatsFlow: Flow<List<AppLaunchStatEntity>>,
            homeWidgetsFlow: Flow<List<HomeWidgetEntity>>,
            activeAppsFlow: Flow<Map<ComponentKey, AppEntry>>?,
            scope: CoroutineScope,
            defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ): FeedStateFlows {
            val sharing = SharingStarted.WhileSubscribed(FLOW_STOP_TIMEOUT_MS)
            val cards = feedCardsFlow.stateIn(
                scope = scope,
                started = sharing,
                initialValue = emptyList(),
            )
            val notesById = notesFlow
                .map { list -> list.associateBy { it.id } }
                .flowOn(defaultDispatcher)
                .stateIn(
                    scope = scope,
                    started = sharing,
                    initialValue = emptyMap(),
                )
            val topLaunchStats = topLaunchStatsFlow.stateIn(
                scope = scope,
                started = sharing,
                initialValue = emptyList(),
            )
            val topFrequentApps = if (activeAppsFlow != null) {
                combine(topLaunchStats, activeAppsFlow) { stats, activeApps ->
                    stats.mapNotNull { stat ->
                        activeApps[ComponentKey(stat.packageName, stat.className, stat.userSerial)]
                    }
                }
                    .flowOn(defaultDispatcher)
                    .stateIn(
                        scope = scope,
                        started = sharing,
                        initialValue = emptyList(),
                    )
            } else {
                MutableStateFlow<List<AppEntry>>(emptyList()).asStateFlow()
            }
            val homeWidgets = homeWidgetsFlow.stateIn(
                scope = scope,
                started = sharing,
                initialValue = emptyList(),
            )
            return FeedStateFlows(
                cards = cards,
                notesById = notesById,
                topLaunchStats = topLaunchStats,
                topFrequentApps = topFrequentApps,
                homeWidgets = homeWidgets,
            )
        }
    }
}

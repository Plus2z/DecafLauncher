package dev.decaf.launcher.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {

    @Query("SELECT * FROM notes ORDER BY updatedAtMs DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY updatedAtMs DESC")
    suspend fun getNotesOnce(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: String): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotes(notes: List<NoteEntity>)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteNoteById(id: String)

    @Query("DELETE FROM notes")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(notes: List<NoteEntity>) {
        clearAll()
        if (notes.isNotEmpty()) {
            upsertNotes(notes)
        }
    }
}

@Dao
interface FeedCardDao {

    @Query("SELECT * FROM feed_cards ORDER BY position ASC")
    fun observeFeedCards(): Flow<List<FeedCardEntity>>

    @Query("SELECT * FROM feed_cards ORDER BY position ASC")
    suspend fun getFeedCardsOnce(): List<FeedCardEntity>

    @Query("SELECT * FROM feed_cards WHERE id = :id LIMIT 1")
    suspend fun getCardById(id: String): FeedCardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCard(card: FeedCardEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCards(cards: List<FeedCardEntity>)

    @Query("UPDATE feed_cards SET heightDp = :heightDp WHERE id = :id")
    suspend fun updateCardHeight(id: String, heightDp: Float)

    @Query("DELETE FROM feed_cards WHERE id = :id")
    suspend fun deleteCardById(id: String)

    @Query("DELETE FROM feed_cards WHERE noteId = :noteId")
    suspend fun deleteCardsByNoteId(noteId: String)

    @Query("DELETE FROM feed_cards WHERE appWidgetId = :appWidgetId")
    suspend fun deleteCardsByWidgetId(appWidgetId: Int)

    @Query("DELETE FROM feed_cards")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(cards: List<FeedCardEntity>) {
        clearAll()
        if (cards.isNotEmpty()) {
            upsertCards(cards)
        }
    }
}

@Dao
interface AppLaunchStatDao {

    @Query("SELECT * FROM app_launch_stats ORDER BY launchCount DESC, lastLaunchedMs DESC LIMIT :limit")
    fun observeTopLaunched(limit: Int): Flow<List<AppLaunchStatEntity>>

    @Query("SELECT * FROM app_launch_stats ORDER BY launchCount DESC, lastLaunchedMs DESC")
    fun observeAllStats(): Flow<List<AppLaunchStatEntity>>

    @Query("SELECT * FROM app_launch_stats ORDER BY launchCount DESC, lastLaunchedMs DESC")
    suspend fun getAllStatsOnce(): List<AppLaunchStatEntity>

    @Query("SELECT * FROM app_launch_stats WHERE storageKey = :storageKey LIMIT 1")
    suspend fun getStat(storageKey: String): AppLaunchStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStat(stat: AppLaunchStatEntity)

    @Query(
        "UPDATE app_launch_stats SET launchCount = launchCount + 1, lastLaunchedMs = :timestampMs " +
            "WHERE storageKey = :storageKey",
    )
    suspend fun incrementLaunchCount(storageKey: String, timestampMs: Long): Int

    @Transaction
    suspend fun recordLaunch(
        storageKey: String,
        packageName: String,
        className: String,
        userSerial: Long,
        timestampMs: Long,
    ) {
        val updatedRows = incrementLaunchCount(storageKey, timestampMs)
        if (updatedRows == 0) {
            upsertStat(
                AppLaunchStatEntity(
                    storageKey = storageKey,
                    packageName = packageName,
                    className = className,
                    userSerial = userSerial,
                    launchCount = 1,
                    lastLaunchedMs = timestampMs,
                ),
            )
        }
    }

    @Query("DELETE FROM app_launch_stats WHERE storageKey = :storageKey")
    suspend fun deleteStat(storageKey: String)
}

@Dao
interface HomeWidgetDao {

    @Query("SELECT * FROM home_widgets ORDER BY page ASC, row ASC, col ASC")
    fun observeHomeWidgets(): Flow<List<HomeWidgetEntity>>

    @Query("SELECT * FROM home_widgets ORDER BY page ASC, row ASC, col ASC")
    suspend fun getHomeWidgetsOnce(): List<HomeWidgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWidget(widget: HomeWidgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWidgets(widgets: List<HomeWidgetEntity>)

    @Query(
        "UPDATE home_widgets SET page = :page, row = :row, col = :col, spanX = :spanX, spanY = :spanY " +
            "WHERE appWidgetId = :appWidgetId",
    )
    suspend fun updatePlacement(
        appWidgetId: Int,
        page: Int,
        row: Int,
        col: Int,
        spanX: Int,
        spanY: Int,
    )

    @Query("DELETE FROM home_widgets WHERE appWidgetId = :appWidgetId")
    suspend fun deleteWidget(appWidgetId: Int)

    @Query("DELETE FROM home_widgets")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceAll(widgets: List<HomeWidgetEntity>) {
        clearAll()
        if (widgets.isNotEmpty()) {
            upsertWidgets(widgets)
        }
    }
}

package dev.decaf.launcher.core.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class FeedCardType {
    NOTE,
    FREQUENT_APPS,
    CONTACTS,
    APP_WIDGET,
}

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey
    val id: String,
    val content: String,
    val reminderEpochMs: Long? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long,
)

@Entity(tableName = "feed_cards")
data class FeedCardEntity(
    @PrimaryKey
    val id: String,
    val cardType: String,
    val position: Int,
    val heightDp: Float,
    val noteId: String? = null,
    val appWidgetId: Int? = null,
)

@Entity(tableName = "app_launch_stats")
data class AppLaunchStatEntity(
    @PrimaryKey
    val storageKey: String,
    val packageName: String,
    val className: String,
    val userSerial: Long,
    val launchCount: Int,
    val lastLaunchedMs: Long,
)

@Entity(tableName = "home_widgets")
data class HomeWidgetEntity(
    @PrimaryKey
    val appWidgetId: Int,
    val page: Int,
    val row: Int,
    val col: Int,
    val spanX: Int,
    val spanY: Int,
    val providerPackage: String,
    val providerClass: String,
)

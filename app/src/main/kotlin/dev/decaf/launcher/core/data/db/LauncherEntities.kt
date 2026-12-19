package dev.decaf.launcher.core.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "home_items")
data class HomeItemEntity(
    @PrimaryKey
    val id: String,
    val type: String,
    val page: Int,
    val row: Int,
    val col: Int,
    val packageName: String = "",
    val className: String = "",
    val userSerial: Long = 0L,
    val folderTitle: String = "",
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "folder_apps",
    primaryKeys = ["folderId", "packageName", "className", "userSerial"],
)
data class FolderAppEntity(
    val folderId: String,
    val packageName: String,
    val className: String,
    val userSerial: Long,
    val position: Int,
)

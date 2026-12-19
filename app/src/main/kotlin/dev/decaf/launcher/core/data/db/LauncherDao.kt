package dev.decaf.launcher.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface LauncherDao {

    @Query("SELECT * FROM home_items ORDER BY page ASC, row ASC, col ASC, sortOrder ASC")
    fun observeHomeItems(): Flow<List<HomeItemEntity>>

    @Query("SELECT * FROM folder_apps ORDER BY folderId ASC, position ASC")
    fun observeFolderApps(): Flow<List<FolderAppEntity>>

    @Query("SELECT * FROM home_items ORDER BY page ASC, row ASC, col ASC, sortOrder ASC")
    suspend fun getHomeItemsOnce(): List<HomeItemEntity>

    @Query("SELECT * FROM folder_apps ORDER BY folderId ASC, position ASC")
    suspend fun getFolderAppsOnce(): List<FolderAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHomeItems(items: List<HomeItemEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolderApps(apps: List<FolderAppEntity>)

    @Query("DELETE FROM home_items")
    suspend fun clearHomeItems()

    @Query("DELETE FROM folder_apps")
    suspend fun clearFolderApps()

    @Transaction
    suspend fun replaceAll(items: List<HomeItemEntity>, folderApps: List<FolderAppEntity>) {
        clearHomeItems()
        clearFolderApps()
        if (items.isNotEmpty()) insertHomeItems(items)
        if (folderApps.isNotEmpty()) insertFolderApps(folderApps)
    }

    @Query("UPDATE home_items SET folderTitle = :title WHERE id = :folderId")
    suspend fun updateFolderTitle(folderId: String, title: String)
}

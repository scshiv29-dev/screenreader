package com.readerh.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "library_items", indices = [Index(value = ["library", "sha256"], unique = true)])
data class LibraryItem(
    @PrimaryKey val id: String,
    val library: String,
    val format: String,
    val title: String,
    val author: String,
    val sourceId: Long? = null,
    val tags: String = "",
    val pageCount: Int,
    val byteCount: Long,
    val sha256: String,
    val manifest: String,
    val createdAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long = 0,
    val currentPage: Int = 0,
    val chapter: Int = 0,
    val chapterPageCount: Int = 1,
    val progress: Float = 0f,
    val favorite: Boolean = false,
)

@Entity(tableName = "bookmarks", primaryKeys = ["itemId", "chapter", "page"])
data class Bookmark(val itemId: String, val chapter: Int, val page: Int, val label: String, val createdAt: Long = System.currentTimeMillis())

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library_items WHERE library = :library ORDER BY lastOpenedAt DESC, createdAt DESC")
    fun observeLibrary(library: String): Flow<List<LibraryItem>>
    @Query("SELECT * FROM library_items WHERE id = :id")
    suspend fun get(id: String): LibraryItem?
    @Query("SELECT * FROM library_items WHERE library = :library AND sha256 = :hash LIMIT 1")
    suspend fun findDuplicate(library: String, hash: String): LibraryItem?
    @Insert suspend fun insert(item: LibraryItem)
    @Query("UPDATE library_items SET favorite = :favorite WHERE id = :id")
    suspend fun favorite(id: String, favorite: Boolean)
    @Query("UPDATE library_items SET currentPage = :page, chapter = :chapter, chapterPageCount = :chapterPages, progress = :progress, lastOpenedAt = :time WHERE id = :id")
    suspend fun savePosition(id: String, page: Int, chapter: Int, chapterPages: Int, progress: Float, time: Long)
    @Query("DELETE FROM library_items WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT * FROM bookmarks WHERE itemId = :id ORDER BY chapter, page")
    fun observeBookmarks(id: String): Flow<List<Bookmark>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addBookmark(bookmark: Bookmark)
    @Query("DELETE FROM bookmarks WHERE itemId = :id AND chapter = :chapter AND page = :page")
    suspend fun removeBookmark(id: String, chapter: Int, page: Int)
    @Query("DELETE FROM bookmarks WHERE itemId = :id") suspend fun deleteBookmarks(id: String)
}

@Database(entities = [LibraryItem::class, Bookmark::class], version = 1, exportSchema = false)
abstract class ReaderDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    companion object {
        fun create(context: Context, name: String = "reader.db") = Room.databaseBuilder(context, ReaderDatabase::class.java, name).build()
    }
}

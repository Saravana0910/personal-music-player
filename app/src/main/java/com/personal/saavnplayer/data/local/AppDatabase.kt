package com.personal.saavnplayer.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Room
import androidx.room.RoomDatabase

@Entity(tableName = "favorite_songs")
data class FavoriteSongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val artistNames: String,
    val primaryArtistId: String?,
    val albumId: String?,
    val albumName: String?,
    val durationSec: Long,
    val language: String?,
    val artworkSmallUrl: String?,
    val artworkLargeUrl: String?,
    val streamVariantsJson: String,
    val has320KbpsFlag: Boolean,
    val addedAt: Long
)

@Entity(tableName = "recent_plays")
data class RecentPlayEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String,
    val artistNames: String,
    val primaryArtistId: String?,
    val albumId: String?,
    val albumName: String?,
    val durationSec: Long,
    val language: String?,
    val artworkSmallUrl: String?,
    val artworkLargeUrl: String?,
    val streamVariantsJson: String,
    val has320KbpsFlag: Boolean,
    val playedAt: Long
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long
)

@Database(
    entities = [
        FavoriteSongEntity::class,
        RecentPlayEntity::class,
        SearchHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "personal_music_player.db"
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
    }
}

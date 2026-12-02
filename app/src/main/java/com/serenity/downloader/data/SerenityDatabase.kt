package com.serenity.downloader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class DownloadConverters {
    @TypeConverter
    fun fromStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): DownloadStatus = DownloadStatus.valueOf(value)
}

@Database(
    entities = [DownloadItem::class, DownloadChunk::class],
    version = 2,
    exportSchema = false
)
@TypeConverters(DownloadConverters::class)
abstract class SerenityDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao

    companion object {
        @Volatile
        private var instance: SerenityDatabase? = null

        fun getInstance(context: Context): SerenityDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SerenityDatabase::class.java,
                    "serenity_downloader.db"
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
        }
    }
}

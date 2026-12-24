package com.saytype.android.core.storage

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<HistoryEntry>>

    @Query("SELECT * FROM history WHERE id = :id")
    suspend fun get(id: Long): HistoryEntry?

    @Insert
    suspend fun insert(entry: HistoryEntry): Long

    @Update
    suspend fun update(entry: HistoryEntry)

    @Delete
    suspend fun delete(entry: HistoryEntry)

    @Query("SELECT * FROM history WHERE createdAt < :cutoff")
    suspend fun olderThan(cutoff: Long): List<HistoryEntry>

    @Query("DELETE FROM history WHERE createdAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)
}

@Dao
interface DictionaryDao {
    @Query("SELECT * FROM dictionary ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DictionaryTerm>>

    @Query("SELECT term FROM dictionary ORDER BY createdAt")
    suspend fun terms(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(term: DictionaryTerm): Long

    @Update
    suspend fun update(term: DictionaryTerm)

    @Query("DELETE FROM dictionary WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)
}

@Database(entities = [HistoryEntry::class, DictionaryTerm::class], version = 1, exportSchema = true)
@TypeConverters(VoiceModeCodec::class)
abstract class OtDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao

    abstract fun dictionary(): DictionaryDao

    companion object {
        fun create(context: Context): OtDatabase =
            Room.databaseBuilder(context, OtDatabase::class.java, "saytype.db").build()
    }
}

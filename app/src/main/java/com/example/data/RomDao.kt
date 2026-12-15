package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RomDao {
    @Query("SELECT * FROM cached_roms ORDER BY lastPlayedMs DESC, title ASC")
    fun observeAllRoms(): Flow<List<RomEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(roms: List<RomEntity>)

    @Query("UPDATE cached_roms SET lastPlayedMs = :timestamp WHERE uriString = :uriString")
    suspend fun updateLastPlayed(uriString: String, timestamp: Long)

    @Query("DELETE FROM cached_roms WHERE treeUriString = :treeUriString")
    suspend fun deleteByTreeUri(treeUriString: String)

    @Query("DELETE FROM cached_roms")
    suspend fun clearAll()
}

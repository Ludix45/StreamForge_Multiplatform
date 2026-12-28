package com.example.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EpisodeProgressDao {
    @Query("SELECT * FROM episode_progress ORDER BY timestamp DESC")
    fun getAll(): Flow<List<EpisodeProgress>>

    @Query("SELECT * FROM episode_progress WHERE provider = :provider AND mediaId = :mediaId AND seasonNumber = :seasonNumber AND episodeId = :episodeId LIMIT 1")
    suspend fun get(
        provider: String,
        mediaId: Long,
        seasonNumber: Int,
        episodeId: Long
    ): EpisodeProgress?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: EpisodeProgress)

    @Query("DELETE FROM episode_progress")
    suspend fun deleteAll()

    @Query("DELETE FROM episode_progress WHERE provider = :provider AND mediaId = :mediaId")
    suspend fun deleteForMedia(provider: String, mediaId: Long)
}

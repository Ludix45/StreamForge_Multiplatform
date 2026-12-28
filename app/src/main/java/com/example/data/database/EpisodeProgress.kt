package com.example.data.database

import androidx.room.Entity

/**
 * Salva il punto di avanzamento di ogni singolo episodio, così che la lista episodi
 * e la tendina del player possano mostrare la barra di completamento di ognuno.
 */
@Entity(
    tableName = "episode_progress",
    primaryKeys = ["provider", "mediaId", "seasonNumber", "episodeId"]
)
data class EpisodeProgress(
    val provider: String,
    val mediaId: Long,
    val seasonNumber: Int,
    val episodeId: Long,
    val episodeNumber: Int,
    val positionMillis: Long,
    val durationMillis: Long,
    val timestamp: Long
) {
    val fraction: Float
        get() = if (durationMillis > 0L) {
            (positionMillis.toFloat() / durationMillis.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val isCompleted: Boolean
        get() = durationMillis > 0L && (
            positionMillis >= durationMillis - 5_000L || fraction >= 0.95f
        )
}

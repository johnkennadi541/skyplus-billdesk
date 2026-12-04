package com.skyplus.billdesk.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.skyplus.billdesk.data.db.entity.SyncOutboxEntity

@Dao
interface SyncOutboxDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun enqueue(entry: SyncOutboxEntity): Long

  /** The oldest unsent changes, so the cloud sees them in the order they happened. */
  @Query(
    "SELECT * FROM sync_outbox WHERE syncedAtEpochMillis IS NULL " +
      "ORDER BY enqueuedAtEpochMillis, id LIMIT :limit",
  )
  suspend fun pending(limit: Int): List<SyncOutboxEntity>

  @Query("SELECT COUNT(*) FROM sync_outbox WHERE syncedAtEpochMillis IS NULL")
  suspend fun pendingCount(): Int

  @Query("UPDATE sync_outbox SET syncedAtEpochMillis = :at WHERE id = :id")
  suspend fun markSynced(id: Long, at: Long)

  @Query("UPDATE sync_outbox SET attempts = attempts + 1, lastError = :error WHERE id = :id")
  suspend fun markFailed(id: Long, error: String)

  /** Rows that have failed too often to keep retrying silently. */
  @Query("SELECT COUNT(*) FROM sync_outbox WHERE syncedAtEpochMillis IS NULL AND attempts >= :maxAttempts")
  suspend fun stuckCount(maxAttempts: Int): Int
}

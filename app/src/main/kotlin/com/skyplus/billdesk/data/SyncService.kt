package com.skyplus.billdesk.data

import androidx.room.withTransaction
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.SyncOutboxEntity

/** What the app asks the cloud to do, without knowing which cloud it is. */
interface RemoteSyncGateway {
  /**
   * Pushes a batch. Returns null on success, or a message describing what went
   * wrong. Throwing is also treated as a failure, so a network exception needs no
   * special handling here.
   */
  suspend fun push(items: List<SyncOutboxEntity>): String?
}

/** The result of one attempt to drain the outbox. */
data class SyncRun(
  val sent: Int,
  val failed: Int,
  val error: String? = null,
)

/**
 * Sends what the shop has done to the cloud, when there is a cloud and a network.
 *
 * The rule this exists to protect: **selling must never depend on the network**. A
 * bill is written locally and an outbox row with it, in one transaction. If the
 * push fails, the bill is still saved and the row stays queued; the next run tries
 * again. Nothing is ever deleted because it could not be sent.
 *
 * A row that has failed [maxAttempts] times is left alone rather than retried
 * forever: something is wrong with that row specifically, and a silent infinite
 * retry hides it.
 */
class SyncService(
  private val database: AppDatabase,
  private val gateway: RemoteSyncGateway,
  private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
  private val batchSize: Int = DEFAULT_BATCH,
) {

  suspend fun pendingCount(): Int = database.syncOutboxDao().pendingCount()

  suspend fun stuckCount(): Int = database.syncOutboxDao().stuckCount(maxAttempts)

  suspend fun runOnce(nowMillis: Long = System.currentTimeMillis()): SyncRun {
    val batch = database.syncOutboxDao().pending(batchSize).filter { it.attempts < maxAttempts }
    if (batch.isEmpty()) return SyncRun(sent = 0, failed = 0)

    val error =
      try {
        gateway.push(batch)
      } catch (throwable: Throwable) {
        throwable.message ?: "The cloud did not answer"
      }

    if (error == null) {
      database.withTransaction {
        batch.forEach { database.syncOutboxDao().markSynced(it.id, nowMillis) }
      }
      return SyncRun(sent = batch.size, failed = 0)
    }

    database.withTransaction {
      batch.forEach { database.syncOutboxDao().markFailed(it.id, error) }
    }
    return SyncRun(sent = 0, failed = batch.size, error = error)
  }

  companion object {
    const val DEFAULT_MAX_ATTEMPTS = 5
    const val DEFAULT_BATCH = 50
  }
}

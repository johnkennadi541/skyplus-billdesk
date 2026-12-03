package com.skyplus.billdesk.data

import androidx.room.withTransaction
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.StockMovementEntity

/**
 * The only place stock changes.
 *
 * Rules 8 and 9 of docs/database-schema.md live here, in one function, so no
 * caller can forget them:
 *
 * - **A movement row and the running total are written in one transaction.** A
 *   crash between them would leave a total with no history, or history with no
 *   total, and neither is reconcilable.
 * - **Stock may not go below zero.** A negative total is not a correction, it is
 *   a bug; a correction is a movement with a positive quantity and a note.
 */
class StockService(private val database: AppDatabase) {

  suspend fun applyMovement(movement: StockMovementEntity): Long = database.withTransaction {
    val item =
      database.inventoryDao().itemById(movement.inventoryItemId)
        ?: error("Unknown inventory item ${movement.inventoryItemId}")

    val updated = item.quantityBase + movement.quantityBase
    require(updated >= 0) {
      "Stock may not go below zero: ${item.name} has ${item.quantityBase}, movement ${movement.quantityBase}"
    }

    val id = database.inventoryDao().insertMovement(movement)
    database.inventoryDao().setQuantity(item.id, updated)
    id
  }
}

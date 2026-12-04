package com.skyplus.billdesk.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.skyplus.billdesk.data.db.entity.AuditLogEntity
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import com.skyplus.billdesk.data.db.entity.CategoryEntity
import com.skyplus.billdesk.data.db.entity.InventoryItemEntity
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.data.db.entity.OrderEntity
import com.skyplus.billdesk.data.db.entity.OrderItemEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import com.skyplus.billdesk.data.db.entity.SettingEntity
import com.skyplus.billdesk.data.db.entity.StockMovementEntity
import com.skyplus.billdesk.data.db.entity.UserEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insert(user: UserEntity): Long

  @Update suspend fun update(user: UserEntity)

  @Query("SELECT * FROM users WHERE id = :id") suspend fun byId(id: Long): UserEntity?

  @Query("SELECT * FROM users") fun observeAll(): Flow<List<UserEntity>>

  @Query("UPDATE users SET failedAttempts = :attempts, lockedUntilEpochMillis = :lockedUntil WHERE id = :id")
  suspend fun recordFailedAttempt(id: Long, attempts: Int, lockedUntil: Long?)
}

@Dao
interface MenuDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertCategory(category: CategoryEntity): Long

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertMenuItem(item: MenuItemEntity): Long

  /** Soft delete only: old bills and old lines must still resolve. */
  @Query("UPDATE categories SET isActive = 0 WHERE id = :id")
  suspend fun deactivateCategory(id: Long)

  @Query("UPDATE menu_items SET isActive = 0 WHERE id = :id")
  suspend fun deactivateMenuItem(id: Long)

  @Query("SELECT * FROM categories WHERE isActive = 1 ORDER BY sortOrder, name")
  fun observeActiveCategories(): Flow<List<CategoryEntity>>

  @Query("SELECT * FROM menu_items WHERE isActive = 1 ORDER BY name")
  fun observeActiveMenuItems(): Flow<List<MenuItemEntity>>

  @Query("SELECT * FROM categories WHERE isActive = 1 ORDER BY sortOrder, name")
  suspend fun activeCategories(): List<CategoryEntity>

  @Query("SELECT * FROM menu_items WHERE isActive = 1 ORDER BY name")
  suspend fun activeMenuItems(): List<MenuItemEntity>

  /** Every item, including the ones switched off, for the menu screen. */
  @Query("SELECT * FROM menu_items ORDER BY code")
  suspend fun allMenuItems(): List<MenuItemEntity>

  /**
   * Editing an item changes the menu, never a bill: bills keep their own copy of the
   * name and price, so a price change today cannot rewrite last week's takings.
   */
  @Query(
    "UPDATE menu_items SET name = :name, pricePaise = :pricePaise, " +
      "taxPercentHundredths = :taxPercentHundredths, isActive = :isActive WHERE id = :id",
  )
  suspend fun updateItem(
    id: Long,
    name: String,
    pricePaise: Long,
    taxPercentHundredths: Long,
    isActive: Boolean,
  )

  @Query("SELECT code FROM menu_items")
  suspend fun allCodes(): List<String>

  @Query("SELECT * FROM menu_items WHERE code = :code LIMIT 1")
  suspend fun byCode(code: String): MenuItemEntity?

  @Query("SELECT * FROM menu_items WHERE id = :id") suspend fun byId(id: Long): MenuItemEntity?
}

@Dao
interface OrderDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertOrder(order: OrderEntity): Long

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertLine(line: OrderItemEntity): Long

  @Query("SELECT * FROM order_items WHERE orderId = :orderId ORDER BY id")
  suspend fun linesFor(orderId: Long): List<OrderItemEntity>

  @Query("UPDATE orders SET closedAtEpochMillis = :closedAt WHERE id = :orderId")
  suspend fun close(orderId: Long, closedAt: Long)

  @Query("SELECT * FROM orders WHERE closedAtEpochMillis IS NULL ORDER BY openedAtEpochMillis")
  fun observeOpenOrders(): Flow<List<OrderEntity>>
}

/**
 * Bills are written once. The only later change this DAO allows is voiding, in a
 * single targeted statement, so no code path can rewrite a bill's money.
 */
@Dao
interface BillDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertBill(bill: BillEntity): Long

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertLines(lines: List<BillItemEntity>): List<Long>

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertPayment(payment: PaymentEntity): Long

  @Query("SELECT * FROM bills WHERE billNumber = :billNumber LIMIT 1")
  suspend fun byNumber(billNumber: String): BillEntity?

  @Query("SELECT * FROM bills WHERE id = :id") suspend fun byId(id: Long): BillEntity?

  @Query("SELECT * FROM bill_items WHERE billId = :billId ORDER BY id")
  suspend fun linesFor(billId: Long): List<BillItemEntity>

  @Query("SELECT * FROM payments WHERE billId = :billId ORDER BY id")
  suspend fun paymentsFor(billId: Long): List<PaymentEntity>

  @Query("SELECT * FROM payments WHERE billId IN (:billIds)")
  suspend fun paymentsForBills(billIds: List<Long>): List<PaymentEntity>

  @Query("SELECT * FROM bills ORDER BY createdAtEpochMillis DESC")
  fun observeAll(): Flow<List<BillEntity>>

  /**
   * What sold, from the frozen lines rather than the live menu: a bill keeps the
   * name and price it was sold at, so a later price change cannot rewrite history.
   * Voided bills are excluded.
   */
  @Query(
    """
    SELECT bi.nameSnapshot AS name,
           SUM(bi.quantity) AS quantity,
           SUM(bi.unitPricePaise * bi.quantity) AS revenuePaise
    FROM bill_items bi
    JOIN bills b ON b.id = bi.billId
    WHERE b.createdAtEpochMillis BETWEEN :fromMillis AND :toMillis
      AND b.voidedAtEpochMillis IS NULL
    GROUP BY bi.nameSnapshot
    ORDER BY revenuePaise DESC
    """,
  )
  suspend fun itemSalesBetween(fromMillis: Long, toMillis: Long): List<ItemSalesRow>

  /** Bills and takings by the hour of the local day, for staffing decisions. */
  @Query(
    """
    SELECT CAST(strftime('%H', b.createdAtEpochMillis / 1000, 'unixepoch', 'localtime') AS INTEGER) AS hour,
           COUNT(*) AS billCount,
           SUM(b.grandTotalPaise) AS revenuePaise
    FROM bills b
    WHERE b.createdAtEpochMillis BETWEEN :fromMillis AND :toMillis
      AND b.voidedAtEpochMillis IS NULL
    GROUP BY hour
    ORDER BY hour
    """,
  )
  suspend fun hourlySalesBetween(fromMillis: Long, toMillis: Long): List<HourlySalesRow>

  @Query("SELECT * FROM bills WHERE createdAtEpochMillis BETWEEN :fromMillis AND :toMillis ORDER BY createdAtEpochMillis DESC")
  suspend fun billsBetween(fromMillis: Long, toMillis: Long): List<BillEntity>

  @Query("SELECT * FROM bills WHERE createdAtEpochMillis BETWEEN :fromMillis AND :toMillis ORDER BY createdAtEpochMillis DESC")
  fun observeBillsBetween(fromMillis: Long, toMillis: Long): Flow<List<BillEntity>>

  @Query("SELECT COUNT(*) FROM bills") suspend fun count(): Int

  /** The only mutation a saved bill may have. Idempotent: a second void changes nothing. */
  @Query(
    "UPDATE bills SET voidedBy = :role, voidedAtEpochMillis = :at " +
      "WHERE id = :id AND voidedAtEpochMillis IS NULL",
  )
  suspend fun voidOnce(id: Long, role: String, at: Long): Int
}

@Dao
interface InventoryDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertItem(item: InventoryItemEntity): Long

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertMovement(movement: StockMovementEntity): Long

  @Query("SELECT * FROM inventory_items WHERE isActive = 1 ORDER BY name")
  suspend fun activeItems(): List<InventoryItemEntity>

  @Query("SELECT * FROM inventory_items WHERE id = :id") suspend fun itemById(id: Long): InventoryItemEntity?

  @Query("SELECT * FROM inventory_items WHERE isActive = 1 ORDER BY name")
  fun observeActiveItems(): Flow<List<InventoryItemEntity>>

  @Query("SELECT * FROM stock_movements WHERE inventoryItemId = :itemId ORDER BY atEpochMillis DESC")
  suspend fun movementsFor(itemId: Long): List<StockMovementEntity>

  @Query("UPDATE inventory_items SET quantityBase = :quantityBase WHERE id = :id")
  suspend fun setQuantity(id: Long, quantityBase: Long)

  @Query("UPDATE inventory_items SET isActive = 0 WHERE id = :id")
  suspend fun deactivate(id: Long)

}

@Dao
interface SettingsDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun put(setting: SettingEntity)

  @Query("SELECT value FROM settings WHERE key = :key") suspend fun get(key: String): String?
}

@Dao
interface AuditDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun record(entry: AuditLogEntity): Long

  @Query("SELECT * FROM audit_log ORDER BY atEpochMillis DESC LIMIT :limit")
  suspend fun recent(limit: Int): List<AuditLogEntity>
}

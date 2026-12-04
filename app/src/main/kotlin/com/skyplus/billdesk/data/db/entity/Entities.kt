package com.skyplus.billdesk.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The twelve tables from docs/database-schema.md, written as Room entities.
 *
 * Two rules from that document are load-bearing here and are repeated because a
 * later edit must not quietly break them:
 *
 * 1. **Money is Long paise.** No Double, no Float, no REAL column, anywhere.
 * 2. **Bills are immutable apart from voiding.** There is no update path that
 *    rewrites a saved bill's money; only [BillEntity.voidedBy] and
 *    [BillEntity.voidedAtEpochMillis] may be set afterwards, and the DAO does
 *    that in one targeted statement so nothing else can drift.
 *
 * Ids are Long auto-increment, matching the domain models. The Postgres schema
 * uses uuids for cloud sync; that mapping belongs to the sync layer, not here.
 */

/** A profile that can operate the till. PIN is stored as a hash with a salt, never clear. */
@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String,
    val authMethod: String,
    val googleSubject: String? = null,
    val email: String? = null,
    val displayName: String,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val failedAttempts: Int = 0,
    val lockedUntilEpochMillis: Long? = null,
)

@Entity(tableName = "categories", indices = [Index(value = ["name"], unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0,
    val isActive: Boolean = true,
)

@Entity(
    tableName = "menu_items",
    indices = [Index(value = ["code"], unique = true), Index(value = ["categoryId"])],
)
data class MenuItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val name: String,
    val categoryId: Long,
    val pricePaise: Long,
    /**
     * Tax percentage stored as hundredths of a percent: 5.00% is 500, 12.50% is
     * 1250. Kept as an integer so no percentage ever enters the database as a
     * floating point number.
     */
    val taxPercentHundredths: Long = 0,
    val isActive: Boolean = true,
)

/** A live order, before it becomes a bill. */
@Entity(tableName = "orders", indices = [Index(value = ["closedAtEpochMillis"])])
data class OrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderType: String,
    val tableNumber: String? = null,
    val openedAtEpochMillis: Long,
    val closedAtEpochMillis: Long? = null,
)

@Entity(tableName = "order_items", indices = [Index(value = ["orderId"])])
data class OrderItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderId: Long,
    val menuItemId: Long,
    val quantity: Int,
    val note: String = "",
)

/** A saved bill. Never deleted; voiding stamps who and when. */
@Entity(
    tableName = "bills",
    indices = [Index(value = ["billNumber"], unique = true), Index(value = ["createdAtEpochMillis"])],
)
data class BillEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val billNumber: String,
    val createdAtEpochMillis: Long,
    val orderType: String,
    val tableNumber: String? = null,
    val subtotalPaise: Long,
    val taxPaise: Long,
    val serviceChargePaise: Long,
    val discountPaise: Long,
    val grandTotalPaise: Long,
    val paymentMode: String? = null,
    val createdByRole: String,
    val discountAppliedBy: String? = null,
    val voidedBy: String? = null,
    val voidedAtEpochMillis: Long? = null,
)

/** Frozen copy of a sold line: the name and price at the moment of sale. */
@Entity(tableName = "bill_items", indices = [Index(value = ["billId"])])
data class BillItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val billId: Long,
    val menuItemId: Long,
    val nameSnapshot: String,
    val unitPricePaise: Long,
    val quantity: Int,
    val note: String = "",
    /**
     * Which payer this line belongs to when a table splits the bill. 0 for an
     * ordinary bill; 0, 1, 2... when two or three people pay separately. The line
     * itself never changes owner once saved, so the split stays explainable.
     */
    val payerIndex: Int = 0,
)

@Entity(tableName = "payments", indices = [Index(value = ["billId"])])
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val billId: Long,
    val mode: String,
    val amountPaise: Long,
    val paidAtEpochMillis: Long,
)

@Entity(tableName = "inventory_items")
data class InventoryItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val unit: String,
    val quantityBase: Long,
    val reorderLevelBase: Long = 0,
    val costPerBasePaise: Long = 0,
    val isActive: Boolean = true,
)

@Entity(
    tableName = "stock_movements",
    indices = [Index(value = ["inventoryItemId", "atEpochMillis"])],
)
data class StockMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val inventoryItemId: Long,
    val type: String,
    val quantityBase: Long,
    val atEpochMillis: Long,
    val byRole: String,
    val note: String = "",
)

@Entity(tableName = "settings")
data class SettingEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "audit_log", indices = [Index(value = ["atEpochMillis"])])
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val atEpochMillis: Long,
    val role: String,
    val action: String,
    val detail: String = "",
)

/**
 * A customer the shop gives credit to.
 *
 * Khata is how a neighbourhood restaurant actually runs: the regular who eats now
 * and settles at the end of the month. The customer row holds the name and phone;
 * the money is never stored here, only derived from [CreditEntryEntity] rows, so a
 * balance can always be re-explained line by line.
 */
@Entity(tableName = "customers", indices = [Index(value = ["phone"], unique = true)])
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val createdAtEpochMillis: Long,
    val isActive: Boolean = true,
)

/**
 * One movement on a khata: either the shop gave credit (a bill left unpaid) or the
 * customer paid something back. Amounts are always positive; [type] carries the sign.
 */
@Entity(tableName = "credit_entries", indices = [Index(value = ["customerId", "atEpochMillis"])])
data class CreditEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val billId: Long? = null,
    val type: String,
    val amountPaise: Long,
    val atEpochMillis: Long,
    val byRole: String,
    val note: String = "",
)

/**
 * One change waiting to reach the cloud.
 *
 * The shop keeps selling when the internet is down, so a change cannot be sent at
 * the moment it happens — it is written here first, in the same transaction as the
 * change itself, and pushed later. Losing this row means losing the fact that
 * something needs sending, which is why it is written with the bill and not after it.
 */
@Entity(tableName = "sync_outbox", indices = [Index(value = ["syncedAtEpochMillis", "enqueuedAtEpochMillis"])])
data class SyncOutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entityType: String,
    val entityId: Long,
    val operation: String,
    val enqueuedAtEpochMillis: Long,
    val attempts: Int = 0,
    val lastError: String? = null,
    val syncedAtEpochMillis: Long? = null,
)

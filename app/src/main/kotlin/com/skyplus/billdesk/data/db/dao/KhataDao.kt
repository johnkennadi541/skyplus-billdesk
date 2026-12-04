package com.skyplus.billdesk.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.skyplus.billdesk.data.db.entity.CreditEntryEntity
import com.skyplus.billdesk.data.db.entity.CustomerEntity
import kotlinx.coroutines.flow.Flow

/** One customer with their outstanding balance, computed from the entries. */
data class KhataRow(
  val id: Long,
  val name: String,
  val phone: String,
  val balancePaise: Long,
  val lastActivityEpochMillis: Long,
)

@Dao
interface KhataDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertCustomer(customer: CustomerEntity): Long

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertEntry(entry: CreditEntryEntity): Long

  @Query("SELECT * FROM customers WHERE id = :id") suspend fun customerById(id: Long): CustomerEntity?

  @Query("SELECT * FROM customers WHERE phone = :phone LIMIT 1")
  suspend fun customerByPhone(phone: String): CustomerEntity?

  @Query("SELECT * FROM credit_entries WHERE customerId = :customerId ORDER BY atEpochMillis DESC")
  suspend fun entriesFor(customerId: Long): List<CreditEntryEntity>

  /**
   * The balance is derived, never stored: credit adds, a payment subtracts. A stored
   * balance is a number that can drift from its own history, and then nobody can say
   * why the book says ₹4,200.
   */
  @Query(
    """
    SELECT c.id AS id,
           c.name AS name,
           c.phone AS phone,
           COALESCE(SUM(CASE WHEN e.type = 'CREDIT' THEN e.amountPaise ELSE -e.amountPaise END), 0) AS balancePaise,
           COALESCE(MAX(e.atEpochMillis), 0) AS lastActivityEpochMillis
    FROM customers c
    LEFT JOIN credit_entries e ON e.customerId = c.id
    WHERE c.isActive = 1
    GROUP BY c.id
    ORDER BY balancePaise DESC, c.name
    """,
  )
  suspend fun customersWithBalance(): List<KhataRow>

  @Query(
    """
    SELECT c.id AS id, c.name AS name, c.phone AS phone,
           COALESCE(SUM(CASE WHEN e.type = 'CREDIT' THEN e.amountPaise ELSE -e.amountPaise END), 0) AS balancePaise,
           COALESCE(MAX(e.atEpochMillis), 0) AS lastActivityEpochMillis
    FROM customers c
    LEFT JOIN credit_entries e ON e.customerId = c.id
    WHERE c.isActive = 1
    GROUP BY c.id
    ORDER BY balancePaise DESC, c.name
    """,
  )
  fun observeCustomersWithBalance(): Flow<List<KhataRow>>

  @Query("UPDATE customers SET isActive = 0 WHERE id = :id")
  suspend fun deactivate(id: Long)
}

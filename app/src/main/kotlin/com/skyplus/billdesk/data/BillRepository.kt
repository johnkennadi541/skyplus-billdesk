package com.skyplus.billdesk.data

import androidx.room.withTransaction
import com.skyplus.billdesk.billing.BillingEngine
import com.skyplus.billdesk.billing.BillingLine
import com.skyplus.billdesk.billing.BillTotals
import com.skyplus.billdesk.billing.Discount
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import com.skyplus.billdesk.data.db.entity.SettingEntity
import com.skyplus.billdesk.model.OrderType
import com.skyplus.billdesk.model.PaymentMode
import com.skyplus.billdesk.model.UserRole

/** One line in the cashier's cart, before it becomes a bill. */
data class CartLine(
  val menuItemId: Long,
  val name: String,
  val unitPricePaise: Long,
  val quantity: Int,
  val taxPercent: Double = 0.0,
  val note: String = "",
) {
  init {
    require(quantity > 0) { "Quantity must be at least 1" }
  }

  val lineTotalPaise: Long get() = unitPricePaise * quantity

  fun withQuantity(newQuantity: Int): CartLine =
    copy(quantity = newQuantity.coerceAtLeast(1))

  fun toBillingLine(): BillingLine =
    BillingLine(unitPricePaise = unitPricePaise, quantity = quantity, taxPercent = taxPercent)
}

/**
 * Turns a cart into a saved bill, in one transaction.
 *
 * Three things happen together or not at all:
 *
 * 1. the bill number is taken and the counter moves on;
 * 2. the bill, its frozen lines and its payment row are written;
 * 3. the totals come from [BillingEngine], never from the UI.
 *
 * The bill number is a per-device sequence stored in `settings`, and the unique
 * index on `bills.billNumber` is the backstop: if anything ever tried to reuse a
 * number, the insert fails and the whole transaction rolls back rather than
 * printing two bills with the same number.
 */
class BillRepository(private val database: AppDatabase) {

  suspend fun saveBill(
    lines: List<CartLine>,
    orderType: OrderType,
    tableNumber: String?,
    discount: Discount,
    serviceChargePercent: Double,
    paymentMode: PaymentMode,
    createdByRole: UserRole,
    discountAppliedBy: UserRole? = null,
    nowMillis: Long = System.currentTimeMillis(),
  ): Long = database.withTransaction {
    require(lines.isNotEmpty()) { "A bill needs at least one line" }

    val totals: BillTotals =
      BillingEngine.compute(
        lines = lines.map { it.toBillingLine() },
        discount = discount,
        serviceChargePercent = serviceChargePercent,
      )

    val billNumber = nextBillNumber()
    val billId =
      database
        .billDao()
        .insertBill(
          BillEntity(
            billNumber = billNumber,
            createdAtEpochMillis = nowMillis,
            orderType = orderType.name,
            tableNumber = tableNumber,
            subtotalPaise = totals.subtotalPaise,
            taxPaise = totals.taxPaise,
            serviceChargePaise = totals.serviceChargePaise,
            discountPaise = totals.discountPaise,
            grandTotalPaise = totals.grandTotalPaise,
            paymentMode = paymentMode.name,
            createdByRole = createdByRole.name,
            discountAppliedBy = if (totals.discountPaise > 0) discountAppliedBy?.name else null,
          ),
        )

    database
      .billDao()
      .insertLines(
        lines.map { line ->
          BillItemEntity(
            billId = billId,
            menuItemId = line.menuItemId,
            nameSnapshot = line.name,
            unitPricePaise = line.unitPricePaise,
            quantity = line.quantity,
            note = line.note,
          )
        },
      )

    database
      .billDao()
      .insertPayment(
        PaymentEntity(
          billId = billId,
          mode = paymentMode.name,
          amountPaise = totals.grandTotalPaise,
          paidAtEpochMillis = nowMillis,
        ),
      )

    billId
  }

  /** "B-000001", "B-000002", ... Sequential per device, as the schema requires. */
  suspend fun nextBillNumber(): String {
    val stored = database.settingsDao().get(KEY_NEXT_BILL_NUMBER)
    val next = stored?.toLongOrNull() ?: 1L
    database.settingsDao().put(SettingEntity(key = KEY_NEXT_BILL_NUMBER, value = (next + 1).toString()))
    return "B-" + next.toString().padStart(6, '0')
  }

  private companion object {
    const val KEY_NEXT_BILL_NUMBER = "next_bill_number"
  }
}

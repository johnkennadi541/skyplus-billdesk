package com.skyplus.billdesk.data

import androidx.room.withTransaction
import com.skyplus.billdesk.billing.BillTotals
import com.skyplus.billdesk.billing.BillingEngine
import com.skyplus.billdesk.billing.BillingLine
import com.skyplus.billdesk.billing.Discount
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import com.skyplus.billdesk.data.db.entity.SettingEntity
import com.skyplus.billdesk.data.db.entity.SyncOutboxEntity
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
  /** Which person at the table this line belongs to. 0 when the bill is not split. */
  val payerIndex: Int = 0,
) {
  init {
    require(quantity > 0) { "Quantity must be at least 1" }
  }

  val lineTotalPaise: Long get() = unitPricePaise * quantity

  fun withQuantity(newQuantity: Int): CartLine = copy(quantity = newQuantity.coerceAtLeast(1))

  fun withPayer(index: Int): CartLine = copy(payerIndex = index.coerceAtLeast(0))

  fun toBillingLine(): BillingLine =
    BillingLine(unitPricePaise = unitPricePaise, quantity = quantity, taxPercent = taxPercent)
}

/**
 * One payment against a bill. A bill may have more than one: a customer paying
 * ₹500 in cash and the rest by UPI is one bill with two payment rows.
 */
data class PaymentSplit(
  val mode: PaymentMode,
  val amountPaise: Long,
) {
  init {
    require(amountPaise > 0) { "A payment must be more than zero" }
  }
}

/**
 * Turns a cart into a saved bill, in one transaction.
 *
 * Three things happen together or not at all:
 *
 * 1. the bill number is taken and the counter moves on;
 * 2. the bill, its frozen lines and every payment row are written;
 * 3. the totals come from [BillingEngine], never from the UI.
 *
 * The bill number is a per-device sequence stored in `settings`, and the unique
 * index on `bills.billNumber` is the backstop: if anything ever tried to reuse a
 * number, the insert fails and the whole transaction rolls back rather than
 * printing two bills with the same number.
 *
 * The payments must add up to the bill exactly. A till that accepts ₹700 against
 * an ₹800 bill and records it as paid is a till whose day total is a lie, so the
 * mismatch is refused before anything is written.
 */
class BillRepository(private val database: AppDatabase) {

  /** A bill paid in one way. The amount is the bill total, known inside the transaction. */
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
  ): Long =
    save(
      lines = lines,
      orderType = orderType,
      tableNumber = tableNumber,
      discount = discount,
      serviceChargePercent = serviceChargePercent,
      singleMode = paymentMode,
      splits = null,
      createdByRole = createdByRole,
      discountAppliedBy = discountAppliedBy,
      nowMillis = nowMillis,
    )

  /** A bill paid in more than one way. The splits must add up to the bill total. */
  suspend fun saveBillWithPayments(
    lines: List<CartLine>,
    orderType: OrderType,
    tableNumber: String?,
    discount: Discount,
    serviceChargePercent: Double,
    payments: List<PaymentSplit>,
    createdByRole: UserRole,
    discountAppliedBy: UserRole? = null,
    nowMillis: Long = System.currentTimeMillis(),
  ): Long =
    save(
      lines = lines,
      orderType = orderType,
      tableNumber = tableNumber,
      discount = discount,
      serviceChargePercent = serviceChargePercent,
      singleMode = null,
      splits = payments,
      createdByRole = createdByRole,
      discountAppliedBy = discountAppliedBy,
      nowMillis = nowMillis,
    )

  private suspend fun save(
    lines: List<CartLine>,
    orderType: OrderType,
    tableNumber: String?,
    discount: Discount,
    serviceChargePercent: Double,
    singleMode: PaymentMode?,
    splits: List<PaymentSplit>?,
    createdByRole: UserRole,
    discountAppliedBy: UserRole?,
    nowMillis: Long,
  ): Long = database.withTransaction {
    require(lines.isNotEmpty()) { "A bill needs at least one line" }
    require(singleMode != null || !splits.isNullOrEmpty()) { "A bill needs at least one payment" }

    val totals: BillTotals =
      BillingEngine.compute(
        lines = lines.map { it.toBillingLine() },
        discount = discount,
        serviceChargePercent = serviceChargePercent,
      )

    val payments: List<PaymentSplit> =
      splits ?: listOf(PaymentSplit(mode = singleMode!!, amountPaise = totals.grandTotalPaise))

    val paid = payments.sumOf { it.amountPaise }
    require(paid == totals.grandTotalPaise) {
      "The payments add up to $paid paise but the bill is ${totals.grandTotalPaise} paise"
    }

    val paymentLabel = if (payments.size == 1) payments.single().mode.name else MIXED_PAYMENT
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
            paymentMode = paymentLabel,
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
            payerIndex = line.payerIndex,
          )
        },
      )

    // Queued in the same transaction as the bill: a bill that exists locally but was
    // never queued would never reach the cloud, and nothing would say so.
    database
      .syncOutboxDao()
      .enqueue(
        SyncOutboxEntity(
          entityType = SYNC_BILL,
          entityId = billId,
          operation = SYNC_UPSERT,
          enqueuedAtEpochMillis = nowMillis,
        ),
      )

    payments.forEach { split ->
      database
        .billDao()
        .insertPayment(
          PaymentEntity(
            billId = billId,
            mode = split.mode.name,
            amountPaise = split.amountPaise,
            paidAtEpochMillis = nowMillis,
          ),
        )
    }

    billId
  }

  /** "B-000001", "B-000002", ... Sequential per device, as the schema requires. */
  suspend fun nextBillNumber(): String {
    val stored = database.settingsDao().get(KEY_NEXT_BILL_NUMBER)
    val next = stored?.toLongOrNull() ?: 1L
    database.settingsDao().put(SettingEntity(key = KEY_NEXT_BILL_NUMBER, value = (next + 1).toString()))
    return "B-" + next.toString().padStart(6, '0')
  }

  companion object {
    /**
     * Written into bills.paymentMode when a bill was paid in more than one way. The
     * payments table holds the detail; this is only the label the list shows.
     */
    const val MIXED_PAYMENT = "MIXED"
    const val SYNC_BILL = "BILL"
    const val SYNC_UPSERT = "UPSERT"

    private const val KEY_NEXT_BILL_NUMBER = "next_bill_number"
  }
}

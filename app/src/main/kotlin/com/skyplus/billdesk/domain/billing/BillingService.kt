package com.skyplus.billdesk.domain.billing

import androidx.room.withTransaction
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.entity.BillEntity
import com.skyplus.billdesk.data.local.entity.BillItemEntity
import com.skyplus.billdesk.data.local.entity.BillPaymentEntity
import org.json.JSONObject
import java.util.UUID

/** Billing calculations use integer paise and tax basis points; no floating-point arithmetic. */
class BillingService(
    private val database: KitchenPosDatabase,
    private val dao: KitchenPosDao,
    private val deviceId: String,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    suspend fun createBills(orderId: String, discountPaise: Long = 0, splitCount: Int = 1): List<BillEntity> =
        database.withTransaction {
            require(deviceId.isNotBlank())
            require(discountPaise >= 0)
            require(splitCount in 1..10) { "Split count must be between 1 and 10" }
            val order = requireNotNull(dao.orderById(orderId)) { "Order not found" }
            check(order.status == "OPEN") { "Only open orders can be billed" }
            val lines = dao.activeOrderLines(orderId)
            require(lines.isNotEmpty()) { "Cannot bill an empty order" }
            val menuItems = dao.getMenuItemsByIds(lines.map { it.menuItemId }.distinct()).associateBy { it.id }
            val totalBeforeDiscount = lines.sumOf { Math.multiplyExact(it.unitPricePaise, it.quantity.toLong()) }
            require(discountPaise <= totalBeforeDiscount) { "Discount exceeds subtotal" }
            val splitGroup = newId()
            val billIds = List(splitCount) { newId() }
            val splitLines = Array(splitCount) { mutableListOf<BillItemEntity>() }
            lines.forEach { line ->
                val menu = requireNotNull(menuItems[line.menuItemId]) { "Menu item missing" }
                val baseQty = line.quantity / splitCount
                val remainder = line.quantity % splitCount
                repeat(splitCount) { split ->
                    val qty = baseQty + if (split < remainder) 1 else 0
                    if (qty > 0) {
                        val lineAmount = Math.multiplyExact(line.unitPricePaise, qty.toLong())
                        val tax = (Math.multiplyExact(lineAmount, menu.taxBasisPoints.toLong()) + 5_000L) / 10_000L
                        splitLines[split] += BillItemEntity(newId(), billIds[split], menu.id,
                            line.itemNameSnapshot, line.unitPricePaise, qty, menu.taxBasisPoints, tax, lineAmount)
                    }
                }
            }
            val rawSubtotals = splitLines.map { it.sumOf(BillItemEntity::lineTotalPaise) }
            val rawTaxes = splitLines.map { it.sumOf(BillItemEntity::taxPaise) }
            val subtotal = rawSubtotals.sum()
            require(discountPaise <= subtotal)
            var allocatedDiscount = 0L
            val bills = splitLines.indices.map { index ->
                val share = if (index == splitLines.lastIndex) discountPaise - allocatedDiscount
                    else if (subtotal == 0L) 0L else (discountPaise * rawSubtotals[index]) / subtotal
                allocatedDiscount += share
                val total = rawSubtotals[index] + rawTaxes[index] - share
                BillEntity(billIds[index], orderId, "${nowMillis()}-${index + 1}", splitGroup,
                    index + 1, splitCount, nowMillis(), rawSubtotals[index], rawTaxes[index], share, total)
            }
            val eventPayload = JSONObject().put("orderId", orderId).put("splitGroupId", splitGroup)
                .put("discountPaise", discountPaise).put("splitCount", splitCount)
                .put("billIds", billIds.joinToString(",")).toString()
            dao.appendNextEvent(deviceId, newId(), "BILL_CREATED", "ORDER", orderId, nowMillis(), eventPayload)
            bills.forEach { dao.insertBill(it) }
            splitLines.forEach { if (it.isNotEmpty()) dao.insertBillItems(it) }
            bills
        }

    suspend fun recordPayment(billId: String, mode: String, amountPaise: Long): BillPaymentEntity =
        database.withTransaction {
            require(mode in setOf("CASH", "UPI", "CARD"))
            require(amountPaise > 0)
            val bill = requireNotNull(dao.billById(billId)) { "Bill not found" }
            check(bill.status == "OPEN" || bill.status == "PARTIALLY_PAID") { "Bill is not payable" }
            require(bill.paidPaise + amountPaise <= bill.grandTotalPaise) { "Payment exceeds due amount" }
            val now = nowMillis()
            val payment = BillPaymentEntity(newId(), billId, mode, amountPaise, now)
            dao.appendNextEvent(deviceId, newId(), "PAYMENT_RECORDED", "BILL", billId, now,
                JSONObject().put("paymentId", payment.id).put("mode", mode).put("amountPaise", amountPaise).toString())
            dao.insertPayment(payment)
            val paid = bill.paidPaise + amountPaise
            dao.updateBillPaymentState(billId, paid, if (paid == bill.grandTotalPaise) "PAID" else "PARTIALLY_PAID")
            payment
        }
}

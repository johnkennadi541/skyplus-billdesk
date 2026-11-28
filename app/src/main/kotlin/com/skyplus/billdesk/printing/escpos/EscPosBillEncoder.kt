package com.skyplus.billdesk.printing.escpos

import com.skyplus.billdesk.data.local.entity.BillEntity
import com.skyplus.billdesk.data.local.entity.BillItemEntity
import com.skyplus.billdesk.data.local.entity.BillPaymentEntity
import java.nio.charset.Charset

/** Human-readable GST bill formatter. Uses existing ESC/POS transport and chunk writer. */
class EscPosBillEncoder(private val charset: Charset = Charsets.UTF_8) {
    fun encode(bill: BillEntity, items: List<BillItemEntity>, payments: List<BillPaymentEntity>): ByteArray {
        val out = ArrayList<Byte>()
        fun command(vararg values: Int) { values.forEach { out += it.toByte() } }
        fun text(value: String) { value.toByteArray(charset).forEach { out += it } }
        command(0x1B, 0x40)
        command(0x1B, 0x61, 0x01); command(0x1B, 0x45, 0x01)
        text("TAX INVOICE / GST BILL\n")
        command(0x1B, 0x45, 0x00); command(0x1B, 0x61, 0x00)
        text("Bill: ${bill.billNumber}\nOrder: ${bill.orderId}\n")
        text("--------------------------------\n")
        items.forEach { item ->
            text("${item.nameSnapshot} x ${item.quantity}  ${money(item.lineTotalPaise)}\n")
            text("GST ${(item.taxBasisPoints / 100.0)}%: ${money(item.taxPaise)}\n")
        }
        text("Subtotal: ${money(bill.subtotalPaise)}\nGST: ${money(bill.taxPaise)}\n")
        text("Discount: -${money(bill.discountPaise)}\nTOTAL: ${money(bill.grandTotalPaise)}\n")
        payments.forEach { text("${it.mode}: ${money(it.amountPaise)}\n") }
        text("Paid: ${money(bill.paidPaise)}  Due: ${money(bill.grandTotalPaise - bill.paidPaise)}\n\n\n")
        command(0x1D, 0x56, 0x42, 0x00)
        return out.toByteArray()
    }

    private fun money(paise: Long) = "₹${paise / 100}.${(paise % 100).toString().padStart(2, '0')}"
}

/** No printer response is interpreted as physical-print confirmation. */
class EscPosBillDispatchService(private val transportForBill: (BillEntity) -> EscPosTransport?) {
    suspend fun send(bill: BillEntity, items: List<BillItemEntity>, payments: List<BillPaymentEntity>): EscPosDispatchStatus {
        val jobId = "bill-${bill.id}"
        val transport = transportForBill(bill)
            ?: return EscPosDispatchStatus(jobId, "billing", "Bill printer", EscPosDispatchState.PRINT_FAILED,
                "அச்சு தோல்வி: printer அமைக்கப்படவில்லை", System.currentTimeMillis())
        return try {
            val bytes = EscPosBillEncoder().encode(bill, items, payments)
            transport.send(bytes)
            EscPosDispatchStatus(jobId, "billing", "Bill printer", EscPosDispatchState.SENT_TO_PRINTER,
                "அச்சுப்பொறிக்கு அனுப்பப்பட்டது; physical print உறுதிப்படுத்தப்படவில்லை (${transport.displayName})", System.currentTimeMillis())
        } catch (failure: Exception) {
            EscPosDispatchStatus(jobId, "billing", "Bill printer", EscPosDispatchState.PRINT_FAILED,
                "அச்சு தோல்வி: ${failure.message ?: failure.javaClass.simpleName}", System.currentTimeMillis())
        }
    }
}

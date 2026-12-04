package com.skyplus.billdesk.printing

import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import com.skyplus.billdesk.model.Money
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The shop's own details, as they appear at the top of a bill. */
data class ShopInfo(
  val name: String,
  val addressLines: List<String> = emptyList(),
  val gstin: String? = null,
  val footer: String = "Thank you. Visit again.",
)

/**
 * Turns a saved bill into the lines a thermal printer can print.
 *
 * A receipt is a narrow strip of paper, not a page: 32 characters on a 58 mm roll,
 * 48 on an 80 mm one. Everything here is about fitting in that width without ever
 * letting a column run into the next — a bill where "1,250.00" wraps onto its own
 * line is a bill the customer queries.
 *
 * Deliberate choices:
 * - **Amounts are right-aligned in a fixed column.** The eye compares the right
 *   edge, not the left.
 * - **A long item name is cut with an ellipsis, never wrapped**, so the quantity and
 *   amount stay on the item's own line.
 * - **The tax is printed as one line.** The database stores the tax total per bill,
 *   not a CGST/SGST split, and inventing a 50/50 split on a tax document would be
 *   worse than printing the truth.
 */
object ReceiptFormatter {

  const val WIDTH_58MM = 32
  const val WIDTH_80MM = 48

  fun format(
    bill: BillEntity,
    items: List<BillItemEntity>,
    payments: List<PaymentEntity>,
    shop: ShopInfo,
    width: Int = WIDTH_58MM,
  ): List<String> {
    val out = mutableListOf<String>()

    out += centre(shop.name, width)
    shop.addressLines.forEach { out += centre(it, width) }
    shop.gstin?.takeIf { it.isNotBlank() }?.let { out += centre("GSTIN: $it", width) }
    out += rule(width)

    val stamp = SimpleDateFormat("dd/MM/yy hh:mm a", Locale.US).format(Date(bill.createdAtEpochMillis))
    out += twoColumn("Bill: ${bill.billNumber}", stamp, width)
    bill.tableNumber?.takeIf { it.isNotBlank() }?.let { out += "Table: $it" }
    out += "Type: ${bill.orderType.replace('_', ' ')}"
    out += rule(width)

    items.forEach { line ->
      val amount = line.unitPricePaise * line.quantity
      out += twoColumn("${line.quantity} x ${trim(line.nameSnapshot, width - 12)}", rupees(amount), width)
      if (line.quantity > 1) {
        out += "    @ ${rupees(line.unitPricePaise)}"
      }
      if (line.note.isNotBlank()) out += "    ${trim(line.note, width - 4)}"
    }

    out += rule(width)
    out += twoColumn("Subtotal", rupees(bill.subtotalPaise), width)
    if (bill.discountPaise > 0) out += twoColumn("Discount", "-" + rupees(bill.discountPaise), width)
    if (bill.serviceChargePaise > 0) out += twoColumn("Service", rupees(bill.serviceChargePaise), width)
    out += twoColumn("Tax", rupees(bill.taxPaise), width)
    out += rule(width)
    out += twoColumn("TOTAL", rupees(bill.grandTotalPaise), width)

    if (payments.isNotEmpty()) {
      out += rule(width)
      payments.forEach { payment ->
        out += twoColumn(payment.mode, rupees(payment.amountPaise), width)
      }
    }

    if (bill.voidedAtEpochMillis != null) {
      out += rule(width)
      out += centre("*** VOID ***", width)
    }

    out += rule(width)
    out += centre(shop.footer, width)
    out += ""
    return out
  }

  /** "Rs 1,234.50" - the printer has no rupee glyph on most rolls, so the letters are safer. */
  fun rupees(paise: Long): String = "Rs " + Money.format(paise)

  /** One line, left text and a right-aligned amount, never wider than [width]. */
  fun twoColumn(left: String, right: String, width: Int): String {
    val available = width - right.length - 1
    if (available <= 0) return right.takeLast(width)
    val leftText = trim(left, available)
    val gap = width - leftText.length - right.length
    return leftText + " ".repeat(gap.coerceAtLeast(1)) + right
  }

  fun centre(text: String, width: Int): String {
    val clean = text.trim()
    if (clean.length >= width) return clean.take(width)
    val pad = (width - clean.length) / 2
    return " ".repeat(pad) + clean
  }

  fun rule(width: Int): String = "-".repeat(width)

  /** Cuts to [max] characters, ending with a single ellipsis character when it had to. */
  fun trim(text: String, max: Int): String {
    val clean = text.trim()
    if (max <= 1) return ""
    if (clean.length <= max) return clean
    return clean.take(max - 1).trimEnd() + "~"
  }
}

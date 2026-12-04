package com.skyplus.billdesk.printing

import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import com.skyplus.billdesk.data.db.entity.PaymentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The receipt: a 32-character strip that a customer reads at the counter and an
 * accountant may later ask to see. Every line must fit, and the money must add up.
 */
class ReceiptTest {

  private val width = ReceiptFormatter.WIDTH_58MM

  private fun bill(
    subtotal: Long = 20_000L,
    discount: Long = 0L,
    tax: Long = 1_000L,
    total: Long = 21_000L,
    voided: Long? = null,
  ) = BillEntity(
    id = 7,
    billNumber = "B-000007",
    createdAtEpochMillis = 0L,
    orderType = "DINE_IN",
    tableNumber = "T4",
    subtotalPaise = subtotal,
    taxPaise = tax,
    serviceChargePaise = 0L,
    discountPaise = discount,
    grandTotalPaise = total,
    paymentMode = "CASH",
    createdByRole = "CASHIER",
    voidedBy = if (voided != null) "ADMIN" else null,
    voidedAtEpochMillis = voided,
  )

  private fun item(name: String, price: Long, qty: Int, note: String = "") =
    BillItemEntity(
      billId = 7,
      menuItemId = 1,
      nameSnapshot = name,
      unitPricePaise = price,
      quantity = qty,
      note = note,
    )

  private val shop = ShopInfo(name = "Anandha Bhavan", addressLines = listOf("Main Road, Madurai"))

  @Test
  fun `every line fits the paper`() {
    val lines =
      ReceiptFormatter.format(
        bill = bill(),
        items = listOf(item("Chicken Biryani", 28_000L, 2), item("Filter Coffee", 4_000L, 1)),
        payments = listOf(PaymentEntity(billId = 7, mode = "CASH", amountPaise = 21_000L, paidAtEpochMillis = 0L)),
        shop = shop,
        width = width,
      )

    lines.filter { it.isNotBlank() }.forEach { line ->
      assertTrue("too wide ($width): '$line'", line.length <= width)
    }
  }

  @Test
  fun `a long item name is shortened, never wrapped onto its own line`() {
    val lines =
      ReceiptFormatter.format(
        bill = bill(),
        items = listOf(item("Special Mutton Biryani Family Pack", 120_000L, 1)),
        payments = emptyList(),
        shop = shop,
        width = width,
      )

    val itemLine = lines.first { it.contains("Special Mutton") }
    assertTrue("the amount must stay on the item line", itemLine.trimEnd().endsWith("1,200.00"))
    assertTrue("the name must be marked as shortened", itemLine.contains("~"))
  }

  @Test
  fun `the total line carries the money and the bill number is printed`() {
    val lines =
      ReceiptFormatter.format(bill = bill(), items = listOf(item("Veg Meals", 18_000L, 1)), payments = emptyList(), shop = shop)

    assertTrue(lines.any { it.contains("B-000007") })
    val total = lines.first { it.startsWith("TOTAL") }
    assertTrue("total must show the amount", total.contains("210.00"))
    assertTrue("total must be right-aligned", total.length == width)
  }

  @Test
  fun `a discount is shown with its sign and a voided bill says so`() {
    val lines =
      ReceiptFormatter.format(
        bill = bill(discount = 2_000L, total = 19_000L, voided = 1L),
        items = listOf(item("Veg Meals", 18_000L, 1)),
        payments = emptyList(),
        shop = shop,
      )

    assertTrue(lines.any { it.contains("Discount") && it.contains("-Rs 20.00") })
    assertTrue("a voided bill must be unmistakable", lines.any { it.contains("VOID") })
  }

  @Test
  fun `a two-column line keeps its right edge`() {
    val line = ReceiptFormatter.twoColumn("Subtotal", "Rs 200.00", width)

    assertEquals(width, line.length)
    assertTrue(line.startsWith("Subtotal"))
    assertTrue(line.endsWith("Rs 200.00"))
  }

  @Test
  fun `a long left column never pushes the amount off the paper`() {
    val line = ReceiptFormatter.twoColumn("An extremely long description of something", "Rs 200.00", width)

    assertEquals(width, line.length)
    assertTrue(line.endsWith("Rs 200.00"))
  }
}

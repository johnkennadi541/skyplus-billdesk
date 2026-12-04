package com.skyplus.billdesk.data

import com.skyplus.billdesk.billing.BillingEngine
import com.skyplus.billdesk.billing.Discount
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Splitting a table's bill between people.
 *
 * The rule that matters: the shares must add up to the bill, exactly, to the paisa.
 * A split that is one paisa short leaves the cashier holding a bill that will not
 * balance at closing time.
 */
class SplitBillTest {

  private fun line(name: String, price: Long, qty: Int, taxPercent: Double, payer: Int) =
    CartLine(
      menuItemId = name.hashCode().toLong(),
      name = name,
      unitPricePaise = price,
      quantity = qty,
      taxPercent = taxPercent,
      payerIndex = payer,
    )

  @Test
  fun `each person pays for their own food, not a share of everyone's`() {
    val lines =
      listOf(
        line("Biryani", 28_000L, 1, 5.0, payer = 0),
        line("Meals", 18_000L, 1, 5.0, payer = 1),
      )

    val shares = SplitCalculator.sharePerPayer(lines, Discount.None, 0.0)

    // 28000 + 5% = 29400, 18000 + 5% = 18900
    assertEquals(29_400L, shares[0])
    assertEquals(18_900L, shares[1])
  }

  @Test
  fun `the shares add up to the bill exactly`() {
    val lines =
      listOf(
        line("A", 10_000L, 2, 5.0, payer = 0),
        line("B", 7_500L, 1, 12.0, payer = 1),
        line("C", 3_333L, 1, 5.0, payer = 2),
      )
    val discount = Discount.Percent(10.0)

    val shares = SplitCalculator.sharePerPayer(lines, discount, serviceChargePercent = 5.0)
    val totals = BillingEngine.compute(lines.map { it.toBillingLine() }, discount, 5.0)

    assertEquals("the split must equal the bill to the paisa", totals.grandTotalPaise, shares.values.sum())
  }

  @Test
  fun `a discount is shared in proportion to what each person ordered`() {
    val lines =
      listOf(
        line("Big", 30_000L, 1, 0.0, payer = 0),
        line("Small", 10_000L, 1, 0.0, payer = 1),
      )

    val shares = SplitCalculator.sharePerPayer(lines, Discount.Percent(10.0), 0.0)

    // 40,000 total, 4,000 discount: 3,000 off the big order, 1,000 off the small one.
    assertEquals(27_000L, shares[0])
    assertEquals(9_000L, shares[1])
  }

  @Test
  fun `a bill with no split puts everything on payer zero`() {
    val lines = listOf(line("Only", 5_000L, 1, 0.0, payer = 0))

    val shares = SplitCalculator.sharePerPayer(lines, Discount.None, 0.0)

    assertEquals(1, shares.size)
    assertEquals(5_000L, shares[0])
  }
}

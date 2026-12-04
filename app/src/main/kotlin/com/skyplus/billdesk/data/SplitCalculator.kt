package com.skyplus.billdesk.data

import com.skyplus.billdesk.billing.BillingEngine
import com.skyplus.billdesk.billing.Discount

/**
 * What each person at a split table owes.
 *
 * The tax is charged per line by [BillingEngine], so a payer's share is the sum of
 * their own lines' totals and their own lines' tax — never a share of the whole
 * bill's tax, which would charge one person for another's food.
 *
 * The service charge is the one thing that cannot be attributed to a line, so it is
 * spread in proportion to what each person ordered, with the last paisa going to the
 * last payer. That way the shares always add up to the bill exactly: a split that is
 * one paisa short leaves a cashier holding a bill that will not balance.
 */
object SplitCalculator {

  fun sharePerPayer(
    lines: List<CartLine>,
    discount: Discount,
    serviceChargePercent: Double,
  ): Map<Int, Long> {
    if (lines.isEmpty()) return emptyMap()

    val totals =
      BillingEngine.compute(
        lines = lines.map { it.toBillingLine() },
        discount = discount,
        serviceChargePercent = serviceChargePercent,
      )

    val perPayer = mutableMapOf<Int, Long>()
    lines.forEachIndexed { index, line ->
      val lineTotal = line.lineTotalPaise - totals.discountPerLine[index] + totals.taxPerLine[index]
      perPayer[line.payerIndex] = (perPayer[line.payerIndex] ?: 0L) + lineTotal
    }

    if (totals.serviceChargePaise > 0) {
      val base = perPayer.values.sum().coerceAtLeast(1)
      val keys = perPayer.keys.sorted()
      var allocated = 0L
      keys.forEachIndexed { i, key ->
        val share =
          if (i == keys.lastIndex) {
            totals.serviceChargePaise - allocated
          } else {
            totals.serviceChargePaise * perPayer.getValue(key) / base
          }
        allocated += share
        perPayer[key] = perPayer.getValue(key) + share
      }
    }

    return perPayer
  }
}

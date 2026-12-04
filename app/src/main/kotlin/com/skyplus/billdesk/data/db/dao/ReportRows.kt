package com.skyplus.billdesk.data.db.dao

/** One row of "what sold" - amounts in paise, as everywhere else. */
data class ItemSalesRow(
  val name: String,
  val quantity: Long,
  val revenuePaise: Long,
)

/** One row of "when the money came in" - [hour] is 0..23 in the device's time zone. */
data class HourlySalesRow(
  val hour: Int,
  val billCount: Int,
  val revenuePaise: Long,
)

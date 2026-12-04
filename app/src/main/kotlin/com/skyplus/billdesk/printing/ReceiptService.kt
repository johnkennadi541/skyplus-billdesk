package com.skyplus.billdesk.printing

import com.skyplus.billdesk.data.db.AppDatabase

/** What happened when someone pressed Print. */
sealed interface PrintOutcome {
  data object Printed : PrintOutcome
  data class Failed(val reason: String) : PrintOutcome
}

/**
 * Loads a saved bill and prints it.
 *
 * The bill is read back from the database rather than taken from the screen, so what
 * is printed is what was stored — a receipt that differs from the record is worse
 * than no receipt.
 */
class ReceiptService(
  private val database: AppDatabase,
  private val printer: BluetoothPrinter,
) {

  suspend fun printBill(billId: Long, printerAddress: String, width: Int = ReceiptFormatter.WIDTH_58MM): PrintOutcome {
    val bill = database.billDao().byId(billId) ?: return PrintOutcome.Failed("That bill no longer exists")
    val items = database.billDao().linesFor(billId)
    val payments = database.billDao().paymentsFor(billId)

    val shop =
      ShopInfo(
        name = database.settingsDao().get(KEY_SHOP_NAME) ?: DEFAULT_SHOP_NAME,
        addressLines =
          listOfNotNull(
            database.settingsDao().get(KEY_SHOP_ADDRESS),
          ),
        gstin = database.settingsDao().get(KEY_SHOP_GSTIN),
        footer = database.settingsDao().get(KEY_FOOTER) ?: ShopInfo(name = "").footer,
      )

    val lines = ReceiptFormatter.format(bill = bill, items = items, payments = payments, shop = shop, width = width)

    val bytes =
      EscPosBuilder()
        .init()
        .alignLeft()
        .apply {
          lines.forEachIndexed { index, text ->
            // The shop name and the total are the two lines a customer looks for.
            val isShopName = index == 0
            val isTotal = text.startsWith("TOTAL")
            if (isShopName) alignCentre()
            bold(isShopName || isTotal)
            doubleHeight(isTotal)
            line(text)
            bold(false)
            doubleHeight(false)
            alignLeft()
          }
        }
        .feed(3)
        .cut()
        .build()

    val failure = printer.print(printerAddress, bytes)
    return if (failure == null) PrintOutcome.Printed else PrintOutcome.Failed(failure)
  }

  companion object {
    const val KEY_SHOP_NAME = "shop_name"
    const val KEY_SHOP_ADDRESS = "shop_address"
    const val KEY_SHOP_GSTIN = "shop_gstin"
    const val KEY_FOOTER = "receipt_footer"
    const val DEFAULT_SHOP_NAME = "SkyPlus Billdesk"
  }
}

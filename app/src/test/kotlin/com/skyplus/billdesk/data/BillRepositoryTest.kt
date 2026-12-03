package com.skyplus.billdesk.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.skyplus.billdesk.billing.Discount
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.model.OrderType
import com.skyplus.billdesk.model.PaymentMode
import com.skyplus.billdesk.model.UserRole
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Saving a bill: the numbers on the screen must be the numbers in the database.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BillRepositoryTest {

  private lateinit var database: AppDatabase
  private lateinit var repository: BillRepository

  @Before
  fun setUp() {
    val context: Context = ApplicationProvider.getApplicationContext()
    database = AppDatabase.inMemory(context)
    repository = BillRepository(database)
  }

  @After
  fun tearDown() {
    database.close()
  }

  private fun cart(vararg lines: Pair<String, Long>) =
    lines.mapIndexed { index, (name, price) ->
      CartLine(menuItemId = index + 1L, name = name, unitPricePaise = price, quantity = 1, taxPercent = 5.0)
    }

  @Test
  fun `a saved bill stores the engine's totals and a payment row`() = runTest {
    val lines = cart("Gobi 65" to 16_000L, "Filter Coffee" to 4_000L)

    val id =
      repository.saveBill(
        lines = lines,
        orderType = OrderType.DINE_IN,
        tableNumber = "T4",
        discount = Discount.None,
        serviceChargePercent = 0.0,
        paymentMode = PaymentMode.CASH,
        createdByRole = UserRole.CASHIER,
        nowMillis = 1_000L,
      )

    val bill = database.billDao().byId(id)!!
    // subtotal 20000, tax 5% per line = 1000, total 21000
    assertEquals(20_000L, bill.subtotalPaise)
    assertEquals(1_000L, bill.taxPaise)
    assertEquals(21_000L, bill.grandTotalPaise)
    assertEquals(2, database.billDao().linesFor(id).size)
    assertEquals(1, database.billDao().paymentsFor(id).size)
    assertEquals(21_000L, database.billDao().paymentsFor(id).single().amountPaise)
  }

  @Test
  fun `bill numbers are sequential and unique`() = runTest {
    val first = repository.saveBill(cart("Veg Meals" to 18_000L), OrderType.DINE_IN, null, Discount.None, 0.0, PaymentMode.CASH, UserRole.CASHIER)
    val second = repository.saveBill(cart("Veg Meals" to 18_000L), OrderType.DINE_IN, null, Discount.None, 0.0, PaymentMode.CASH, UserRole.CASHIER)

    assertEquals("B-000001", database.billDao().byId(first)!!.billNumber)
    assertEquals("B-000002", database.billDao().byId(second)!!.billNumber)
  }

  @Test
  fun `a discount is recorded and attributed to whoever gave it`() = runTest {
    val id =
      repository.saveBill(
        lines = cart("Mutton Curry" to 32_000L),
        orderType = OrderType.DINE_IN,
        tableNumber = null,
        discount = Discount.Percent(10.0),
        serviceChargePercent = 0.0,
        paymentMode = PaymentMode.UPI,
        createdByRole = UserRole.CASHIER,
        discountAppliedBy = UserRole.ADMIN,
        nowMillis = 5_000L,
      )

    val bill = database.billDao().byId(id)!!
    assertEquals(3_200L, bill.discountPaise)
    assertEquals("ADMIN", bill.discountAppliedBy)
    // 32000 - 3200 discount, 5% tax on 28800 = 1440
    assertEquals(1_440L, bill.taxPaise)
    assertEquals(30_240L, bill.grandTotalPaise)
  }

  @Test
  fun `an empty cart is refused before anything is written`() = runTest {
    val failure =
      runCatching {
        repository.saveBill(emptyList(), OrderType.DINE_IN, null, Discount.None, 0.0, PaymentMode.CASH, UserRole.CASHIER)
      }.exceptionOrNull()

    assertNotNull("an empty bill must be refused", failure)
    assertEquals(0, database.billDao().count())
    assertEquals("no bill number may be consumed", null, database.settingsDao().get("next_bill_number"))
  }

  @Test
  fun `the seeded menu is not overwritten on a second call`() = runTest {
    MenuSeeder.seedIfEmpty(database)
    val firstCount = database.menuDao().activeMenuItems().size
    MenuSeeder.seedIfEmpty(database)

    assertTrue("the starter menu must exist", firstCount > 0)
    assertEquals("seeding twice must not duplicate the menu", firstCount, database.menuDao().activeMenuItems().size)
  }
}

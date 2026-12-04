package com.skyplus.billdesk.ui.menu

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.skyplus.billdesk.billing.Discount
import com.skyplus.billdesk.data.BillRepository
import com.skyplus.billdesk.data.CartLine
import com.skyplus.billdesk.data.MenuRepository
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.CategoryEntity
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
 * Editing the menu. The rule under test is the one that protects past takings: a
 * price change today must not alter a bill printed yesterday.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MenuManagementTest {

  private lateinit var database: AppDatabase
  private lateinit var menu: MenuRepository

  @Before
  fun setUp() = runTest {
    val context: Context = ApplicationProvider.getApplicationContext()
    database = AppDatabase.inMemory(context)
    menu = MenuRepository(database)
  }

  @After
  fun tearDown() {
    database.close()
  }

  private suspend fun newCategory(): Long =
    database.menuDao().insertCategory(CategoryEntity(name = "Main Course"))

  @Test
  fun `a price change does not touch a bill already printed`() = runTest {
    val category = newCategory()
    val (itemId, _) = menu.addItem("Veg Meals", 18_000L, 500, category)

    val billId =
      BillRepository(database)
        .saveBill(
          lines = listOf(CartLine(menuItemId = itemId, name = "Veg Meals", unitPricePaise = 18_000L, quantity = 1, taxPercent = 5.0)),
          orderType = OrderType.DINE_IN,
          tableNumber = null,
          discount = Discount.None,
          serviceChargePercent = 0.0,
          paymentMode = PaymentMode.CASH,
          createdByRole = UserRole.CASHIER,
        )

    val item = database.menuDao().byId(itemId)!!
    menu.updateItem(item.id, item.name, pricePaise = 22_000L, taxPercentHundredths = 500, isActive = true)

    val line = database.billDao().linesFor(billId).single()
    assertEquals("the sold price must not follow the new menu price", 18_000L, line.unitPricePaise)
    assertEquals(22_000L, database.menuDao().byId(itemId)!!.pricePaise)
  }

  @Test
  fun `an item switched off leaves the till but stays in the menu list`() = runTest {
    val category = newCategory()
    val (itemId, _) = menu.addItem("Filter Coffee", 4_000L, 500, category)

    menu.updateItem(itemId, "Filter Coffee", 4_000L, 500, isActive = false)

    assertTrue("it must leave the till", database.menuDao().activeMenuItems().isEmpty())
    assertNotNull("but the menu screen still shows it", database.menuDao().allMenuItems().firstOrNull { it.id == itemId })
  }

  @Test
  fun `renaming an item keeps its code`() = runTest {
    val category = newCategory()
    val (itemId, code) = menu.addItem("Cofee", 4_000L, 500, category)

    menu.updateItem(itemId, "Filter Coffee", 4_000L, 500, isActive = true)

    val updated = database.menuDao().byId(itemId)!!
    assertEquals("Filter Coffee", updated.name)
    assertEquals("the code must not change when the name does", code, updated.code)
  }

  @Test
  fun `an absurd tax rate is clamped rather than stored`() = runTest {
    val category = newCategory()
    val (itemId, _) = menu.addItem("Tea", 2_000L, 500, category)

    menu.updateItem(itemId, "Tea", 2_000L, taxPercentHundredths = 99_999, isActive = true)

    assertEquals(10_000L, database.menuDao().byId(itemId)!!.taxPercentHundredths)
  }
}

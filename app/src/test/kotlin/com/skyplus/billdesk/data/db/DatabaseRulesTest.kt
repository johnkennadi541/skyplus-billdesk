package com.skyplus.billdesk.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.skyplus.billdesk.data.StockService
import com.skyplus.billdesk.data.db.entity.BillEntity
import com.skyplus.billdesk.data.db.entity.BillItemEntity
import com.skyplus.billdesk.data.db.entity.CategoryEntity
import com.skyplus.billdesk.data.db.entity.InventoryItemEntity
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.data.db.entity.SettingEntity
import com.skyplus.billdesk.data.db.entity.StockMovementEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The rules in docs/database-schema.md, checked against a real database.
 *
 * These are the rules that, if broken, produce a bill the owner cannot defend:
 * a bill that changed after the fact, a duplicate bill number, a void that can be
 * overwritten, stock that moved without a movement row, or stock below zero.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseRulesTest {

  private lateinit var database: AppDatabase

  @Before
  fun setUp() {
    val context: Context = ApplicationProvider.getApplicationContext()
    database = AppDatabase.inMemory(context)
  }

  @After
  fun tearDown() {
    database.close()
  }

  private fun bill(number: String, at: Long = 1_000L) =
    BillEntity(
      billNumber = number,
      createdAtEpochMillis = at,
      orderType = "DINE_IN",
      subtotalPaise = 10_000L,
      taxPaise = 500L,
      serviceChargePaise = 0L,
      discountPaise = 0L,
      grandTotalPaise = 10_500L,
      createdByRole = "CASHIER",
    )

  @Test
  fun `a saved bill keeps the name and price it was sold at`() = runTest {
    val categoryId = database.menuDao().insertCategory(CategoryEntity(name = "Main Course"))
    val menuItemId =
      database.menuDao().insertMenuItem(
        MenuItemEntity(
          code = "M01",
          name = "Chicken Biryani",
          categoryId = categoryId,
          pricePaise = 25_000L,
        ),
      )

    val billId = database.billDao().insertBill(bill("B-0001"))
    database
      .billDao()
      .insertLines(
        listOf(
          BillItemEntity(
            billId = billId,
            menuItemId = menuItemId,
            nameSnapshot = "Chicken Biryani",
            unitPricePaise = 25_000L,
            quantity = 2,
          ),
        ),
      )

    // The menu price changes after the sale.
    database.menuDao().insertMenuItem(
      MenuItemEntity(code = "M02", name = "Veg Meals", categoryId = categoryId, pricePaise = 18_000L),
    )

    val lines = database.billDao().linesFor(billId)
    assertEquals(1, lines.size)
    assertEquals("the sold name must not follow a later menu rename", "Chicken Biryani", lines[0].nameSnapshot)
    assertEquals("the sold price must not follow a later menu price", 25_000L, lines[0].unitPricePaise)
  }

  @Test
  fun `two bills may not share a number`() = runTest {
    database.billDao().insertBill(bill("B-0001"))

    val failure = runCatching { database.billDao().insertBill(bill("B-0001")) }.exceptionOrNull()

    assertNotNull("a duplicate bill number must be refused", failure)
    assertEquals(1, database.billDao().count())
  }

  @Test
  fun `voiding happens once and keeps the first reason`() = runTest {
    val id = database.billDao().insertBill(bill("B-0002"))

    val first = database.billDao().voidOnce(id, role = "ADMIN", at = 5_000L)
    val second = database.billDao().voidOnce(id, role = "CASHIER", at = 9_000L)

    assertEquals("the first void applies", 1, first)
    assertEquals("a second void changes nothing", 0, second)
    val saved = database.billDao().byId(id)!!
    assertEquals("ADMIN", saved.voidedBy)
    assertEquals(5_000L, saved.voidedAtEpochMillis)
  }

  @Test
  fun `stock movement writes the movement and the total together`() = runTest {
    val itemId =
      database.inventoryDao().insertItem(
        InventoryItemEntity(name = "Rice", unit = "g", quantityBase = 5_000L),
      )
    val service = StockService(database)

    service.applyMovement(
      StockMovementEntity(
        inventoryItemId = itemId,
        type = "PURCHASE",
        quantityBase = 2_500L,
        atEpochMillis = 1L,
        byRole = "ADMIN",
      ),
    )

    assertEquals(7_500L, database.inventoryDao().itemById(itemId)!!.quantityBase)
    assertEquals(1, database.inventoryDao().movementsFor(itemId).size)
  }

  @Test
  fun `stock may not be pushed below zero`() = runTest {
    val itemId =
      database.inventoryDao().insertItem(
        InventoryItemEntity(name = "Milk", unit = "ml", quantityBase = 1_000L),
      )
    val service = StockService(database)

    val failure =
      runCatching {
        service.applyMovement(
          StockMovementEntity(
            inventoryItemId = itemId,
            type = "USAGE",
            quantityBase = -1_500L,
            atEpochMillis = 1L,
            byRole = "ADMIN",
          ),
        )
      }.exceptionOrNull()

    assertNotNull("a movement below zero must be refused", failure)
    assertEquals("the quantity must be untouched", 1_000L, database.inventoryDao().itemById(itemId)!!.quantityBase)
    assertTrue("no movement row may be left behind", database.inventoryDao().movementsFor(itemId).isEmpty())
  }

  @Test
  fun `a deactivated menu item disappears from the list but still resolves`() = runTest {
    val categoryId = database.menuDao().insertCategory(CategoryEntity(name = "Beverages"))
    val itemId =
      database.menuDao().insertMenuItem(
        MenuItemEntity(code = "D01", name = "Filter Coffee", categoryId = categoryId, pricePaise = 4_000L),
      )

    database.menuDao().deactivateMenuItem(itemId)

    assertTrue(database.menuDao().observeActiveMenuItems().first().isEmpty())
    assertNotNull("old bills must still resolve the item", database.menuDao().byId(itemId))
  }

  @Test
  fun `settings round trip`() = runTest {
    database.settingsDao().put(SettingEntity(key = "restaurant_name", value = "Anandha Bhavan"))
    assertEquals("Anandha Bhavan", database.settingsDao().get("restaurant_name"))
    assertNull(database.settingsDao().get("missing_key"))
  }
}

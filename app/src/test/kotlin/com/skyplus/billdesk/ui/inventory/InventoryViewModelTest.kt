package com.skyplus.billdesk.ui.inventory

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.skyplus.billdesk.data.db.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
 * Stock in, stock out, waste, and the low-stock flag.
 *
 * The point of these tests is that the screen never writes a quantity: every case
 * asserts both the new total and the movement row that explains it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InventoryViewModelTest {

  private lateinit var database: AppDatabase
  private lateinit var viewModel: InventoryViewModel

  @Before
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val context: Context = ApplicationProvider.getApplicationContext()
    database = AppDatabase.inMemory(context)
    viewModel = InventoryViewModel(database)
  }

  @After
  fun tearDown() {
    database.close()
    Dispatchers.resetMain()
  }

  private suspend fun quantityOf(id: Long): Long = database.inventoryDao().itemById(id)!!.quantityBase

  @Test
  fun `opening stock is recorded as a purchase movement`() = runTest {
    viewModel.addItemNow(name = "Rice", unit = "g", reorderLevelBase = 1_000, costPerBasePaise = 6, openingQuantity = 5_000)

    val item = viewModel.state.value.lines.single().item
    assertEquals(5_000L, quantityOf(item.id))
    val movements = database.inventoryDao().movementsFor(item.id)
    assertEquals(1, movements.size)
    assertEquals("PURCHASE", movements.single().type)
  }

  @Test
  fun `stock in adds and stock out subtracts`() = runTest {
    viewModel.addItemNow("Milk", "ml", 500, 1, 1_000)
    val id = viewModel.state.value.lines.single().item.id

    viewModel.recordNow(id, MovementKind.PURCHASE, 500)
    assertEquals(1_500L, quantityOf(id))

    viewModel.recordNow(id, MovementKind.USAGE, 300)
    assertEquals(1_200L, quantityOf(id))
    assertEquals(3, database.inventoryDao().movementsFor(id).size)
  }

  @Test
  fun `waste reduces stock and keeps the reason`() = runTest {
    viewModel.addItemNow("Paneer", "g", 200, 40, 800)
    val id = viewModel.state.value.lines.single().item.id

    viewModel.recordNow(id, MovementKind.WASTAGE, 300, reason = WasteReason.SPOILAGE, note = "left out overnight")

    assertEquals(500L, quantityOf(id))
    val waste = database.inventoryDao().movementsFor(id).first { it.type == "WASTAGE" }
    assertTrue("the reason must be stored", waste.note.contains("Spoilage"))
    assertTrue("the note must be kept", waste.note.contains("left out overnight"))
    assertEquals(-300L, waste.quantityBase)
  }

  @Test
  fun `an item at or below its reorder level is flagged`() = runTest {
    viewModel.addItemNow("Coffee powder", "g", 1_000, 50, 2_000)
    val id = viewModel.state.value.lines.single().item.id
    assertTrue("2,000 is above 1,000, so nothing is low", viewModel.state.value.lines.none { it.isLow })

    viewModel.recordNow(id, MovementKind.USAGE, 1_000)

    val line = viewModel.state.value.lines.single()
    assertTrue("exactly at the reorder level counts as low", line.isLow)
    assertEquals(1, viewModel.state.value.lowStockCount)
  }

  @Test
  fun `waste that would go below zero is refused and changes nothing`() = runTest {
    viewModel.addItemNow("Curd", "g", 100, 8, 200)
    val id = viewModel.state.value.lines.single().item.id

    viewModel.recordNow(id, MovementKind.WASTAGE, 500, reason = WasteReason.BREAKAGE)

    assertEquals("the quantity must be untouched", 200L, quantityOf(id))
    assertEquals("no movement row may be written", 1, database.inventoryDao().movementsFor(id).size)
    assertNotNull("the screen must say something went wrong", viewModel.state.value.message)
  }

  @Test
  fun `a zero quantity is refused before it reaches the database`() = runTest {
    viewModel.addItemNow("Oil", "ml", 100, 12, 300)
    val id = viewModel.state.value.lines.single().item.id

    viewModel.recordNow(id, MovementKind.USAGE, 0)

    assertEquals(300L, quantityOf(id))
    assertEquals(1, database.inventoryDao().movementsFor(id).size)
  }
}

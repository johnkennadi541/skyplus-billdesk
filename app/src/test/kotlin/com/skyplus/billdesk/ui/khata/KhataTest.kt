package com.skyplus.billdesk.ui.khata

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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The khata arithmetic. A credit book that adds up wrongly is worse than no book,
 * because the shopkeeper trusts it in front of the customer.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KhataTest {

  private lateinit var database: AppDatabase
  private lateinit var viewModel: KhataViewModel

  @Before
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    val context: Context = ApplicationProvider.getApplicationContext()
    database = AppDatabase.inMemory(context)
    viewModel = KhataViewModel(database) { 1_000L }
  }

  @After
  fun tearDown() {
    database.close()
    Dispatchers.resetMain()
  }

  @Test
  fun `credit adds to the balance and a payment takes it away`() = runTest {
    val id = viewModel.addCustomerNow("Murugan", "9876543210")!!

    viewModel.recordNow(id, KhataEntryType.CREDIT, 50_000L)
    viewModel.recordNow(id, KhataEntryType.CREDIT, 20_000L)
    viewModel.recordNow(id, KhataEntryType.PAYMENT, 30_000L)

    val row = database.khataDao().customersWithBalance().single()
    assertEquals("50,000 + 20,000 - 30,000", 40_000L, row.balancePaise)
    assertEquals(3, database.khataDao().entriesFor(id).size)
  }

  @Test
  fun `paying more than owed leaves an advance, not a negative debt`() = runTest {
    val id = viewModel.addCustomerNow("Lakshmi", "9876500000")!!
    viewModel.recordNow(id, KhataEntryType.CREDIT, 10_000L)
    viewModel.recordNow(id, KhataEntryType.PAYMENT, 15_000L)

    val row = database.khataDao().customersWithBalance().single()
    assertEquals(-5_000L, row.balancePaise)
  }

  @Test
  fun `the same phone number does not create a second khata`() = runTest {
    val first = viewModel.addCustomerNow("Murugan", "9876543210")
    val second = viewModel.addCustomerNow("Murugan S", "9876543210")

    assertEquals(first, second)
    assertEquals(1, database.khataDao().customersWithBalance().size)
  }

  @Test
  fun `a zero amount is refused and writes nothing`() = runTest {
    val id = viewModel.addCustomerNow("Ravi", "9000000000")!!
    viewModel.recordNow(id, KhataEntryType.CREDIT, 0L)

    assertEquals(0, database.khataDao().entriesFor(id).size)
  }

  @Test
  fun `the outstanding total counts only what is owed`() = runTest {
    val a = viewModel.addCustomerNow("A", "9000000001")!!
    val b = viewModel.addCustomerNow("B", "9000000002")!!
    viewModel.recordNow(a, KhataEntryType.CREDIT, 30_000L)
    viewModel.recordNow(b, KhataEntryType.CREDIT, 5_000L)
    viewModel.recordNow(b, KhataEntryType.PAYMENT, 9_000L)

    // A owes 30,000; B paid 4,000 more than owed, so B counts as nothing owed.
    assertEquals("the advance must not reduce the total owed by others", 30_000L, viewModel.state.value.totalOutstandingPaise)
  }
}

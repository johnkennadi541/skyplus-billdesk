package com.skyplus.billdesk.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.skyplus.billdesk.billing.Discount
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.SyncOutboxEntity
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
 * The outbox: selling must never wait for the network.
 *
 * The promise these tests hold the code to is narrow and important — a bill saved
 * while the cloud is unreachable is still saved, still counted, and still queued.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncServiceTest {

  private lateinit var database: AppDatabase
  private lateinit var repository: BillRepository

  private class FakeGateway(var failure: String? = null) : RemoteSyncGateway {
    var pushed: MutableList<Long> = mutableListOf()
    override suspend fun push(items: List<SyncOutboxEntity>): String? {
      if (failure != null) return failure
      pushed.addAll(items.map { it.id })
      return null
    }
  }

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

  private suspend fun saveOneBill(): Long =
    repository.saveBill(
      lines = listOf(CartLine(menuItemId = 1, name = "Veg Meals", unitPricePaise = 18_000L, quantity = 1, taxPercent = 5.0)),
      orderType = OrderType.DINE_IN,
      tableNumber = null,
      discount = Discount.None,
      serviceChargePercent = 0.0,
      paymentMode = PaymentMode.CASH,
      createdByRole = UserRole.CASHIER,
      nowMillis = 1_000L,
    )

  @Test
  fun `saving a bill queues exactly one change`() = runTest {
    val billId = saveOneBill()

    val pending = database.syncOutboxDao().pending(10)
    assertEquals(1, pending.size)
    assertEquals(BillRepository.SYNC_BILL, pending.single().entityType)
    assertEquals(billId, pending.single().entityId)
  }

  @Test
  fun `a successful push marks the change sent and empties the queue`() = runTest {
    saveOneBill()
    val gateway = FakeGateway()
    val service = SyncService(database, gateway)

    val run = service.runOnce(nowMillis = 2_000L)

    assertEquals(1, run.sent)
    assertEquals(0, run.failed)
    assertEquals(0, database.syncOutboxDao().pendingCount())
  }

  @Test
  fun `a failed push keeps the bill and the change, and counts the attempt`() = runTest {
    saveOneBill()
    val service = SyncService(database, FakeGateway(failure = "no network"))

    val run = service.runOnce()

    assertEquals(1, run.failed)
    assertEquals("no network", run.error)
    assertEquals("the change must stay queued", 1, database.syncOutboxDao().pendingCount())
    assertEquals("the bill itself must still be there", 1, database.billDao().count())
    val row = database.syncOutboxDao().pending(1).single()
    assertEquals(1, row.attempts)
    assertNotNull(row.lastError)
  }

  @Test
  fun `a change that keeps failing is reported instead of retried forever`() = runTest {
    saveOneBill()
    val service = SyncService(database, FakeGateway(failure = "rejected"), maxAttempts = 2)

    service.runOnce()
    service.runOnce()
    service.runOnce()

    assertEquals("two attempts are spent, the third does not retry", 1, service.stuckCount())
    assertEquals(1, database.syncOutboxDao().pendingCount())
  }

  @Test
  fun `a gateway that throws is treated as a failure, not a crash`() = runTest {
    saveOneBill()
    val throwing =
      object : RemoteSyncGateway {
        override suspend fun push(items: List<SyncOutboxEntity>): String? = throw IllegalStateException("boom")
      }
    val service = SyncService(database, throwing)

    val run = service.runOnce()

    assertEquals(1, run.failed)
    assertTrue(run.error!!.contains("boom"))
    assertEquals(1, database.syncOutboxDao().pendingCount())
  }

  @Test
  fun `an empty queue does nothing`() = runTest {
    val gateway = FakeGateway()
    val run = SyncService(database, gateway).runOnce()

    assertEquals(0, run.sent)
    assertTrue(gateway.pushed.isEmpty())
  }
}

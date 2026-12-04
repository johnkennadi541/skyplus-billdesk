package com.skyplus.billdesk.ui.settings

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.printing.ReceiptService
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The shop's details. These are what a printed bill says at the top, so they have to
 * survive a save and come back unchanged — and a bad percentage must not reach the
 * billing engine.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsTest {

  private lateinit var database: AppDatabase
  private lateinit var viewModel: SettingsViewModel

  @Before
  fun setUp() {
    val context: Context = ApplicationProvider.getApplicationContext()
    database = AppDatabase.inMemory(context)
    viewModel = SettingsViewModel(database)
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun `shop details are stored where the printer looks for them`() = runTest {
    viewModel.load()
    viewModel.edit {
      it.copy(name = "Anandha Bhavan", address = "Main Road, Madurai", gstin = "33AABCU9603R1ZM", footer = "Visit again")
    }

    viewModel.saveNow()

    assertEquals("Anandha Bhavan", database.settingsDao().get(ReceiptService.KEY_SHOP_NAME))
    assertEquals("Main Road, Madurai", database.settingsDao().get(ReceiptService.KEY_SHOP_ADDRESS))
    assertEquals("33AABCU9603R1ZM", database.settingsDao().get(ReceiptService.KEY_SHOP_GSTIN))
    assertEquals("Visit again", database.settingsDao().get(ReceiptService.KEY_FOOTER))
  }

  @Test
  fun `a saved setting is read back into the form`() = runTest {
    viewModel.load()
    viewModel.edit { it.copy(name = "Anandha Bhavan") }
    viewModel.saveNow()

    val reopened = SettingsViewModel(database)
    reopened.load()

    assertEquals("Anandha Bhavan", reopened.state.value.form.name)
  }

  @Test
  fun `a percentage that is not a number becomes zero, not a crash`() = runTest {
    viewModel.load()
    viewModel.edit { it.copy(serviceChargePercent = "ten", defaultTaxPercent = "5") }

    viewModel.saveNow()

    assertEquals("0", database.settingsDao().get(SettingsViewModel.KEY_SERVICE_CHARGE))
    assertEquals("5.0", database.settingsDao().get(SettingsViewModel.KEY_DEFAULT_TAX))
  }

  @Test
  fun `a percentage above a hundred is clamped`() = runTest {
    viewModel.load()
    viewModel.edit { it.copy(defaultTaxPercent = "180") }

    viewModel.saveNow()

    assertEquals("100.0", database.settingsDao().get(SettingsViewModel.KEY_DEFAULT_TAX))
  }
}

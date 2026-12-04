package com.skyplus.billdesk.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.SettingEntity
import com.skyplus.billdesk.printing.ReceiptService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ShopSettings(
  val name: String = "",
  val address: String = "",
  val gstin: String = "",
  val footer: String = "",
  val serviceChargePercent: String = "",
  val defaultTaxPercent: String = "5",
)

data class SettingsUiState(
  val form: ShopSettings = ShopSettings(),
  val message: String? = null,
  val loaded: Boolean = false,
)

/**
 * The shop's own details: what goes at the top of a receipt and what the till
 * charges by default.
 *
 * These live in the settings table as plain key/value pairs, which is what the
 * receipt printer already reads. Until now nothing wrote them, so every printed bill
 * said "SkyPlus Billdesk" no matter whose shop it was.
 */
class SettingsViewModel(private val database: AppDatabase) : ViewModel() {

  private val _state = MutableStateFlow(SettingsUiState())
  val state: StateFlow<SettingsUiState> = _state.asStateFlow()

  init {
    viewModelScope.launch { load() }
  }

  suspend fun load() {
    val settings = database.settingsDao()
    _state.update {
      it.copy(
        form =
          ShopSettings(
            name = settings.get(ReceiptService.KEY_SHOP_NAME).orEmpty(),
            address = settings.get(ReceiptService.KEY_SHOP_ADDRESS).orEmpty(),
            gstin = settings.get(ReceiptService.KEY_SHOP_GSTIN).orEmpty(),
            footer = settings.get(ReceiptService.KEY_FOOTER).orEmpty(),
            serviceChargePercent = settings.get(KEY_SERVICE_CHARGE).orEmpty(),
            defaultTaxPercent = settings.get(KEY_DEFAULT_TAX) ?: "5",
          ),
        loaded = true,
      )
    }
  }

  fun edit(transform: (ShopSettings) -> ShopSettings) {
    _state.update { it.copy(form = transform(it.form), message = null) }
  }

  fun save() {
    viewModelScope.launch { saveNow() }
  }

  suspend fun saveNow() {
    val form = _state.value.form
    val settings = database.settingsDao()
    settings.put(SettingEntity(ReceiptService.KEY_SHOP_NAME, form.name.trim()))
    settings.put(SettingEntity(ReceiptService.KEY_SHOP_ADDRESS, form.address.trim()))
    settings.put(SettingEntity(ReceiptService.KEY_SHOP_GSTIN, form.gstin.trim()))
    settings.put(SettingEntity(ReceiptService.KEY_FOOTER, form.footer.trim()))
    settings.put(SettingEntity(KEY_SERVICE_CHARGE, normalisePercent(form.serviceChargePercent)))
    settings.put(SettingEntity(KEY_DEFAULT_TAX, normalisePercent(form.defaultTaxPercent)))
    _state.update { it.copy(message = "Saved") }
  }

  /** Anything that is not a number between 0 and 100 becomes 0, rather than a crash at billing time. */
  private fun normalisePercent(raw: String): String {
    val value = raw.trim().toDoubleOrNull() ?: return "0"
    return value.coerceIn(0.0, 100.0).toString()
  }

  companion object {
    const val KEY_SERVICE_CHARGE = "service_charge_percent"
    const val KEY_DEFAULT_TAX = "default_tax_percent"

    fun factory(database: AppDatabase): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(database) as T
      }
  }
}

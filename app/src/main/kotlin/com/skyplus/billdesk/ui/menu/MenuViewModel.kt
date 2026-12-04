package com.skyplus.billdesk.ui.menu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.MenuRepository
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.model.Money
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MenuUiState(
  val items: List<MenuItemEntity> = emptyList(),
  val message: String? = null,
)

/**
 * The menu, as the owner sees it: every item with its code, its price and whether it
 * is on sale.
 *
 * An item is never deleted. It is switched off, because an old bill still points at
 * it and a bill that cannot name what was sold is not a bill.
 */
class MenuViewModel(private val database: AppDatabase) : ViewModel() {

  private val repository = MenuRepository(database)
  private val _state = MutableStateFlow(MenuUiState())
  val state: StateFlow<MenuUiState> = _state.asStateFlow()

  init {
    viewModelScope.launch { reload() }
  }

  suspend fun reload() {
    _state.update { it.copy(items = repository.allItems()) }
  }

  fun save(item: MenuItemEntity, name: String, priceRupees: String, taxPercent: String, onSale: Boolean) {
    viewModelScope.launch {
      val price = runCatching { Money.rupeesToPaise(priceRupees) }.getOrNull()
      if (price == null) {
        _state.update { it.copy(message = "Enter the price as a rupee amount") }
        return@launch
      }
      runCatching {
          val tax = (taxPercent.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
          repository.updateItem(
            id = item.id,
            name = name,
            pricePaise = price,
            taxPercentHundredths = (tax * 100).toLong(),
            isActive = onSale,
          )
        }
        .onSuccess { _state.update { it.copy(message = "$name saved") } }
        .onFailure { error -> _state.update { it.copy(message = error.message ?: "Could not save") } }
      reload()
    }
  }

  fun setOnSale(item: MenuItemEntity, onSale: Boolean) {
    viewModelScope.launch {
      repository.updateItem(
        id = item.id,
        name = item.name,
        pricePaise = item.pricePaise,
        taxPercentHundredths = item.taxPercentHundredths,
        isActive = onSale,
      )
      reload()
    }
  }

  companion object {
    fun factory(database: AppDatabase): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MenuViewModel(database) as T
      }
  }
}

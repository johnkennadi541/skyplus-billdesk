package com.skyplus.billdesk.ui.billing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.billing.BillTotals
import com.skyplus.billdesk.billing.BillingEngine
import com.skyplus.billdesk.billing.Discount
import com.skyplus.billdesk.data.BillRepository
import com.skyplus.billdesk.data.CartLine
import com.skyplus.billdesk.data.MenuSeeder
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.CategoryEntity
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.model.OrderType
import com.skyplus.billdesk.model.PaymentMode
import com.skyplus.billdesk.model.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BillingUiState(
  val categories: List<CategoryEntity> = emptyList(),
  val items: List<MenuItemEntity> = emptyList(),
  val selectedCategoryId: Long? = null,
  val cart: List<CartLine> = emptyList(),
  val discountPercent: Double = 0.0,
  val serviceChargePercent: Double = 0.0,
  val totals: BillTotals? = null,
  val message: String? = null,
) {
  val visibleItems: List<MenuItemEntity>
    get() = selectedCategoryId?.let { id -> items.filter { it.categoryId == id } } ?: items

  val cartCount: Int get() = cart.sumOf { it.quantity }
}

/**
 * The cashier's cart.
 *
 * The UI never adds up money: it calls [BillingEngine] through the same path the
 * repository uses, so what the cashier sees on screen and what is written to the
 * database are computed by one function. A screen that totals differently from the
 * saved bill is the kind of bug that only shows up at the counter, in front of a
 * customer.
 */
class BillingViewModel(private val database: AppDatabase) : ViewModel() {

  private val repository = BillRepository(database)
  private val _state = MutableStateFlow(BillingUiState())
  val state: StateFlow<BillingUiState> = _state.asStateFlow()

  init {
    viewModelScope.launch {
      MenuSeeder.seedIfEmpty(database)
      val categories = database.menuDao().activeCategories()
      val items = database.menuDao().activeMenuItems()
      _state.update {
        it.copy(
          categories = categories,
          items = items,
          selectedCategoryId = categories.firstOrNull()?.id,
        )
      }
      recalculate()
    }
  }

  fun selectCategory(id: Long) = _state.update { it.copy(selectedCategoryId = id) }

  fun addItem(item: MenuItemEntity) {
    _state.update { current ->
      val existing = current.cart.indexOfFirst { it.menuItemId == item.id }
      val cart =
        if (existing >= 0) {
          current.cart.toMutableList().also { lines ->
            lines[existing] = lines[existing].withQuantity(lines[existing].quantity + 1)
          }
        } else {
          current.cart +
            CartLine(
              menuItemId = item.id,
              name = item.name,
              unitPricePaise = item.pricePaise,
              quantity = 1,
              taxPercent = item.taxPercentHundredths / 100.0,
            )
        }
      current.copy(cart = cart)
    }
    recalculate()
  }

  fun decrement(menuItemId: Long) {
    _state.update { current ->
      val cart =
        current.cart.mapNotNull { line ->
          when {
            line.menuItemId != menuItemId -> line
            line.quantity > 1 -> line.withQuantity(line.quantity - 1)
            else -> null
          }
        }
      current.copy(cart = cart)
    }
    recalculate()
  }

  fun setDiscountPercent(percent: Double) {
    _state.update { it.copy(discountPercent = percent.coerceIn(0.0, 100.0)) }
    recalculate()
  }

  fun setServiceChargePercent(percent: Double) {
    _state.update { it.copy(serviceChargePercent = percent.coerceIn(0.0, 100.0)) }
    recalculate()
  }

  fun clearCart() {
    _state.update { it.copy(cart = emptyList(), totals = null, message = null) }
  }

  fun saveBill(onSaved: (String) -> Unit) {
    val current = _state.value
    if (current.cart.isEmpty()) {
      _state.update { it.copy(message = "Add at least one item") }
      return
    }
    viewModelScope.launch {
      runCatching {
          repository.saveBill(
            lines = current.cart,
            orderType = OrderType.DINE_IN,
            tableNumber = null,
            discount = if (current.discountPercent > 0) Discount.Percent(current.discountPercent) else Discount.None,
            serviceChargePercent = current.serviceChargePercent,
            paymentMode = PaymentMode.CASH,
            createdByRole = UserRole.CASHIER,
            discountAppliedBy = if (current.discountPercent > 0) UserRole.ADMIN else null,
          )
        }
        .onSuccess { billId ->
          val saved = database.billDao().byId(billId)
          clearCart()
          _state.update { it.copy(message = "Bill ${saved?.billNumber ?: ""} saved") }
          onSaved(saved?.billNumber ?: "")
        }
        .onFailure { error ->
          _state.update { it.copy(message = error.message ?: "Could not save the bill") }
        }
    }
  }

  private fun recalculate() {
    val current = _state.value
    val totals =
      if (current.cart.isEmpty()) {
        null
      } else {
        BillingEngine.compute(
          lines = current.cart.map { it.toBillingLine() },
          discount = if (current.discountPercent > 0) Discount.Percent(current.discountPercent) else Discount.None,
          serviceChargePercent = current.serviceChargePercent,
        )
      }
    _state.update { it.copy(totals = totals) }
  }

  companion object {
    fun factory(database: AppDatabase): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          BillingViewModel(database) as T
      }
  }
}

package com.skyplus.billdesk.ui.billing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.billing.BillTotals
import com.skyplus.billdesk.billing.BillingEngine
import com.skyplus.billdesk.billing.Discount
import com.skyplus.billdesk.data.BillRepository
import com.skyplus.billdesk.data.MenuRepository
import com.skyplus.billdesk.data.CartLine
import com.skyplus.billdesk.data.PaymentSplit
import com.skyplus.billdesk.data.SplitCalculator
import com.skyplus.billdesk.ui.settings.SettingsViewModel
import com.skyplus.billdesk.data.MenuSeeder
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.CategoryEntity
import com.skyplus.billdesk.data.db.entity.MenuItemEntity
import com.skyplus.billdesk.model.Money
import com.skyplus.billdesk.model.OrderType
import com.skyplus.billdesk.model.PaymentMode
import com.skyplus.billdesk.model.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the cashier picked. MIXED is a till concept, not a payment mode. */
enum class PaymentChoice(val label: String, val mode: PaymentMode?) {
  CASH("Cash", PaymentMode.CASH),
  CARD("Card", PaymentMode.CARD),
  UPI("UPI", PaymentMode.UPI),
  MIXED("Mixed", null),
}

data class BillingUiState(
  val categories: List<CategoryEntity> = emptyList(),
  val items: List<MenuItemEntity> = emptyList(),
  val selectedCategoryId: Long? = null,
  val cart: List<CartLine> = emptyList(),
  val discountPercent: Double = 0.0,
  val serviceChargePercent: Double = 0.0,
  val totals: BillTotals? = null,
  /** What each payer owes when the bill is split; empty otherwise. */
  val perPayerShares: Map<Int, Long> = emptyMap(),
  val paymentChoice: PaymentChoice = PaymentChoice.CASH,
  val orderType: OrderType = OrderType.DINE_IN,
  val tableNumber: String = "",
  /** The shop's default tax rate, from settings, used when a new item is added. */
  val defaultTaxPercent: String = "5",
  /** True when the table is paying separately, one payer per group of items. */
  val splitEnabled: Boolean = false,
  val payerCount: Int = 2,
  /** Rupees typed for the cash part when the bill is paid in more than one way. */
  val cashPartRupees: String = "",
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
  private val menuRepository = MenuRepository(database)
  private val _state = MutableStateFlow(BillingUiState())
  val state: StateFlow<BillingUiState> = _state.asStateFlow()

  init {
    viewModelScope.launch {
      MenuSeeder.seedIfEmpty(database)
      val defaultTax = database.settingsDao().get(SettingsViewModel.KEY_DEFAULT_TAX) ?: "5"
      _state.update { it.copy(defaultTaxPercent = trimTrailingZero(defaultTax)) }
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

  /**
   * Puts an item on the bill from its three-digit code. A cashier who types 103 gets
   * a Chicken Biryani without looking away from the customer, which is the whole
   * point of the code.
   */
  fun addByCode(code: String) {
    viewModelScope.launch {
      val item = menuRepository.findByCode(code)
      if (item == null) {
        _state.update { it.copy(message = "No item with code ${code.trim()}") }
      } else {
        addItem(item)
        _state.update { it.copy(message = "${item.code} · ${item.name} added") }
      }
    }
  }

  /** Adds a new menu item; the code is assigned by the repository, never typed. */
  fun addMenuItem(name: String, priceRupees: String, taxPercent: String, categoryId: Long) {
    viewModelScope.launch {
      val price = runCatching { Money.rupeesToPaise(priceRupees) }.getOrNull()
      if (price == null) {
        _state.update { it.copy(message = "Enter the price as a rupee amount") }
        return@launch
      }
      runCatching {
          val tax = (taxPercent.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
          menuRepository.addItem(
            name = name,
            pricePaise = price,
            taxPercentHundredths = (tax * 100).toLong(),
            categoryId = categoryId,
          )
        }
        .onSuccess { (_, code) ->
          _state.update { it.copy(message = "$name added as $code") }
          val categories = database.menuDao().activeCategories()
          val items = database.menuDao().activeMenuItems()
          _state.update { it.copy(categories = categories, items = items) }
        }
        .onFailure { error -> _state.update { it.copy(message = error.message ?: "Could not add the item") } }
    }
  }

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

  fun toggleSplit() {
    _state.update { current ->
      val enabled = !current.splitEnabled
      current.copy(
        splitEnabled = enabled,
        cart = if (enabled) current.cart else current.cart.map { it.withPayer(0) },
      )
    }
    recalculate()
  }

  fun setPayerCount(count: Int) {
    _state.update { current ->
      val safe = count.coerceIn(2, MAX_PAYERS)
      current.copy(
        payerCount = safe,
        cart = current.cart.map { line -> line.withPayer(line.payerIndex.coerceAtMost(safe - 1)) },
      )
    }
    recalculate()
  }

  /** Cycles a line through the payers: 0 -> 1 -> ... -> 0. */
  fun cyclePayer(menuItemId: Long) {
    _state.update { current ->
      current.copy(
        cart =
          current.cart.map { line ->
            if (line.menuItemId == menuItemId) {
              line.withPayer((line.payerIndex + 1) % current.payerCount)
            } else {
              line
            }
          },
      )
    }
    recalculate()
  }

  fun setOrderType(type: OrderType) = _state.update { it.copy(orderType = type) }

  fun setTableNumber(number: String) =
    _state.update { it.copy(tableNumber = number.filter { ch -> ch.isLetterOrDigit() }.take(6)) }

  fun setPaymentChoice(choice: PaymentChoice) {
    _state.update { it.copy(paymentChoice = choice, cashPartRupees = if (choice == PaymentChoice.MIXED) it.cashPartRupees else "") }
  }

  fun setCashPart(text: String) {
    _state.update { it.copy(cashPartRupees = text.filter { ch -> ch.isDigit() || ch == '.' }) }
  }

  /**
   * How the money arrived. A mixed bill needs both parts above zero: recording a
   * zero-value payment row would make the drawer reconciliation wrong.
   */
  private fun splitsFor(totalPaise: Long, choice: PaymentChoice, cashPartRupees: String): Result<List<PaymentSplit>> {
    choice.mode?.let { mode -> return Result.success(listOf(PaymentSplit(mode, totalPaise))) }

    val cashPaise =
      runCatching { Money.rupeesToPaise(cashPartRupees) }.getOrElse { return Result.failure(IllegalArgumentException("Enter the cash amount")) }
    val rest = totalPaise - cashPaise
    if (cashPaise <= 0 || rest <= 0) {
      return Result.failure(IllegalArgumentException("The cash part must be less than the total"))
    }
    return Result.success(listOf(PaymentSplit(PaymentMode.CASH, cashPaise), PaymentSplit(PaymentMode.UPI, rest)))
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
          val total = current.totals?.grandTotalPaise
            ?: BillingEngine.compute(
              lines = current.cart.map { it.toBillingLine() },
              discount = if (current.discountPercent > 0) Discount.Percent(current.discountPercent) else Discount.None,
              serviceChargePercent = current.serviceChargePercent,
            ).grandTotalPaise
          val splits =
            if (current.splitEnabled) {
              // One payment per payer. A split bill is settled person by person, so
              // the payments table records who paid what rather than one lump.
              val shares =
                SplitCalculator.sharePerPayer(
                  lines = current.cart,
                  discount = if (current.discountPercent > 0) Discount.Percent(current.discountPercent) else Discount.None,
                  serviceChargePercent = current.serviceChargePercent,
                )
              shares.values
                .filter { it > 0 }
                .map { PaymentSplit(current.paymentChoice.mode ?: PaymentMode.CASH, it) }
            } else {
              splitsFor(total, current.paymentChoice, current.cashPartRupees).getOrThrow()
            }
          repository.saveBillWithPayments(
            lines = current.cart,
            orderType = current.orderType,
            tableNumber = current.tableNumber.trim().ifBlank { null },
            discount = if (current.discountPercent > 0) Discount.Percent(current.discountPercent) else Discount.None,
            serviceChargePercent = current.serviceChargePercent,
            payments = splits,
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
    val shares =
      if (totals == null || !current.splitEnabled) {
        emptyMap()
      } else {
        SplitCalculator.sharePerPayer(
          lines = current.cart,
          discount = if (current.discountPercent > 0) Discount.Percent(current.discountPercent) else Discount.None,
          serviceChargePercent = current.serviceChargePercent,
        )
      }
    _state.update { it.copy(totals = totals, perPayerShares = shares) }
  }

  /** "5.0" reads better as "5" in a text field. */
  private fun trimTrailingZero(value: String): String =
    value.trim().removeSuffix(".0").ifBlank { "0" }

  companion object {
    const val MAX_PAYERS = 4

    fun factory(database: AppDatabase): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          BillingViewModel(database) as T
      }
  }
}

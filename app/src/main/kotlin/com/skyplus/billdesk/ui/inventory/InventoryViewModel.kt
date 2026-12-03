package com.skyplus.billdesk.ui.inventory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.StockService
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.entity.InventoryItemEntity
import com.skyplus.billdesk.data.db.entity.StockMovementEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why stock left the kitchen. A wastage entry without a reason is a number nobody can act on. */
enum class WasteReason(val label: String) {
  SPOILAGE("Spoilage"),
  BREAKAGE("Breakage"),
  CUSTOMER_RETURN("Customer return"),
  OTHER("Other"),
}

/** What the person at the counter is recording. */
enum class MovementKind(val movementType: String, val label: String, val isIncoming: Boolean) {
  PURCHASE("PURCHASE", "Stock in", true),
  USAGE("USAGE", "Used in kitchen", false),
  WASTAGE("WASTAGE", "Waste", false),
  ADJUSTMENT("ADJUSTMENT", "Correction", true),
}

data class StockLine(
  val item: InventoryItemEntity,
  val isLow: Boolean,
)

data class InventoryUiState(
  val lines: List<StockLine> = emptyList(),
  val lowStockCount: Int = 0,
  val selectedItemId: Long? = null,
  val message: String? = null,
) {
  val selectedItem: InventoryItemEntity?
    get() = lines.firstOrNull { it.item.id == selectedItemId }?.item
}

/**
 * Inventory and waste, on top of [StockService].
 *
 * The screen never writes a quantity. Every change goes through one movement row,
 * so the running total always has a history that explains it — which is the only
 * way an owner can answer "why is the rice short this month".
 */
class InventoryViewModel(private val database: AppDatabase) : ViewModel() {

  private val stockService = StockService(database)
  private val _state = MutableStateFlow(InventoryUiState())
  val state: StateFlow<InventoryUiState> = _state.asStateFlow()

  init {
    refresh()
  }

  fun refresh() {
    viewModelScope.launch { reload() }
  }

  /** Suspend form, so a test can await the read instead of racing it. */
  suspend fun reload() {
    val items = database.inventoryDao().activeItems()
    val lines = items.map { StockLine(item = it, isLow = it.quantityBase <= it.reorderLevelBase) }
    _state.update {
      it.copy(lines = lines, lowStockCount = lines.count { line -> line.isLow })
    }
  }

  fun select(itemId: Long?) = _state.update { it.copy(selectedItemId = itemId, message = null) }

  fun addItem(name: String, unit: String, reorderLevelBase: Long, costPerBasePaise: Long, openingQuantity: Long) {
    viewModelScope.launch {
      addItemNow(name, unit, reorderLevelBase, costPerBasePaise, openingQuantity)
    }
  }

  suspend fun addItemNow(
    name: String,
    unit: String,
    reorderLevelBase: Long,
    costPerBasePaise: Long,
    openingQuantity: Long,
  ) {
    if (name.isBlank()) {
      _state.update { it.copy(message = "Give the item a name") }
      return
    }
    runCatching {
          val id =
            database.inventoryDao().insertItem(
              InventoryItemEntity(
                name = name.trim(),
                unit = unit.ifBlank { "pc" },
                quantityBase = 0L,
                reorderLevelBase = reorderLevelBase,
                costPerBasePaise = costPerBasePaise,
              ),
            )
          if (openingQuantity > 0) {
            stockService.applyMovement(
              StockMovementEntity(
                inventoryItemId = id,
                type = MovementKind.PURCHASE.movementType,
                quantityBase = openingQuantity,
                atEpochMillis = System.currentTimeMillis(),
                byRole = "ADMIN",
                note = "Opening stock",
              ),
            )
          }
        }
      .onSuccess { _state.update { it.copy(message = "$name added") } }
      .onFailure { error -> _state.update { it.copy(message = error.message ?: "Could not add the item") } }
    reload()
  }

  /**
   * Records a movement. [quantity] is always what the person typed — positive. The
   * sign is decided here from [kind], so the UI can never record "stock in" that
   * silently takes stock away.
   */
  fun record(
    itemId: Long,
    kind: MovementKind,
    quantity: Long,
    reason: WasteReason? = null,
    note: String = "",
  ) {
    viewModelScope.launch { recordNow(itemId, kind, quantity, reason, note) }
  }

  suspend fun recordNow(
    itemId: Long,
    kind: MovementKind,
    quantity: Long,
    reason: WasteReason? = null,
    note: String = "",
  ) {
    if (quantity <= 0) {
      _state.update { it.copy(message = "Quantity must be more than zero") }
      return
    }
    runCatching {
          val signed = if (kind.isIncoming) quantity else -quantity
          val detail =
            when {
              kind == MovementKind.WASTAGE && reason != null -> "${reason.label}${if (note.isBlank()) "" else " — $note"}"
              note.isBlank() -> kind.label
              else -> note.trim()
            }
          stockService.applyMovement(
            StockMovementEntity(
              inventoryItemId = itemId,
              type = kind.movementType,
              quantityBase = signed,
              atEpochMillis = System.currentTimeMillis(),
              byRole = "CASHIER",
              note = detail,
            ),
          )
        }
      .onSuccess { _state.update { it.copy(message = "${kind.label} recorded") } }
      .onFailure { error -> _state.update { it.copy(message = error.message ?: "Could not record it") } }
    reload()
  }

  companion object {
    fun factory(database: AppDatabase): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
          InventoryViewModel(database) as T
      }
  }
}

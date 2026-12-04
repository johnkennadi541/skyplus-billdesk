package com.skyplus.billdesk.ui.khata

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.dao.KhataRow
import com.skyplus.billdesk.data.db.entity.CreditEntryEntity
import com.skyplus.billdesk.data.db.entity.CustomerEntity
import com.skyplus.billdesk.data.db.entity.SyncOutboxEntity
import androidx.room.withTransaction
import com.skyplus.billdesk.model.Money
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class KhataEntryType(val stored: String, val label: String) {
  CREDIT("CREDIT", "Gave credit"),
  PAYMENT("PAYMENT", "Received payment"),
}

data class KhataUiState(
  val rows: List<KhataRow> = emptyList(),
  val openCustomer: CustomerEntity? = null,
  val openEntries: List<CreditEntryEntity> = emptyList(),
  val message: String? = null,
) {
  val totalOutstandingPaise: Long get() = rows.sumOf { if (it.balancePaise > 0) it.balancePaise else 0 }
}

/**
 * The khata: who owes what.
 *
 * The balance is never written down. It is the sum of the entries every time it is
 * read, so a shopkeeper can always open a name and see the three bills and two
 * payments that make the number — which is the only way a credit book is ever
 * trusted.
 */
class KhataViewModel(
  private val database: AppDatabase,
  private val nowMillis: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

  private val _state = MutableStateFlow(KhataUiState())
  val state: StateFlow<KhataUiState> = _state.asStateFlow()

  init {
    viewModelScope.launch { reload() }
  }

  suspend fun reload() {
    val rows = database.khataDao().customersWithBalance()
    _state.update { it.copy(rows = rows) }
  }

  fun addCustomer(name: String, phone: String) {
    viewModelScope.launch { addCustomerNow(name, phone) }
  }

  suspend fun addCustomerNow(name: String, phone: String): Long? {
    if (name.isBlank() || phone.isBlank()) {
      _state.update { it.copy(message = "A name and a phone number are needed") }
      return null
    }
    val existing = database.khataDao().customerByPhone(phone.trim())
    if (existing != null) {
      _state.update { it.copy(message = "${existing.name} already has a khata") }
      return existing.id
    }
    val id =
      database
        .khataDao()
        .insertCustomer(
          CustomerEntity(name = name.trim(), phone = phone.trim(), createdAtEpochMillis = nowMillis()),
        )
    _state.update { it.copy(message = "$name added") }
    reload()
    return id
  }

  fun record(customerId: Long, type: KhataEntryType, amountPaise: Long, note: String = "") {
    viewModelScope.launch { recordNow(customerId, type, amountPaise, note) }
  }

  suspend fun recordNow(customerId: Long, type: KhataEntryType, amountPaise: Long, note: String = "") {
    if (amountPaise <= 0) {
      _state.update { it.copy(message = "Amount must be more than zero") }
      return
    }
    val stamp = nowMillis()
    database.withTransaction {
      val entryId =
        database
          .khataDao()
          .insertEntry(
            CreditEntryEntity(
              customerId = customerId,
              type = type.stored,
              amountPaise = amountPaise,
              atEpochMillis = stamp,
              byRole = "CASHIER",
              note = note.trim(),
            ),
          )
      database
        .syncOutboxDao()
        .enqueue(
          SyncOutboxEntity(
            entityType = SYNC_CREDIT_ENTRY,
            entityId = entryId,
            operation = SYNC_UPSERT,
            enqueuedAtEpochMillis = stamp,
          ),
        )
    }
    _state.update { it.copy(message = "${type.label} recorded") }
    reload()
    openCustomerId(customerId)
  }

  fun openCustomerId(customerId: Long) {
    viewModelScope.launch {
      val customer = database.khataDao().customerById(customerId)
      val entries = database.khataDao().entriesFor(customerId)
      _state.update { it.copy(openCustomer = customer, openEntries = entries) }
    }
  }

  fun closeCustomer() = _state.update { it.copy(openCustomer = null, openEntries = emptyList()) }

  fun balanceOf(entries: List<CreditEntryEntity>): Long =
    entries.sumOf { if (it.type == KhataEntryType.CREDIT.stored) it.amountPaise else -it.amountPaise }

  fun formattedBalance(paise: Long): String = "Rs ${Money.format(paise)}"

  companion object {
    const val SYNC_CREDIT_ENTRY = "CREDIT_ENTRY"
    const val SYNC_UPSERT = "UPSERT"

    fun factory(database: AppDatabase): ViewModelProvider.Factory =
      object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = KhataViewModel(database) as T
      }
  }
}

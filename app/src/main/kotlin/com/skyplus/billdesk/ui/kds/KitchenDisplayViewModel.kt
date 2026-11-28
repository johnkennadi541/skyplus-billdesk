package com.skyplus.billdesk.ui.kds

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.repository.KitchenDisplayRepository
import com.skyplus.billdesk.data.repository.KitchenPosRepository
import com.skyplus.billdesk.domain.kds.KdsItemStatus
import com.skyplus.billdesk.domain.kds.KdsTicket
import com.skyplus.billdesk.domain.kds.KitchenStationLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class KdsUiState(
    val loads: List<KitchenStationLoad> = emptyList(),
    val tickets: List<KdsTicket> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
    val alert: String? = null
)

class KitchenDisplayViewModel(application: Application) : AndroidViewModel(application) {
    private val db = KitchenPosDatabase.getInstance(application)
    private val dao: KitchenPosDao = db.dao()
    private val deviceId = Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID)
        ?.takeIf(String::isNotBlank) ?: UUID.randomUUID().toString()
    private val kds = KitchenDisplayRepository(db, dao, deviceId)
    private val orderRepository = KitchenPosRepository(db, dao, deviceId)
    private val mutable = MutableStateFlow(KdsUiState())
    val state: StateFlow<KdsUiState> = mutable.asStateFlow()

    init { refresh() }

    fun refresh() = launchAction {
        val (loads, tickets) = kds.load()
        mutable.value = mutable.value.copy(loads = loads, tickets = tickets, error = null)
    }

    fun setStatus(lineId: String, status: KdsItemStatus) = launchAction {
        if (status == KdsItemStatus.CANCELLED) {
            kds.cancelItem(lineId, orderRepository)
            mutable.value = mutable.value.copy(alert = "Cancellation applied with priority 100")
        } else {
            kds.setItemStatus(lineId, status)
            mutable.value = mutable.value.copy(alert = null)
        }
        val (loads, tickets) = kds.load()
        mutable.value = mutable.value.copy(loads = loads, tickets = tickets)
    }

    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutable.value = mutable.value.copy(busy = true, error = null)
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.value = mutable.value.copy(error = failure.message ?: "KDS operation failed")
            } finally {
                mutable.value = mutable.value.copy(busy = false)
            }
        }
    }
}

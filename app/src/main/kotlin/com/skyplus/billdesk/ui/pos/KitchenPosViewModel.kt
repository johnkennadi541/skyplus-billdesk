package com.skyplus.billdesk.ui.pos

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.local.KitchenPosDatabase
import com.skyplus.billdesk.data.local.dao.KitchenPosDao
import com.skyplus.billdesk.data.local.entity.KitchenStationEntity
import com.skyplus.billdesk.data.local.entity.MenuCategoryEntity
import com.skyplus.billdesk.data.local.entity.MenuItemEntity
import com.skyplus.billdesk.data.local.entity.OrderLineEntity
import com.skyplus.billdesk.data.local.entity.RestaurantOrderEntity
import com.skyplus.billdesk.data.local.entity.TableLeaseEntity
import com.skyplus.billdesk.data.repository.KitchenPosRepository
import com.skyplus.billdesk.data.repository.TableLeaseConflictException
import com.skyplus.billdesk.domain.kot.KotBuilder
import com.skyplus.billdesk.domain.kot.KotSlip
import com.skyplus.billdesk.domain.kot.OrderLineInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

 data class PosUiState(
    val stations: List<KitchenStationEntity> = emptyList(),
    val categories: List<MenuCategoryEntity> = emptyList(),
    val menuItems: List<MenuItemEntity> = emptyList(),
    val order: RestaurantOrderEntity? = null,
    val orderLines: List<OrderLineEntity> = emptyList(),
    val lease: TableLeaseEntity? = null,
    val kotSlips: List<KotSlip> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
    val message: String? = null
)

class KitchenPosViewModel(application: Application) : AndroidViewModel(application) {
    private val database = KitchenPosDatabase.getInstance(application)
    private val dao: KitchenPosDao = database.dao()
    private val deviceId = Settings.Secure.getString(application.contentResolver, Settings.Secure.ANDROID_ID)
        ?.takeIf(String::isNotBlank) ?: UUID.randomUUID().toString()
    private val repository = KitchenPosRepository(database, dao, deviceId)
    private val kotBuilder = KotBuilder(dao)
    private val mutableState = MutableStateFlow(PosUiState())
    val state: StateFlow<PosUiState> = mutableState.asStateFlow()

    init { refresh() }

    fun refresh() = launchAction {
        mutableState.value = mutableState.value.copy(
            stations = dao.getActiveStations(), categories = dao.activeCategories(),
            menuItems = dao.allActiveMenuItems(), error = null
        )
        mutableState.value.order?.let { loadOrder(it) }
    }

    fun saveStation(name: String, code: String, languageTag: String, staff: Int, prepSeconds: Int) = launchAction {
        val station = KitchenStationEntity(
            id = UUID.randomUUID().toString(), code = code.trim(), displayName = name.trim(),
            languageTag = languageTag, activeStaffCount = staff, averagePrepSeconds = prepSeconds
        )
        repository.saveStation(station)
        refreshData("Station saved")
    }

    fun saveCategory(name: String) = launchAction {
        repository.saveCategory(MenuCategoryEntity(UUID.randomUUID().toString(), name.trim()))
        refreshData("Category saved")
    }

    fun saveMenuItem(
        name: String, code: String, categoryId: String, stationId: String,
        pricePaise: Long, gstBasisPoints: Int, translations: Map<String, String>
    ) = launchAction {
        val item = MenuItemEntity(
            id = UUID.randomUUID().toString(), code = code.trim(), name = name.trim(),
            categoryId = categoryId, stationId = stationId, pricePaise = pricePaise,
            taxBasisPoints = gstBasisPoints, updatedAtEpochMillis = System.currentTimeMillis()
        )
        repository.saveMenuItem(item, translations)
        refreshData("Menu item and translations saved")
    }

    fun openOrder(orderType: String, tableNumber: String?) = launchAction {
        val order = repository.createOrder(orderType = orderType, tableNumber = tableNumber)
        mutableState.value = mutableState.value.copy(order = order, orderLines = emptyList(), kotSlips = emptyList())
        if (tableNumber != null) mutableState.value = mutableState.value.copy(lease = repository.renewTableLease(tableNumber))
        mutableState.value = mutableState.value.copy(message = "Order opened")
    }

    fun renewLease() = launchAction {
        val table = mutableState.value.order?.tableNumber ?: return@launchAction
        mutableState.value = mutableState.value.copy(lease = repository.renewTableLease(table))
        mutableState.value = mutableState.value.copy(message = "Table lease renewed for 10 seconds")
    }

    fun addItem(menuItemId: String, quantity: Int, note: String) = launchAction {
        val order = requireNotNull(mutableState.value.order) { "Open an order first" }
        repository.addItem(order.id, menuItemId = menuItemId, quantity = quantity, note = note)
        loadOrder(order)
    }

    fun changeQuantity(lineId: String, quantity: Int) = launchAction {
        repository.changeQuantity(lineId, quantity)
        mutableState.value.order?.let { loadOrder(it) }
    }

    fun cancelItem(lineId: String) = launchAction {
        repository.cancelItem(lineId)
        mutableState.value = mutableState.value.copy(message = "Item cancelled (priority event)")
        mutableState.value.order?.let { loadOrder(it) }
    }

    fun cancelOrder() = launchAction {
        val order = requireNotNull(mutableState.value.order) { "No open order" }
        repository.cancelOrder(order.id)
        mutableState.value = mutableState.value.copy(order = order.copy(status = "CANCELLED"), orderLines = emptyList(), kotSlips = emptyList(), message = "Order cancelled (priority event)")
    }

    fun sendKot() = launchAction {
        val order = requireNotNull(mutableState.value.order) { "Open an order first" }
        val lines = mutableState.value.orderLines.filter { it.status == "ACTIVE" }
        val inputs = lines.map { OrderLineInput(it.id, it.menuItemId, it.quantity, it.note) }
        val target = order.tableNumber ?: "Takeaway ${order.id.take(8)}"
        val slips = kotBuilder.buildStationKotSlips(order.id, target, inputs)
        mutableState.value = mutableState.value.copy(kotSlips = slips, message = "KOT preview ready")
    }

    private suspend fun loadOrder(order: RestaurantOrderEntity) {
        mutableState.value = mutableState.value.copy(
            order = order,
            orderLines = if (order.status == "OPEN") dao.activeOrderLines(order.id) else emptyList()
        )
    }

    private suspend fun refreshData(message: String) {
        mutableState.value = mutableState.value.copy(
            stations = dao.getActiveStations(), categories = dao.activeCategories(),
            menuItems = dao.allActiveMenuItems(), message = message
        )
    }

    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.value = mutableState.value.copy(busy = true, error = null)
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (conflict: TableLeaseConflictException) {
                mutableState.value = mutableState.value.copy(error = "Table lease conflict: ${conflict.message}")
            } catch (failure: Exception) {
                mutableState.value = mutableState.value.copy(error = failure.message ?: "Operation failed")
            } finally {
                mutableState.value = mutableState.value.copy(busy = false)
            }
        }
    }
}

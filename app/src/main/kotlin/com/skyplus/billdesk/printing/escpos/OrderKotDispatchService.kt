package com.skyplus.billdesk.printing.escpos

import com.skyplus.billdesk.domain.kot.KotBuilder
import com.skyplus.billdesk.domain.kot.KotSlip
import com.skyplus.billdesk.domain.kot.OrderLineInput

/** Explicit order -> multilingual station KOT -> ESC/POS dispatch boundary. */
class OrderKotDispatchService(
    private val kotBuilder: KotBuilder,
    private val dispatcher: KotEscPosDispatcher
) {
    suspend fun buildAndDispatch(
        orderId: String,
        tableOrToken: String,
        lines: List<OrderLineInput>
    ): List<EscPosDispatchStatus> {
        val slips: List<KotSlip> = kotBuilder.buildStationKotSlips(orderId, tableOrToken, lines)
        return dispatcher.dispatch(slips)
    }
}

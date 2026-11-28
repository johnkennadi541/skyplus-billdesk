package com.skyplus.billdesk.printing.escpos

import com.skyplus.billdesk.domain.kot.KotSlip
import java.nio.charset.Charset

/** Converts a station KOT preview to a basic ESC/POS byte stream (not a bill formatter). */
class EscPosKotEncoder(
    /** Choose a charset supported by the configured printer; UTF-8 is a safe byte fallback, not universal glyph support. */
    private val charset: Charset = Charsets.UTF_8
) {
    fun encode(slip: KotSlip): ByteArray {
        val out = ArrayList<Byte>()
        fun command(vararg values: Int) { values.forEach { out += it.toByte() } }
        fun text(value: String) { value.toByteArray(charset).forEach { out += it } }

        command(0x1B, 0x40) // initialize
        command(0x1B, 0x61, 0x01) // center
        command(0x1B, 0x45, 0x01) // bold on
        text("KITCHEN ORDER\n")
        command(0x1B, 0x45, 0x00)
        text("${slip.stationName} [${slip.languageCode}]\n")
        text("Order: ${slip.orderId}\nTable/Token: ${slip.tableOrToken}\n")
        text("--------------------------------\n")
        command(0x1B, 0x61, 0x00) // left
        slip.lines.forEach { line ->
            text("${line.quantity} x ${line.displayItemName}\n")
            if (line.displayItemName != line.fallbackOriginalName) {
                text("Original: ${line.fallbackOriginalName}\n")
            }
            line.specialNote?.takeIf(String::isNotBlank)?.let { text("NOTE: $it\n") }
        }
        text("\n\n")
        command(0x1D, 0x56, 0x42, 0x00) // partial cut where supported
        return out.toByteArray()
    }
}

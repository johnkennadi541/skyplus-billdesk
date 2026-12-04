package com.skyplus.billdesk.printing

/**
 * The handful of ESC/POS commands a bill needs, and nothing else.
 *
 * ESC/POS is the language of every cheap thermal printer sold in India. The whole
 * protocol is far larger than this; a receipt uses init, alignment, bold, a feed and
 * a cut, so those are the ones implemented and tested. Every other command is one
 * the printer may or may not support, and a half-supported command prints garbage
 * instead of a bill.
 *
 * The bytes are built here rather than sent as we go so the output can be asserted
 * in a test without a printer.
 */
class EscPosBuilder {

  private val out = mutableListOf<Byte>()

  fun init(): EscPosBuilder = apply {
    out += 0x1B.toByte(); out += 0x40.toByte() // ESC @ - reset
  }

  fun alignLeft(): EscPosBuilder = align(0)
  fun alignCentre(): EscPosBuilder = align(1)

  private fun align(mode: Int): EscPosBuilder = apply {
    out += 0x1B.toByte(); out += 0x61.toByte(); out += mode.toByte() // ESC a n
  }

  fun bold(on: Boolean): EscPosBuilder = apply {
    out += 0x1B.toByte(); out += 0x45.toByte(); out += (if (on) 1 else 0).toByte() // ESC E n
  }

  fun doubleHeight(on: Boolean): EscPosBuilder = apply {
    out += 0x1D.toByte(); out += 0x21.toByte(); out += (if (on) 0x11 else 0x00).toByte() // GS ! n
  }

  /** One line of text. Non-ASCII characters are replaced: most rolls have no glyph for them. */
  fun line(text: String): EscPosBuilder = apply {
    val safe = text.map { if (it.code in 32..126) it else '?' }.joinToString("")
    safe.toByteArray(Charsets.US_ASCII).forEach { out += it }
    out += 0x0A.toByte()
  }

  fun feed(lines: Int = 1): EscPosBuilder = apply {
    out += 0x1B.toByte(); out += 0x64.toByte(); out += lines.toByte() // ESC d n
  }

  fun cut(): EscPosBuilder = apply {
    out += 0x1D.toByte(); out += 0x56.toByte(); out += 0x42.toByte(); out += 0x00.toByte() // GS V B 0
  }

  fun build(): ByteArray = out.toByteArray()
}

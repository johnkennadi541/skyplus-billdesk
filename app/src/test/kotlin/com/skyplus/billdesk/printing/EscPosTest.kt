package com.skyplus.billdesk.printing

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The bytes handed to the printer. A wrong command does not fail loudly — it prints
 * a page of rubbish — so the sequences are asserted here.
 */
class EscPosTest {

  @Test
  fun `init resets the printer`() {
    assertArrayEquals(byteArrayOf(0x1B, 0x40), EscPosBuilder().init().build())
  }

  @Test
  fun `bold on and off use ESC E`() {
    val bytes = EscPosBuilder().bold(true).bold(false).build()

    assertArrayEquals(byteArrayOf(0x1B, 0x45, 0x01, 0x1B, 0x45, 0x00), bytes)
  }

  @Test
  fun `a line ends with a newline`() {
    val bytes = EscPosBuilder().line("TOTAL").build()

    assertEquals("TOTAL".length + 1, bytes.size)
    assertEquals(0x0A.toByte(), bytes.last())
  }

  @Test
  fun `characters the printer cannot draw become question marks`() {
    val bytes = EscPosBuilder().line("Rs 100 ₹").build()
    val text = String(bytes, Charsets.US_ASCII)

    assertEquals("Rs 100 ??\n", text)
  }

  @Test
  fun `the cut command is the one these printers expect`() {
    assertArrayEquals(byteArrayOf(0x1D, 0x56, 0x42, 0x00), EscPosBuilder().cut().build())
  }

  @Test
  fun `feed advances the paper`() {
    assertArrayEquals(byteArrayOf(0x1B, 0x64, 0x03), EscPosBuilder().feed(3).build())
  }
}

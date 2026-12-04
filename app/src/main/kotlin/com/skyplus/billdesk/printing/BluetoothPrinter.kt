package com.skyplus.billdesk.printing

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.IOException
import java.util.UUID

/** A printer the phone already knows about. */
data class PrinterDevice(val name: String, val address: String)

/**
 * Sends bytes to a paired Bluetooth thermal printer.
 *
 * Almost every receipt printer in this market speaks the serial port profile over
 * Bluetooth Classic, which is why the well-known SPP UUID is used rather than
 * discovering services. The connection is opened, written, flushed and closed for
 * each bill: a socket held open across a shift is a socket that dies silently when
 * the printer sleeps, and then the next bill prints nothing with no error.
 */
class BluetoothPrinter(private val context: Context) {

  fun hasPermission(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
      PackageManager.PERMISSION_GRANTED
  }

  @SuppressLint("MissingPermission")
  fun pairedPrinters(): List<PrinterDevice> {
    if (!hasPermission()) return emptyList()
    val adapter: BluetoothAdapter =
      (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return emptyList()
    if (!adapter.isEnabled) return emptyList()
    return adapter.bondedDevices
      .map { device: BluetoothDevice ->
        PrinterDevice(name = device.name ?: "Printer", address = device.address)
      }
      .sortedBy { it.name.lowercase() }
  }

  /** Writes [bytes] to the printer at [address]. Returns a human-readable failure, or null. */
  @SuppressLint("MissingPermission")
  fun print(address: String, bytes: ByteArray): String? {
    if (!hasPermission()) return "Bluetooth permission is needed to print"
    val adapter: BluetoothAdapter =
      (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        ?: return "This phone has no Bluetooth"
    if (!adapter.isEnabled) return "Turn Bluetooth on first"

    val device =
      adapter.bondedDevices.firstOrNull { it.address == address }
        ?: return "That printer is not paired with this phone"

    var socket: BluetoothSocket? = null
    return try {
      socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
      adapter.cancelDiscovery()
      socket.connect()
      socket.outputStream.apply {
        write(bytes)
        flush()
      }
      null
    } catch (error: IOException) {
      "Could not print: ${error.message ?: "the printer did not answer"}"
    } finally {
      runCatching { socket?.close() }
    }
  }

  private companion object {
    /** The serial port profile, which is what these printers implement. */
    val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
  }
}

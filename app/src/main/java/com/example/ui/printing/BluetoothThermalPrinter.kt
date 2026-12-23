package com.example.ui.printing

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

data class PairedBluetoothPrinter(
    val name: String,
    val address: String
)

data class DiscoveredBluetoothDevice(
    val name: String,
    val address: String,
    val isBonded: Boolean = false,
    val isBonding: Boolean = false,
    val rssi: Int? = null,
    val isLikelyPrinter: Boolean = isLikelyThermalPrinterName(name)
)

sealed interface BluetoothStatus {
    data object Ready : BluetoothStatus
    data object Unsupported : BluetoothStatus
    data object Disabled : BluetoothStatus
    data object PermissionRequired : BluetoothStatus
}

private val THERMAL_PRINTER_KEYWORDS = listOf(
    "print", "pos", "xp-", "xprinter", "mpt", "rpp", "rp-", "rp58", "rp80",
    "bt-", "btp", "thermal", "sunmi", "epson", "star ", "bixolon", "rugtek",
    "sewoo", "gprinter", "goojprt", "hoin", "munbyn", "zjiang", "innerprinter",
    "mtp-", "pt-", "tsp", "tm-", "blue tooth printer", "esc"
)

/**
 * Pure JVM helper identifying Bluetooth names that likely represent ESC/POS thermal printers.
 */
fun isLikelyThermalPrinterName(name: String): Boolean {
    val lower = name.trim().lowercase()
    if (lower.isEmpty()) return false
    return THERMAL_PRINTER_KEYWORDS.any { lower.contains(it) }
}

/**
 * Sorts discovered devices so likely thermal printers surface first, followed by stronger signal and name.
 */
fun sortDiscoveredBluetoothDevices(
    devices: List<DiscoveredBluetoothDevice>
): List<DiscoveredBluetoothDevice> = devices.sortedWith(
    compareByDescending<DiscoveredBluetoothDevice> { it.isLikelyPrinter }
        .thenByDescending { it.isBonded }
        .thenByDescending { it.rssi ?: Int.MIN_VALUE }
        .thenBy { it.name.lowercase() }
)

/**
 * Bluetooth Classic SPP discovery, pairing, and transport for ESC/POS thermal printers.
 * Uses `BLUETOOTH_SCAN` (`neverForLocation`) + `BLUETOOTH_CONNECT` on Android 12+,
 * and legacy `ACCESS_FINE_LOCATION` (maxSdkVersion 30) strictly on Android 7–11.
 */
object BluetoothThermalPrinter {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun requiredScanPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasConnectPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun hasScanPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_SCAN
            ) == PackageManager.PERMISSION_GRANTED && hasConnectPermission(context)
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }

    private fun getAdapter(context: Context): BluetoothAdapter? {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return manager?.adapter
    }

    fun checkStatus(context: Context): BluetoothStatus {
        val adapter = getAdapter(context) ?: return BluetoothStatus.Unsupported
        if (!hasConnectPermission(context)) return BluetoothStatus.PermissionRequired
        return try {
            if (adapter.isEnabled) BluetoothStatus.Ready else BluetoothStatus.Disabled
        } catch (_: SecurityException) {
            BluetoothStatus.PermissionRequired
        }
    }

    fun checkScanStatus(context: Context): BluetoothStatus {
        val adapter = getAdapter(context) ?: return BluetoothStatus.Unsupported
        if (!hasScanPermission(context)) return BluetoothStatus.PermissionRequired
        return try {
            if (adapter.isEnabled) BluetoothStatus.Ready else BluetoothStatus.Disabled
        } catch (_: SecurityException) {
            BluetoothStatus.PermissionRequired
        }
    }

    @SuppressLint("MissingPermission")
    fun listPairedPrinters(context: Context): List<PairedBluetoothPrinter> {
        if (!hasConnectPermission(context)) return emptyList()
        val adapter = getAdapter(context) ?: return emptyList()
        return try {
            if (!adapter.isEnabled) return emptyList()
            adapter.bondedDevices
                .orEmpty()
                .map { device ->
                    PairedBluetoothPrinter(
                        name = device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Device",
                        address = device.address
                    )
                }
                .sortedWith(
                    compareByDescending<PairedBluetoothPrinter> { isLikelyThermalPrinterName(it.name) }
                        .thenBy { it.name.lowercase() }
                )
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery(context: Context): Result<Unit> {
        val status = checkScanStatus(context)
        when (status) {
            BluetoothStatus.Unsupported ->
                return Result.failure(IOException("Bluetooth is not supported on this device."))
            BluetoothStatus.Disabled ->
                return Result.failure(IOException("Turn on Bluetooth to scan for nearby thermal printers."))
            BluetoothStatus.PermissionRequired ->
                return Result.failure(SecurityException("Bluetooth scan permission is required."))
            BluetoothStatus.Ready -> Unit
        }
        val adapter = getAdapter(context)
            ?: return Result.failure(IOException("Bluetooth adapter is unavailable."))
        return try {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            val started = adapter.startDiscovery()
            if (started) Result.success(Unit)
            else Result.failure(IOException("Could not start Bluetooth scan. Try again or use Bluetooth Settings."))
        } catch (se: SecurityException) {
            Result.failure(se)
        }
    }

    @SuppressLint("MissingPermission")
    fun cancelDiscovery(context: Context) {
        if (!hasScanPermission(context)) return
        val adapter = getAdapter(context) ?: return
        runCatching {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun pairDevice(context: Context, address: String): Result<Unit> {
        if (address.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid Bluetooth device address."))
        }
        if (!hasConnectPermission(context)) {
            return Result.failure(SecurityException("Bluetooth permission is required to pair."))
        }
        val adapter = getAdapter(context)
            ?: return Result.failure(IOException("Bluetooth adapter is unavailable."))
        return try {
            cancelDiscovery(context)
            val device = adapter.getRemoteDevice(address)
            if (device.bondState == BluetoothDevice.BOND_BONDED) {
                return Result.success(Unit)
            }
            val initiated = device.createBond()
            if (initiated) Result.success(Unit)
            else Result.failure(IOException("Could not start pairing. Try pairing from Bluetooth Settings."))
        } catch (se: SecurityException) {
            Result.failure(se)
        } catch (e: IllegalArgumentException) {
            Result.failure(IllegalArgumentException("Invalid Bluetooth address."))
        }
    }

    @SuppressLint("MissingPermission")
    fun safeDeviceName(context: Context, device: BluetoothDevice): String {
        if (!hasConnectPermission(context)) return "Bluetooth Device"
        return try {
            device.name?.takeIf { it.isNotBlank() } ?: "Bluetooth Device"
        } catch (_: SecurityException) {
            "Bluetooth Device"
        }
    }

    @SuppressLint("MissingPermission")
    fun safeBondState(context: Context, device: BluetoothDevice): Int {
        if (!hasConnectPermission(context)) return BluetoothDevice.BOND_NONE
        return try {
            device.bondState
        } catch (_: SecurityException) {
            BluetoothDevice.BOND_NONE
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendBytes(
        context: Context,
        printerAddress: String,
        bytes: ByteArray
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (printerAddress.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Select a Bluetooth printer first."))
        }
        val status = checkStatus(context)
        when (status) {
            BluetoothStatus.Unsupported ->
                return@withContext Result.failure(IOException("Bluetooth is not available on this device."))
            BluetoothStatus.Disabled ->
                return@withContext Result.failure(IOException("Bluetooth is turned off. Turn it on or use System Print / PDF."))
            BluetoothStatus.PermissionRequired ->
                return@withContext Result.failure(SecurityException("Bluetooth permission is required to print."))
            BluetoothStatus.Ready -> Unit
        }

        val adapter = getAdapter(context)
            ?: return@withContext Result.failure(IOException("Bluetooth adapter unavailable."))

        val device: BluetoothDevice = try {
            adapter.getRemoteDevice(printerAddress)
        } catch (_: IllegalArgumentException) {
            return@withContext Result.failure(IllegalArgumentException("Saved printer address is invalid. Please re-select it."))
        }

        var socket: BluetoothSocket? = null
        try {
            // Try standard secure SPP socket first, then insecure fallback for generic thermal printers
            socket = tryConnect(device, secure = true) ?: tryConnect(device, secure = false)
                ?: return@withContext Result.failure(
                    IOException("Could not connect to printer. Make sure it is powered on and nearby.")
                )

            val output = socket.outputStream
            // Write in small chunks so low-RAM thermal printer buffers never drop bytes
            val chunkSize = 512
            var offset = 0
            while (offset < bytes.size) {
                val end = (offset + chunkSize).coerceAtMost(bytes.size)
                output.write(bytes, offset, end - offset)
                output.flush()
                offset = end
                if (offset < bytes.size) delay(20L)
            }
            // Brief settle time before closing RFCOMM channel so printer finishes draining buffer
            delay(250L)
            Result.success(Unit)
        } catch (se: SecurityException) {
            Result.failure(se)
        } catch (e: IOException) {
            Result.failure(IOException("Print failed: ${e.message ?: "connection lost"}."))
        } finally {
            runCatching { socket?.close() }
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryConnect(device: BluetoothDevice, secure: Boolean): BluetoothSocket? {
        val candidate = runCatching {
            if (secure) device.createRfcommSocketToServiceRecord(SPP_UUID)
            else device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)
        }.getOrNull() ?: return null

        return try {
            candidate.connect()
            candidate
        } catch (_: Exception) {
            runCatching { candidate.close() }
            null
        }
    }
}

package com.example.ui.printing

import android.content.Context

data class ThermalPrinterSettings(
    val paperWidth: ThermalPaperWidth = ThermalPaperWidth.MM_58,
    val lastPrinterAddress: String = "",
    val lastPrinterName: String = "",
    val includeUpiQr: Boolean = true,
    val autoCut: Boolean = false
)

/**
 * Persists thermal printer preferences locally on each checkout device via SharedPreferences.
 */
object ThermalPrinterPrefs {
    private const val PREFS_NAME = "ledgerly_thermal_printer_prefs"
    private const val KEY_PAPER_WIDTH_MM = "paper_width_mm"
    private const val KEY_PRINTER_ADDRESS = "last_printer_address"
    private const val KEY_PRINTER_NAME = "last_printer_name"
    private const val KEY_INCLUDE_UPI_QR = "include_upi_qr"
    private const val KEY_AUTO_CUT = "auto_cut"

    fun load(context: Context): ThermalPrinterSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val widthMm = prefs.getInt(KEY_PAPER_WIDTH_MM, ThermalPaperWidth.MM_58.mm)
        val width = ThermalPaperWidth.fromMm(widthMm)
        return ThermalPrinterSettings(
            paperWidth = width,
            lastPrinterAddress = prefs.getString(KEY_PRINTER_ADDRESS, "").orEmpty(),
            lastPrinterName = prefs.getString(KEY_PRINTER_NAME, "").orEmpty(),
            includeUpiQr = prefs.getBoolean(KEY_INCLUDE_UPI_QR, true),
            autoCut = prefs.getBoolean(KEY_AUTO_CUT, width == ThermalPaperWidth.MM_80)
        )
    }

    fun savePaperWidth(context: Context, width: ThermalPaperWidth) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PAPER_WIDTH_MM, width.mm)
            .apply()
    }

    fun savePrinter(context: Context, address: String, name: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRINTER_ADDRESS, address)
            .putString(KEY_PRINTER_NAME, name)
            .apply()
    }

    fun saveIncludeUpiQr(context: Context, include: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_INCLUDE_UPI_QR, include)
            .apply()
    }

    fun saveAutoCut(context: Context, autoCut: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CUT, autoCut)
            .apply()
    }
}

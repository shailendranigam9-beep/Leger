package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.example.data.KhataAccount
import java.net.URLEncoder

enum class ReminderTone(val label: String) {
    FRIENDLY("Friendly"),
    FIRM_OVERDUE("Firm Overdue"),
    THANK_YOU("Thank You")
}

private const val WHATSAPP_PACKAGE = "com.whatsapp"
private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

/**
 * Selects the most appropriate default message tone for a customer's current status.
 */
fun defaultReminderTone(account: KhataAccount, isOverdue: Boolean): ReminderTone = when {
    !account.hasDueBalance -> ReminderTone.THANK_YOU
    isOverdue -> ReminderTone.FIRM_OVERDUE
    else -> ReminderTone.FRIENDLY
}

/**
 * Strips formatting from a phone number and returns digits only if long enough
 * to represent a valid WhatsApp recipient (>= 7 digits), otherwise null.
 */
fun sanitizePhoneForWhatsApp(rawPhone: String): String? {
    val digits = rawPhone.filter(Char::isDigit)
    return digits.takeIf { it.length >= 7 }
}

/**
 * Builds a wa.me deep link with UTF-8 percent-encoded message text.
 */
fun buildWhatsAppUri(phoneDigits: String, message: String): String {
    val encoded = URLEncoder.encode(message, "UTF-8").replace("+", "%20")
    return "https://wa.me/$phoneDigits?text=$encoded"
}

/**
 * Generates an auto-filled payment reminder message tailored to the selected tone,
 * store identity, customer balance, unpaid age, and optional merchant UPI ID.
 */
fun buildWhatsAppReminderMessage(
    tone: ReminderTone,
    storeName: String,
    customerName: String,
    formattedBalance: String,
    daysElapsed: Int,
    upiId: String,
    hasDueBalance: Boolean
): String {
    val cleanStore = storeName.trim().ifEmpty { "our store" }
    val cleanCustomer = customerName.trim().ifEmpty { "there" }
    val cleanUpi = upiId.trim()
    val upiLine = if (cleanUpi.isNotEmpty() && hasDueBalance) "\nPay via UPI: $cleanUpi" else ""

    return when (tone) {
        ReminderTone.FRIENDLY -> {
            if (!hasDueBalance) {
                "Hi $cleanCustomer, just a quick note from $cleanStore — your Khata balance is completely clear ($formattedBalance due). Thank you for shopping with us!"
            } else {
                val ageClause = if (daysElapsed > 0) " (last updated ${daysElapsed}d ago)" else ""
                buildString {
                    append("Hi $cleanCustomer, hope you're doing well! ")
                    append("This is a friendly reminder from $cleanStore that your current Khata balance is $formattedBalance$ageClause.")
                    if (upiLine.isNotEmpty()) {
                        appendLine()
                        append(upiLine.trimStart('\n'))
                    }
                    appendLine()
                    append("Whenever convenient, please let us know. Thank you!")
                }
            }
        }

        ReminderTone.FIRM_OVERDUE -> {
            if (!hasDueBalance) {
                "Hello $cleanCustomer, your Khata account with $cleanStore is settled ($formattedBalance due). Thank you for your timely payment!"
            } else {
                val durationPhrase = when {
                    daysElapsed == 1 -> "for 1 day"
                    daysElapsed > 1 -> "for $daysElapsed days"
                    else -> ""
                }
                buildString {
                    append("Hello $cleanCustomer, ")
                    append("your Khata balance of $formattedBalance at $cleanStore has been pending")
                    if (durationPhrase.isNotEmpty()) append(" $durationPhrase")
                    append(". Kindly clear this overdue amount at the earliest.")
                    if (upiLine.isNotEmpty()) {
                        appendLine()
                        append(upiLine.trimStart('\n'))
                    }
                    appendLine()
                    append("Please reply once paid so we can update your ledger immediately. Thank you.")
                }
            }
        }

        ReminderTone.THANK_YOU -> {
            if (!hasDueBalance) {
                "Hi $cleanCustomer, thank you for clearing your Khata account with $cleanStore! Your balance is now $formattedBalance. We appreciate your trust and look forward to serving you again."
            } else {
                buildString {
                    append("Hi $cleanCustomer, thank you for your recent business and support at $cleanStore! ")
                    append("For your reference, your remaining Khata balance is $formattedBalance.")
                    if (upiLine.isNotEmpty()) {
                        appendLine()
                        append(upiLine.trimStart('\n'))
                    }
                    appendLine()
                    append("We truly appreciate you!")
                }
            }
        }
    }
}

private fun findInstalledWhatsAppPackage(context: Context): String? {
    val pm = context.packageManager
    for (pkg in listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)) {
        try {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
            return pkg
        } catch (_: NoSuchMethodError) {
            @Suppress("DEPRECATION")
            try {
                pm.getPackageInfo(pkg, 0)
                return pkg
            } catch (_: PackageManager.NameNotFoundException) {
                // try next
            }
        } catch (_: PackageManager.NameNotFoundException) {
            // try next
        }
    }
    return null
}

/**
 * Opens WhatsApp (or WhatsApp Business) pre-filled with [message] for [rawPhone].
 * Falls back gracefully to the system share sheet if no phone is saved or WhatsApp isn't installed.
 */
fun launchWhatsAppReminder(
    context: Context,
    rawPhone: String,
    subject: String,
    message: String,
    onNotice: (String) -> Unit
) {
    val phoneDigits = sanitizePhoneForWhatsApp(rawPhone)
    val whatsAppPkg = findInstalledWhatsAppPackage(context)

    if (phoneDigits != null) {
        val uri = Uri.parse(buildWhatsAppUri(phoneDigits, message))
        val directIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (whatsAppPkg != null) setPackage(whatsAppPkg)
        }
        try {
            context.startActivity(directIntent)
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to generic share sheet
        }
    } else if (whatsAppPkg != null) {
        val directShare = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage(whatsAppPkg)
            putExtra(Intent.EXTRA_TEXT, message)
        }
        try {
            context.startActivity(directShare)
            return
        } catch (_: ActivityNotFoundException) {
            // Fall through to generic share sheet
        }
    }

    onNotice(
        if (whatsAppPkg == null) "WhatsApp is not installed — opening share sheet instead."
        else "No valid phone saved — pick the contact in the share sheet."
    )
    sharePlainReminder(context, subject, message, onNotice)
}

fun sharePlainReminder(
    context: Context,
    subject: String,
    message: String,
    onError: (String) -> Unit
) {
    try {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, message)
        }
        context.startActivity(Intent.createChooser(sendIntent, "Share payment reminder"))
    } catch (_: ActivityNotFoundException) {
        onError("No app available to share this reminder.")
    }
}

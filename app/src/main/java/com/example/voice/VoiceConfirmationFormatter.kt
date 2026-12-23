package com.example.voice

import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.PurchasePaymentStatus
import com.example.util.formatCurrency
import kotlin.math.abs

/**
 * Pure-JVM builder turning resolved VoiceActions into visual summary cards and
 * concise Hindi/Hinglish/English spoken confirmation prompts.
 */
object VoiceConfirmationFormatter {

    fun build(
        action: VoiceAction,
        settings: BusinessSettings,
        inventory: List<InventoryItem>,
        locale: VoiceLocaleOption
    ): PendingVoiceConfirmation? {
        val currency = settings.currencySymbol
        val invById = inventory.associateBy { it.id }
        val isEnglish = locale == VoiceLocaleOption.ENGLISH

        return when (action) {
            is VoiceAction.CreateBill -> {
                val lines = action.items.map { line ->
                    val inv = line.itemId.takeIf { it.isNotBlank() }?.let { invById[it] }
                    val fallback = inv?.unitPrice ?: 0.0
                    line.toBillLineItem(fallback)
                }
                val subtotal = lines.sumOf(BillLineItem::lineTotal)
                val discountAmt = subtotal * (action.discountPercent.coerceIn(0.0, 100.0) / 100.0)
                val taxable = (subtotal - discountAmt).coerceAtLeast(0.0)
                val taxAmt = taxable * (settings.defaultTaxRate.coerceIn(0.0, 100.0) / 100.0)
                val total = taxable + taxAmt
                val formattedTotal = formatCurrency(total, currency)

                val statusText = when {
                    action.recordToKhata -> "Khata Credit"
                    action.status == BillStatus.PAID -> "Paid (${action.paymentMode.label})"
                    action.status == BillStatus.DRAFT -> "Held Bill"
                    else -> "Pending"
                }
                val summary = buildList {
                    add("Customer: ${action.customerName.ifBlank { "Walk-in Customer" }}")
                    lines.take(5).forEach {
                        add("${it.quantity}× ${it.name} — ${formatCurrency(it.lineTotal, currency)}")
                    }
                    if (lines.size > 5) add("+${lines.size - 5} more items")
                    if (action.discountPercent > 0.0) add("Discount: ${action.discountPercent}%")
                    add("Status: $statusText")
                    add("Total: $formattedTotal")
                }
                val spoken = if (isEnglish) {
                    "Save ${statusText.lowercase()} bill for ${action.customerName.ifBlank { "walk-in customer" }}, total $formattedTotal? Say Yes or No."
                } else {
                    "${action.customerName.ifBlank { "Walk-in customer" }} ka $formattedTotal ka $statusText bill save karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Create Bill",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Save Bill"
                )
            }

            is VoiceAction.MarkBillPaid -> {
                val label = action.resolvedLabel.ifBlank { action.billRef }
                val amtStr = if (action.resolvedAmount > 0.0) formatCurrency(action.resolvedAmount, currency) else ""
                val summary = buildList {
                    add("Invoice: $label")
                    if (amtStr.isNotEmpty()) add("Amount: $amtStr")
                    add("Payment Mode: ${action.paymentMode.label}")
                }
                val spoken = if (isEnglish) {
                    "Mark invoice $label as paid via ${action.paymentMode.label}? Say Yes or No."
                } else {
                    "Bill $label ko ${action.paymentMode.label} se paid mark karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Mark Bill Paid",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Mark Paid"
                )
            }

            is VoiceAction.DeleteBill -> {
                val label = action.resolvedLabel.ifBlank { action.billRef }
                val summary = buildList {
                    add("Invoice: $label")
                    if (action.resolvedAmount > 0.0) add("Amount: ${formatCurrency(action.resolvedAmount, currency)}")
                    add("This removes the invoice permanently.")
                }
                val spoken = if (isEnglish) {
                    "Delete invoice $label permanently? Say Yes or No."
                } else {
                    "Bill $label delete kar doon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Delete Invoice",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    isDestructive = true,
                    confirmLabel = "Delete"
                )
            }

            is VoiceAction.HoldBill -> {
                val tag = action.holdTag.ifBlank { action.customerName.ifBlank { "Held Bill" } }
                val lines = action.items.map { line ->
                    val inv = line.itemId.takeIf { it.isNotBlank() }?.let { invById[it] }
                    line.toBillLineItem(inv?.unitPrice ?: 0.0)
                }
                val summary = buildList {
                    add("Tag: $tag")
                    if (action.customerName.isNotBlank()) add("Customer: ${action.customerName}")
                    lines.take(4).forEach { add("${it.quantity}× ${it.name}") }
                    if (lines.size > 4) add("+${lines.size - 4} more items")
                    add("Stock deducts only when finalized.")
                }
                val spoken = if (isEnglish) {
                    "Hold bill with tag $tag? Say Yes or No."
                } else {
                    "$tag naam se bill hold kar doon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Hold / Park Bill",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Hold Bill"
                )
            }

            is VoiceAction.FinalizeHeldBill -> {
                val label = action.resolvedLabel.ifBlank { action.billRefOrTag }
                val modeText = if (action.recordToKhata) "Khata Credit" else "${action.targetStatus.label} (${action.paymentMode.label})"
                val summary = buildList {
                    add("Held Bill: $label")
                    if (action.resolvedAmount > 0.0) add("Total: ${formatCurrency(action.resolvedAmount, currency)}")
                    add("Finalize as: $modeText")
                    add("Inventory stock will now be deducted.")
                }
                val spoken = if (isEnglish) {
                    "Finalize held bill $label as $modeText? Say Yes or No."
                } else {
                    "Held bill $label ko $modeText ke roop mein finalize karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Finalize Held Bill",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Finalize"
                )
            }

            is VoiceAction.PrintBill -> {
                val label = action.resolvedLabel.ifBlank { action.billRef }
                val summary = listOf(
                    "Invoice: $label",
                    "Opens thermal receipt preview & print sheet."
                )
                val spoken = if (isEnglish) {
                    "Open print preview for $label? Say Yes or No."
                } else {
                    "Bill $label print karne ke liye kholoon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Print Invoice",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Open Print"
                )
            }

            is VoiceAction.RecordKhataPayment -> {
                val name = action.resolvedCustomerName.ifBlank { action.customerName }
                val amtStr = formatCurrency(action.amount, currency)
                val summary = buildList {
                    add("Customer: $name")
                    add("Payment Received: $amtStr")
                    add("Mode: ${action.paymentMode.label}")
                    if (action.note.isNotBlank()) add("Note: ${action.note}")
                }
                val spoken = if (isEnglish) {
                    "Record $amtStr ${action.paymentMode.label} payment from $name? Say Yes or No."
                } else {
                    "$name ka $amtStr ${action.paymentMode.label} payment jama karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Khata Payment",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Save Payment"
                )
            }

            is VoiceAction.RecordKhataCredit -> {
                val name = action.resolvedCustomerName.ifBlank { action.customerName }
                val amtStr = formatCurrency(action.amount, currency)
                val summary = buildList {
                    add("Customer: $name")
                    add("Credit Given: $amtStr")
                    if (action.note.isNotBlank()) add("Note: ${action.note}")
                }
                val spoken = if (isEnglish) {
                    "Add $amtStr credit to $name's Khata? Say Yes or No."
                } else {
                    "$name ke khate mein $amtStr udhaar likhoon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Khata Credit",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Save Credit"
                )
            }

            is VoiceAction.SettleKhataAccount -> {
                val name = action.resolvedCustomerName.ifBlank { action.customerName }
                val balStr = formatCurrency(action.resolvedBalance, currency)
                val summary = listOf(
                    "Customer: $name",
                    "Settle Full Balance: $balStr",
                    "Mode: ${action.paymentMode.label}"
                )
                val spoken = if (isEnglish) {
                    "Settle full $balStr balance for $name via ${action.paymentMode.label}? Say Yes or No."
                } else {
                    "$name ka poora $balStr hisaab ${action.paymentMode.label} se settle karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Settle Khata",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Settle"
                )
            }

            is VoiceAction.SendWhatsAppReminder -> {
                val name = action.resolvedCustomerName.ifBlank { action.customerName }
                val balStr = formatCurrency(action.resolvedBalance, currency)
                val summary = buildList {
                    add("Customer: $name")
                    if (action.resolvedBalance > 0.0) add("Due Balance: $balStr")
                    if (action.customNote.isNotBlank()) add("Note: ${action.customNote}")
                    add("Opens WhatsApp reminder preview.")
                }
                val spoken = if (isEnglish) {
                    "Open WhatsApp payment reminder for $name? Say Yes or No."
                } else {
                    "$name ko WhatsApp reminder bhejne ke liye kholoon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "WhatsApp Reminder",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Open Reminder"
                )
            }

            is VoiceAction.DeleteKhataAccount -> {
                val name = action.resolvedCustomerName.ifBlank { action.customerName }
                val summary = buildList {
                    add("Customer: $name")
                    if (action.resolvedBalance > 0.0) add("Pending balance: ${formatCurrency(action.resolvedBalance, currency)}")
                    add("Deletes this Khata ledger permanently.")
                }
                val spoken = if (isEnglish) {
                    "Delete Khata account for $name permanently? Say Yes or No."
                } else {
                    "$name ka khata delete kar doon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Delete Khata",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    isDestructive = true,
                    confirmLabel = "Delete"
                )
            }

            is VoiceAction.AddInventoryItem -> {
                val summary = buildList {
                    add("Item: ${action.name}")
                    add("Sell Price: ${formatCurrency(action.unitPrice, currency)} / ${action.unit}")
                    if (action.costPrice > 0.0) add("Cost Price: ${formatCurrency(action.costPrice, currency)}")
                    add("Opening Stock: ${action.quantity} ${action.unit}")
                    add("Category: ${action.category}")
                }
                val spoken = if (isEnglish) {
                    "Add new item ${action.name} at ${formatCurrency(action.unitPrice, currency)} with ${action.quantity} ${action.unit}? Say Yes or No."
                } else {
                    "Naya item ${action.name}, ${action.quantity} ${action.unit}, price ${formatCurrency(action.unitPrice, currency)} add karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Add Inventory Item",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Add Item"
                )
            }

            is VoiceAction.AdjustInventoryStock -> {
                val name = action.resolvedItemName.ifBlank { action.itemName }
                val newQty = when {
                    action.targetQuantity != null -> action.targetQuantity.coerceAtLeast(0L)
                    action.delta != null -> (action.currentQuantity + action.delta).coerceAtLeast(0L)
                    else -> action.currentQuantity
                }
                val diff = newQty - action.currentQuantity
                val diffLabel = when {
                    diff > 0 -> "+$diff ${action.unit}"
                    diff < 0 -> "-${abs(diff)} ${action.unit}"
                    else -> "No change"
                }
                val summary = listOf(
                    "Item: $name",
                    "Current Stock: ${action.currentQuantity} ${action.unit}",
                    "Change: $diffLabel",
                    "New Stock: $newQty ${action.unit}"
                )
                val spoken = if (isEnglish) {
                    "Update $name stock from ${action.currentQuantity} to $newQty ${action.unit}? Say Yes or No."
                } else {
                    "$name ka stock ${action.currentQuantity} se $newQty ${action.unit} kar doon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Update Stock",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Update Stock"
                )
            }

            is VoiceAction.DeleteInventoryItem -> {
                val name = action.resolvedItemName.ifBlank { action.itemName }
                val summary = listOf(
                    "Item: $name",
                    "Removes this item from your inventory."
                )
                val spoken = if (isEnglish) {
                    "Delete inventory item $name? Say Yes or No."
                } else {
                    "Item $name inventory se delete kar doon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Delete Item",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    isDestructive = true,
                    confirmLabel = "Delete"
                )
            }

            is VoiceAction.CreatePurchase -> {
                val lines = action.items.map { line ->
                    val inv = line.itemId.takeIf { it.isNotBlank() }?.let { invById[it] }
                    line.toPurchaseLineItem(inv?.costPrice ?: 0.0)
                }
                val total = lines.sumOf { it.lineTotal }
                val statusLabel = when (action.paymentStatus) {
                    PurchasePaymentStatus.PAID -> "Paid (${action.paymentMode.label})"
                    PurchasePaymentStatus.PARTIAL -> "Partial (${formatCurrency(action.amountPaidNow, currency)} via ${action.paymentMode.label})"
                    PurchasePaymentStatus.UNPAID -> "Unpaid"
                }
                val summary = buildList {
                    add("Supplier: ${action.supplierName}")
                    lines.take(4).forEach { add("${it.quantity}× ${it.name} — ${formatCurrency(it.lineTotal, currency)}") }
                    if (lines.size > 4) add("+${lines.size - 4} more items")
                    add("Status: $statusLabel")
                    add("Total: ${formatCurrency(total, currency)}")
                }
                val spoken = if (isEnglish) {
                    "Save purchase from ${action.supplierName} for ${formatCurrency(total, currency)}? Say Yes or No."
                } else {
                    "${action.supplierName} se ${formatCurrency(total, currency)} ki kharid save karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Record Purchase",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Save Purchase"
                )
            }

            is VoiceAction.RecordPurchasePayment -> {
                val label = action.resolvedLabel.ifBlank { action.purchaseRef }
                val amtStr = formatCurrency(action.amount, currency)
                val summary = listOf(
                    "Purchase: $label",
                    "Payment: $amtStr",
                    "Mode: ${action.paymentMode.label}"
                )
                val spoken = if (isEnglish) {
                    "Record $amtStr supplier payment for $label? Say Yes or No."
                } else {
                    "$label ke liye $amtStr ${action.paymentMode.label} payment save karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Supplier Payment",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Pay Supplier"
                )
            }

            is VoiceAction.CreatePurchaseReturn -> {
                val lines = action.items.map { line ->
                    val inv = line.itemId.takeIf { it.isNotBlank() }?.let { invById[it] }
                    line.toPurchaseLineItem(inv?.costPrice ?: 0.0)
                }
                val total = lines.sumOf { it.lineTotal }
                val summary = buildList {
                    add("Supplier: ${action.supplierName}")
                    add("Reason: ${action.reason.label}")
                    lines.take(4).forEach { add("${it.quantity}× ${it.name} — ${formatCurrency(it.lineTotal, currency)}") }
                    add("Debit Note Total: ${formatCurrency(total, currency)}")
                }
                val spoken = if (isEnglish) {
                    "Create debit note for ${action.supplierName}, total ${formatCurrency(total, currency)}? Say Yes or No."
                } else {
                    "${action.supplierName} ke liye ${formatCurrency(total, currency)} ka debit note banaoon? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Create Debit Note",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Create Note"
                )
            }

            is VoiceAction.UpdatePurchaseReturnStatus -> {
                val label = action.resolvedLabel.ifBlank { action.returnRef }
                val summary = listOf(
                    "Debit Note: $label",
                    "New Status: ${action.newStatus.label}",
                    "Mode: ${action.paymentMode.label}"
                )
                val spoken = if (isEnglish) {
                    "Mark debit note $label as ${action.newStatus.label}? Say Yes or No."
                } else {
                    "Debit note $label ko ${action.newStatus.label} mark karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Update Debit Note",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Update"
                )
            }

            is VoiceAction.LogItemDemand -> {
                val summary = buildList {
                    add("Item: ${action.itemName}")
                    add("Qty: ${action.requestedQty}")
                    if (action.customerName.isNotBlank()) add("Customer: ${action.customerName}")
                    if (action.customerPhone.isNotBlank()) add("Phone: ${action.customerPhone}")
                    add("Priority: ${action.priority.label}")
                    if (action.notes.isNotBlank()) add("Note: ${action.notes}")
                }
                val custPart = if (action.customerName.isNotBlank()) " for ${action.customerName}" else ""
                val custPartHi = if (action.customerName.isNotBlank()) " (${action.customerName} ke liye)" else ""
                val spoken = if (isEnglish) {
                    "Log demand for ${action.requestedQty} ${action.itemName}$custPart? Say Yes or No."
                } else {
                    "${action.requestedQty} ${action.itemName} ki demand$custPartHi save karun? Haan ya Nahi bolein."
                }
                PendingVoiceConfirmation(
                    action = action,
                    title = "Log Item Demand",
                    summaryLines = summary,
                    spokenPrompt = spoken,
                    confirmLabel = "Save Request"
                )
            }

            else -> null
        }
    }
}

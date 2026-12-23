package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.DemandForecastRecommendation
import com.example.ai.DemandForecastState
import com.example.data.DemandPriority
import com.example.data.DemandStatus
import com.example.data.InventoryItem
import com.example.data.ItemDemandRequest
import com.example.data.KhataAccount
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogDemandSheet(
    existingRequest: ItemDemandRequest?,
    inventory: List<InventoryItem>,
    khataAccounts: List<KhataAccount>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        existingId: String?,
        itemId: String,
        itemName: String,
        requestedQty: Long,
        customerName: String,
        customerPhone: String,
        priority: DemandPriority,
        status: DemandStatus,
        notes: String
    ) -> Unit,
    onRequestDelete: ((ItemDemandRequest) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedItemId by remember(existingRequest?.id) { mutableStateOf(existingRequest?.itemId.orEmpty()) }
    var itemName by remember(existingRequest?.id) { mutableStateOf(existingRequest?.itemName.orEmpty()) }
    var qtyText by remember(existingRequest?.id) {
        mutableStateOf((existingRequest?.requestedQty ?: 1L).coerceAtLeast(1L).toString())
    }
    var customerName by remember(existingRequest?.id) { mutableStateOf(existingRequest?.customerName.orEmpty()) }
    var customerPhone by remember(existingRequest?.id) { mutableStateOf(existingRequest?.customerPhone.orEmpty()) }
    var priority by remember(existingRequest?.id) {
        mutableStateOf(existingRequest?.demandPriority ?: DemandPriority.NORMAL)
    }
    var status by remember(existingRequest?.id) {
        mutableStateOf(existingRequest?.demandStatus ?: DemandStatus.WAITING)
    }
    var notes by remember(existingRequest?.id) { mutableStateOf(existingRequest?.notes.orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val matchingInventory = remember(itemName, inventory, selectedItemId) {
        val q = itemName.trim().lowercase()
        if (q.isEmpty()) inventory.take(6)
        else inventory.filter {
            it.id == selectedItemId || it.name.lowercase().contains(q) || it.sku.lowercase().contains(q)
        }.take(6)
    }

    val matchingCustomers = remember(customerName, khataAccounts) {
        val q = customerName.trim().lowercase()
        if (q.isEmpty()) khataAccounts.take(5)
        else khataAccounts.filter {
            it.customerName.lowercase().contains(q) || it.customerPhone.contains(q)
        }.take(5)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existingRequest == null) {
                        stringResource(R.string.demand_log_title)
                    } else {
                        stringResource(R.string.demand_edit_title)
                    },
                    style = MaterialTheme.typography.headlineSmall
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (existingRequest != null && onRequestDelete != null) {
                        IconButton(
                            onClick = { onRequestDelete(existingRequest) },
                            modifier = Modifier.testTag("demand_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_demand),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = itemName,
                onValueChange = {
                    itemName = it.take(120)
                    // Clear linked item ID if user types a different name
                    val matched = inventory.firstOrNull { inv -> inv.name.equals(it.trim(), ignoreCase = true) }
                    selectedItemId = matched?.id.orEmpty()
                    errorText = null
                },
                label = { Text(stringResource(R.string.demand_item_label)) },
                placeholder = { Text(stringResource(R.string.demand_item_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("demand_item_input")
            )

            if (matchingInventory.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    matchingInventory.forEach { inv ->
                        FilterChip(
                            selected = selectedItemId == inv.id,
                            onClick = {
                                selectedItemId = inv.id
                                itemName = inv.name
                                errorText = null
                            },
                            label = {
                                Text(
                                    text = "${inv.name} (${inv.quantity})",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = {
                        qtyText = it.filter(Char::isDigit).take(6)
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.demand_qty_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("demand_qty_input")
                )
                Column(
                    modifier = Modifier.weight(1.4f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.demand_priority_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DemandPriority.entries.forEach { p ->
                            FilterChip(
                                selected = priority == p,
                                onClick = { priority = p },
                                label = { Text(p.label) },
                                modifier = Modifier.testTag("demand_priority_${p.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (existingRequest != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.demand_status_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DemandStatus.entries.forEach { st ->
                            FilterChip(
                                selected = status == st,
                                onClick = { status = st },
                                label = { Text(st.label) },
                                modifier = Modifier.testTag("demand_status_${st.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = customerName,
                onValueChange = { customerName = it.take(100) },
                label = { Text(stringResource(R.string.demand_customer_label)) },
                placeholder = { Text(stringResource(R.string.demand_customer_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("demand_customer_input")
            )

            if (matchingCustomers.isNotEmpty() && customerName.isBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    matchingCustomers.forEach { acct ->
                        FilterChip(
                            selected = customerName.equals(acct.customerName, ignoreCase = true),
                            onClick = {
                                customerName = acct.customerName
                                if (acct.customerPhone.isNotBlank()) {
                                    customerPhone = acct.customerPhone
                                }
                            },
                            label = { Text(acct.customerName, maxLines = 1) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = customerPhone,
                onValueChange = { customerPhone = it.take(24) },
                label = { Text(stringResource(R.string.demand_phone_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("demand_phone_input")
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(280) },
                label = { Text(stringResource(R.string.demand_notes_label)) },
                maxLines = 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("demand_notes_input")
            )

            if (errorText != null) {
                Text(
                    text = errorText.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        val cleanName = itemName.trim()
                        val qty = qtyText.toLongOrNull() ?: 0L
                        when {
                            cleanName.isEmpty() -> errorText = "Enter or select an item name."
                            qty < 1L -> errorText = "Quantity must be at least 1."
                            else -> onSave(
                                existingRequest?.id,
                                selectedItemId,
                                cleanName,
                                qty,
                                customerName.trim(),
                                customerPhone.trim(),
                                priority,
                                status,
                                notes.trim()
                            )
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("demand_save_button")
                ) {
                    Text(
                        if (existingRequest == null) stringResource(R.string.demand_save_cta)
                        else stringResource(R.string.save_changes)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemandAiForecastSheet(
    state: DemandForecastState,
    currencySymbol: String,
    windowDays: Int,
    onRetry: () -> Unit,
    onDraftPoFromRecommendation: (DemandForecastRecommendation) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.demand_ai_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Based on last $windowDays days + waiting demand",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close)
                    )
                }
            }

            when (state) {
                is DemandForecastState.Idle,
                is DemandForecastState.Loading -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = stringResource(R.string.demand_ai_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                is DemandForecastState.Error -> {
                    ErrorBanner(message = state.message)
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("demand_ai_retry_button")
                    ) {
                        Text(stringResource(R.string.demand_ai_retry))
                    }
                }
                is DemandForecastState.Success -> {
                    val report = state.report
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = report.headline,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            if (report.summary.isNotBlank()) {
                                Text(
                                    text = report.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            if (report.estimatedTotalRestockCost > 0.0) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Est. restock budget: ${formatCurrency(report.estimatedTotalRestockCost, currencySymbol)}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    if (report.recommendations.isNotEmpty()) {
                        Text(
                            text = "Priority reorders",
                            style = MaterialTheme.typography.titleSmall
                        )
                        report.recommendations.forEach { rec ->
                            val (bg, fg) = when (rec.urgency) {
                                "URGENT" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                                "HIGH" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                                else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = rec.itemName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        StatusBadge(text = rec.urgency, containerColor = bg, contentColor = fg)
                                    }
                                    if (rec.rationale.isNotBlank()) {
                                        Text(
                                            text = rec.rationale,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Order ${rec.recommendedOrderQty}" +
                                                if (rec.estimatedCost > 0.0) " • ${formatCurrency(rec.estimatedCost, currencySymbol)}" else "",
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontFamily = MonoFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                        FilledTonalButton(
                                            onClick = { onDraftPoFromRecommendation(rec) },
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Text(stringResource(R.string.demand_draft_po_cta))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (report.slowMoverTip.isNotBlank() || report.customerFollowUpTip.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (report.slowMoverTip.isNotBlank()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(
                                            imageVector = Icons.Rounded.TipsAndUpdates,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = report.slowMoverTip,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                if (report.customerFollowUpTip.isNotBlank()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(
                                            imageVector = Icons.Rounded.Inventory2,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = report.customerFollowUpTip,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onRetry,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.demand_ai_refresh))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerRestockNotifySheet(
    request: ItemDemandRequest,
    storeName: String,
    unitLabel: String,
    onMarkStatus: (DemandStatus) -> Unit,
    onNotice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var message by remember(request.id) {
        mutableStateOf(
            buildCustomerRestockWhatsAppMessage(
                storeName = storeName,
                customerName = request.customerName,
                itemName = request.itemName,
                requestedQty = request.requestedQty,
                unitLabel = unitLabel
            )
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.demand_notify_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                    val subtitle = buildString {
                        append(request.customerName.ifBlank { "Customer" })
                        if (request.customerPhone.isNotBlank()) append(" • ${request.customerPhone}")
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close)
                    )
                }
            }

            if (request.customerPhone.isBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.whatsapp_no_phone_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                label = { Text("WhatsApp message") },
                minLines = 4,
                maxLines = 7,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("demand_notify_message_input")
            )

            Button(
                onClick = {
                    launchWhatsAppReminder(
                        context = context,
                        rawPhone = request.customerPhone,
                        subject = "${request.itemName} is back in stock",
                        message = message,
                        onNotice = onNotice
                    )
                    if (request.demandStatus != DemandStatus.FULFILLED) {
                        onMarkStatus(DemandStatus.NOTIFIED)
                    }
                    onDismiss()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("demand_send_whatsapp_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Chat,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.whatsapp_send_button))
            }

            OutlinedButton(
                onClick = {
                    sharePlainReminder(
                        context = context,
                        subject = "${request.itemName} is back in stock",
                        message = message,
                        onError = onNotice
                    )
                    if (request.demandStatus != DemandStatus.FULFILLED) {
                        onMarkStatus(DemandStatus.NOTIFIED)
                    }
                    onDismiss()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.day_book_share_elsewhere))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TextButton(
                    onClick = {
                        onMarkStatus(DemandStatus.NOTIFIED)
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.demand_mark_notified))
                }
                FilledTonalButton(
                    onClick = {
                        onMarkStatus(DemandStatus.FULFILLED)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.demand_mark_fulfilled))
                }
            }
        }
    }
}

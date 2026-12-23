package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AiAssistantViewModel
import com.example.ai.configureAppCheck
import com.example.auth.AuthScreen
import com.example.auth.signOut
import com.example.data.LedgerRepository
import com.example.data.UiState
import com.example.ui.AppDestination
import com.example.ui.LedgerViewModel
import com.example.ui.PendingBillDraft
import com.example.ui.scanner.BarcodeScannerDialog
import com.example.ui.scanner.ScannerMode
import com.example.ui.screens.AiAssistantSheet
import com.example.ui.screens.BillingScreen
import com.example.ui.screens.CalculatorScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.SettingsBottomSheet
import com.example.data.VoiceShortcut
import com.example.ui.screens.VoiceBillingSheet
import com.example.ui.screens.VoiceShortcutEditorSheet
import com.example.ui.screens.VoiceShortcutLaunch
import com.example.ui.screens.VoiceShortcutManageSheet
import com.example.ui.theme.LedgerlyTheme
import com.example.voice.VoiceAction
import com.example.voice.VoiceCommandViewModel
import com.example.voice.VoiceCopilotOverlay
import com.example.voice.VoiceDataSnapshot
import com.example.voice.VoiceHostBridge
import com.example.voice.VoiceScreenContext
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before setContent, ViewModels, or Firebase ops
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            LedgerlyTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            LedgerlyMainShell(
                currentUserId = user.uid,
                userDisplayName = user.displayName,
                userEmail = user.email
            )
        }
    }
}

private data class NavItem(
    val destination: AppDestination,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val ledgerlyNavItems = listOf(
    NavItem(
        destination = AppDestination.OVERVIEW,
        labelRes = R.string.nav_overview,
        selectedIcon = Icons.Rounded.Dashboard,
        unselectedIcon = Icons.Outlined.Dashboard,
        testTag = "nav_overview"
    ),
    NavItem(
        destination = AppDestination.INVENTORY,
        labelRes = R.string.nav_inventory,
        selectedIcon = Icons.Rounded.Inventory2,
        unselectedIcon = Icons.Outlined.Inventory2,
        testTag = "nav_inventory"
    ),
    NavItem(
        destination = AppDestination.BILLING,
        labelRes = R.string.nav_billing,
        selectedIcon = Icons.Rounded.ReceiptLong,
        unselectedIcon = Icons.Outlined.ReceiptLong,
        testTag = "nav_billing"
    ),
    NavItem(
        destination = AppDestination.CALCULATOR,
        labelRes = R.string.nav_calculator,
        selectedIcon = Icons.Rounded.Calculate,
        unselectedIcon = Icons.Outlined.Calculate,
        testTag = "nav_calculator"
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LedgerlyMainShell(
    currentUserId: String,
    userDisplayName: String?,
    userEmail: String?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: LedgerViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                LedgerViewModel(LedgerRepository(db), currentUserId)
            }
        }
    )

    val aiViewModel: AiAssistantViewModel = viewModel(
        key = "ai_$currentUserId",
        factory = viewModelFactory {
            initializer { AiAssistantViewModel() }
        }
    )

    val selectedDestination by viewModel.selectedDestination.collectAsStateWithLifecycle()
    val inventoryState by viewModel.inventoryState.collectAsStateWithLifecycle()
    val billsState by viewModel.billsState.collectAsStateWithLifecycle()
    val khataAccountsState by viewModel.khataAccountsState.collectAsStateWithLifecycle()
    val purchasesState by viewModel.purchasesState.collectAsStateWithLifecycle()
    val purchaseReturnsState by viewModel.purchaseReturnsState.collectAsStateWithLifecycle()
    val purchaseOrdersState by viewModel.purchaseOrdersState.collectAsStateWithLifecycle()
    val itemDemandsState by viewModel.itemDemandsState.collectAsStateWithLifecycle()
    val cashEntriesState by viewModel.cashEntriesState.collectAsStateWithLifecycle()
    val dayBookKhataEntries by viewModel.dayBookKhataEntries.collectAsStateWithLifecycle()
    val isDayBookKhataLoading by viewModel.isDayBookKhataLoading.collectAsStateWithLifecycle()
    val voiceShortcutsState by viewModel.voiceShortcutsState.collectAsStateWithLifecycle()
    val customVoiceShortcuts = (voiceShortcutsState as? UiState.Success)?.data ?: emptyList()
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val calcState by viewModel.calcState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val restockingItemIds by viewModel.restockingItemIds.collectAsStateWithLifecycle()
    val showNewBillSheet by viewModel.showNewBillSheet.collectAsStateWithLifecycle()
    val showNewItemSheet by viewModel.showNewItemSheet.collectAsStateWithLifecycle()
    val prefilledBillDraft by viewModel.prefilledBillDraft.collectAsStateWithLifecycle()
    val prefilledItemPrice by viewModel.prefilledItemPrice.collectAsStateWithLifecycle()
    val prefilledItemSku by viewModel.prefilledItemSku.collectAsStateWithLifecycle()
    val itemToEditFromOutside by viewModel.itemToEditFromOutside.collectAsStateWithLifecycle()
    val openAutoPoTrigger by viewModel.openAutoPoTrigger.collectAsStateWithLifecycle()
    val billingTabTarget by viewModel.billingTabTarget.collectAsStateWithLifecycle()
    val inventoryTabTarget by viewModel.inventoryTabTarget.collectAsStateWithLifecycle()
    val heldBillToResume by viewModel.heldBillToResume.collectAsStateWithLifecycle()

    val aiMessages by aiViewModel.messages.collectAsStateWithLifecycle()
    val aiChatState by aiViewModel.chatState.collectAsStateWithLifecycle()
    val aiHealthState by aiViewModel.healthState.collectAsStateWithLifecycle()
    val voiceParseState by aiViewModel.voiceParseState.collectAsStateWithLifecycle()
    val demandForecastState by aiViewModel.demandForecastState.collectAsStateWithLifecycle()

    val voiceViewModel: VoiceCommandViewModel = viewModel(
        key = "voice_$currentUserId",
        factory = viewModelFactory {
            initializer { VoiceCommandViewModel(context.applicationContext) }
        }
    )
    val voiceUiState by voiceViewModel.uiState.collectAsStateWithLifecycle()
    val voiceDockOpen by voiceViewModel.isDockOpen.collectAsStateWithLifecycle()
    val voiceHandsFree by voiceViewModel.handsFreeEnabled.collectAsStateWithLifecycle()
    val voiceHandsFreePaused by voiceViewModel.handsFreePausedByLifecycle.collectAsStateWithLifecycle()
    val voiceTtsEnabled by voiceViewModel.ttsEnabled.collectAsStateWithLifecycle()
    val voiceLocale by voiceViewModel.localeOption.collectAsStateWithLifecycle()
    val voiceLastTranscript by voiceViewModel.lastTranscript.collectAsStateWithLifecycle()
    val voiceLastCaption by voiceViewModel.lastCaption.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    LaunchedEffect(hasMicPermission) {
        voiceViewModel.setMicPermissionGranted(hasMicPermission)
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        voiceViewModel.setMicPermissionGranted(granted)
        if (granted) voiceViewModel.startListening()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, voiceViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> voiceViewModel.onHostPaused()
                Lifecycle.Event.ON_RESUME -> {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    hasMicPermission = granted
                    voiceViewModel.setMicPermissionGranted(granted)
                    voiceViewModel.onHostResumed()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showPrinterSetup by remember { mutableStateOf(false) }
    var showDayBook by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showVoiceBillSheet by remember { mutableStateOf(false) }
    var activeVoiceLaunch by remember { mutableStateOf<VoiceShortcutLaunch?>(null) }
    var showShortcutEditor by remember { mutableStateOf(false) }
    var editingVoiceShortcut by remember { mutableStateOf<VoiceShortcut?>(null) }
    var showShortcutManage by remember { mutableStateOf(false) }
    var activeScannerMode by remember { mutableStateOf<ScannerMode?>(null) }
    var voicePrintBill by remember { mutableStateOf<com.example.data.Bill?>(null) }
    var voiceReminderAccount by remember { mutableStateOf<com.example.data.KhataAccount?>(null) }
    var openLogDemandTrigger by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val voiceBridge = remember(
        viewModel,
        settings,
        inventoryState,
        billsState,
        khataAccountsState,
        purchasesState,
        purchaseReturnsState,
        selectedDestination,
        showDayBook,
        showPrinterSetup,
        showSettingsSheet
    ) {
        object : VoiceHostBridge {
            override fun getSnapshot(): VoiceDataSnapshot {
                val overlay = when {
                    showDayBook -> "Day Book"
                    showPrinterSetup -> "Printer Setup"
                    showSettingsSheet -> "Settings"
                    else -> ""
                }
                return VoiceDataSnapshot(
                    settings = settings,
                    inventory = (inventoryState as? UiState.Success)?.data ?: emptyList(),
                    bills = (billsState as? UiState.Success)?.data ?: emptyList(),
                    khataAccounts = (khataAccountsState as? UiState.Success)?.data ?: emptyList(),
                    purchases = (purchasesState as? UiState.Success)?.data ?: emptyList(),
                    purchaseReturns = (purchaseReturnsState as? UiState.Success)?.data ?: emptyList(),
                    screenContext = VoiceScreenContext(selectedDestination, overlay)
                )
            }

            override fun navigateTo(destination: AppDestination) {
                showDayBook = false
                showPrinterSetup = false
                showSettingsSheet = false
                viewModel.navigateTo(destination)
            }

            override fun openBillingTab(tab: com.example.ui.BillingTabTarget) {
                showDayBook = false
                showPrinterSetup = false
                showSettingsSheet = false
                viewModel.requestBillingTab(tab)
            }

            override fun openInventoryTab(tab: com.example.ui.InventoryTabTarget) {
                showDayBook = false
                showPrinterSetup = false
                showSettingsSheet = false
                viewModel.requestInventoryTab(tab)
            }

            override fun openDayBook() {
                showPrinterSetup = false
                showSettingsSheet = false
                showDayBook = true
            }

            override fun openPrinterSetup() {
                showDayBook = false
                showSettingsSheet = false
                showPrinterSetup = true
            }

            override fun openSettings() {
                showDayBook = false
                showPrinterSetup = false
                showSettingsSheet = true
            }

            override fun openAutoPoGenerator() {
                showDayBook = false
                showPrinterSetup = false
                showSettingsSheet = false
                viewModel.openAutoPoGenerator()
            }

            override fun openItemDemand() {
                showDayBook = false
                showPrinterSetup = false
                showSettingsSheet = false
                viewModel.requestInventoryTab(com.example.ui.InventoryTabTarget.DEMAND)
            }

            override fun goBack() {
                when {
                    showDayBook -> showDayBook = false
                    showPrinterSetup -> showPrinterSetup = false
                    showSettingsSheet -> showSettingsSheet = false
                    showAiSheet -> showAiSheet = false
                    selectedDestination != AppDestination.OVERVIEW -> viewModel.navigateTo(AppDestination.OVERVIEW)
                }
            }

            override fun resumeHeldBill(bill: com.example.data.Bill) {
                showDayBook = false
                showPrinterSetup = false
                showSettingsSheet = false
                viewModel.requestResumeHeldBill(bill)
            }

            override fun openPrintSheet(bill: com.example.data.Bill) {
                voicePrintBill = bill
            }

            override fun openWhatsAppReminder(account: com.example.data.KhataAccount) {
                voiceReminderAccount = account
            }

            override fun createBill(
                action: VoiceAction.CreateBill,
                settings: com.example.data.BusinessSettings,
                inventory: List<com.example.data.InventoryItem>
            ) {
                val invById = inventory.associateBy { it.id }
                val lines = action.items.map { item ->
                    val inv = item.itemId.takeIf { it.isNotBlank() }?.let { invById[it] }
                    item.toBillLineItem(inv?.unitPrice ?: 0.0)
                }
                val khataList = (khataAccountsState as? UiState.Success)?.data ?: emptyList()
                val khataAcct = if (action.recordToKhata) {
                    khataList.firstOrNull {
                        com.example.voice.LocalVoiceParser.normalize(it.customerName) ==
                            com.example.voice.LocalVoiceParser.normalize(action.customerName)
                    }
                } else null
                viewModel.createBill(
                    customerName = action.customerName.ifBlank { "Walk-in Customer" },
                    customerPhone = action.customerPhone,
                    status = action.status,
                    items = lines,
                    discountPercent = action.discountPercent,
                    taxPercent = settings.defaultTaxRate,
                    notes = action.notes,
                    recordToKhata = action.recordToKhata,
                    amountPaidNow = 0.0,
                    khataAccountSnapshot = khataAcct,
                    paymentMode = action.paymentMode
                ) {
                    viewModel.navigateTo(AppDestination.BILLING)
                }
            }

            override fun markBillPaid(billId: String, mode: com.example.data.PaymentMode) {
                viewModel.markBillPaid(billId, mode)
            }

            override fun deleteBill(billId: String) {
                viewModel.deleteBill(billId) {}
            }

            override fun holdBill(
                action: VoiceAction.HoldBill,
                settings: com.example.data.BusinessSettings,
                inventory: List<com.example.data.InventoryItem>
            ) {
                val invById = inventory.associateBy { it.id }
                val lines = action.items.map { item ->
                    val inv = item.itemId.takeIf { it.isNotBlank() }?.let { invById[it] }
                    item.toBillLineItem(inv?.unitPrice ?: 0.0)
                }
                viewModel.holdBill(
                    existingBillId = null,
                    existingInvoiceNumber = null,
                    holdTag = action.holdTag,
                    customerName = action.customerName,
                    customerPhone = action.customerPhone,
                    items = lines,
                    discountPercent = action.discountPercent,
                    taxPercent = settings.defaultTaxRate,
                    notes = action.notes
                ) { _, _ ->
                    viewModel.requestBillingTab(com.example.ui.BillingTabTarget.HELD)
                }
            }

            override fun finalizeHeldBill(
                bill: com.example.data.Bill,
                status: com.example.data.BillStatus,
                mode: com.example.data.PaymentMode,
                recordToKhata: Boolean,
                khataAccount: com.example.data.KhataAccount?
            ) {
                viewModel.finalizeHeldBill(
                    billId = bill.id,
                    invoiceNumber = bill.invoiceNumber,
                    customerName = bill.customerName,
                    customerPhone = bill.customerPhone,
                    targetStatus = status,
                    items = bill.items,
                    discountPercent = bill.discountPercent,
                    taxPercent = bill.taxPercent,
                    notes = bill.notes,
                    recordToKhata = recordToKhata,
                    amountPaidNow = if (recordToKhata) 0.0 else bill.total,
                    khataAccountSnapshot = khataAccount,
                    paymentMode = mode,
                    onSuccess = {}
                )
            }

            override fun recordKhataPayment(
                account: com.example.data.KhataAccount,
                amount: Double,
                mode: com.example.data.PaymentMode,
                note: String
            ) {
                viewModel.recordKhataPayment(account, amount, false, note, mode) {}
            }

            override fun recordKhataCredit(
                account: com.example.data.KhataAccount?,
                customerName: String,
                amount: Double,
                note: String
            ) {
                if (account != null) {
                    viewModel.recordStandaloneKhataCredit(account, amount, note) {}
                } else {
                    viewModel.saveKhataCustomer(null, customerName, "", note) {
                        viewModel.requestBillingTab(com.example.ui.BillingTabTarget.KHATA)
                    }
                }
            }

            override fun settleKhataAccount(
                account: com.example.data.KhataAccount,
                mode: com.example.data.PaymentMode
            ) {
                viewModel.recordKhataPayment(account, account.currentBalance, true, "Voice settlement", mode) {}
            }

            override fun deleteKhataAccount(account: com.example.data.KhataAccount) {
                viewModel.deleteKhataAccount(account.id, account.customerName) {}
            }

            override fun addInventoryItem(action: VoiceAction.AddInventoryItem) {
                viewModel.saveInventoryItem(
                    existingId = null,
                    name = action.name,
                    sku = "",
                    category = action.category,
                    unitPrice = action.unitPrice,
                    costPrice = action.costPrice,
                    quantity = action.quantity,
                    lowStockThreshold = action.lowStockThreshold,
                    unit = action.unit
                ) {}
            }

            override fun adjustInventoryStock(
                item: com.example.data.InventoryItem,
                delta: Long?,
                targetQuantity: Long?
            ) {
                val computedDelta = when {
                    targetQuantity != null -> targetQuantity.coerceAtLeast(0L) - item.quantity
                    delta != null -> delta
                    else -> 0L
                }
                if (computedDelta != 0L) {
                    viewModel.adjustStock(item, computedDelta)
                }
            }

            override fun deleteInventoryItem(item: com.example.data.InventoryItem) {
                viewModel.deleteInventoryItem(item.id) {}
            }

            override fun createPurchase(
                action: VoiceAction.CreatePurchase,
                inventory: List<com.example.data.InventoryItem>
            ) {
                val invById = inventory.associateBy { it.id }
                val lines = action.items.map { item ->
                    val inv = item.itemId.takeIf { it.isNotBlank() }?.let { invById[it] }
                    item.toPurchaseLineItem(inv?.costPrice ?: 0.0)
                }
                viewModel.createPurchase(
                    supplierName = action.supplierName,
                    supplierPhone = action.supplierPhone,
                    invoiceNumber = "",
                    paymentStatus = action.paymentStatus,
                    amountPaidNow = action.amountPaidNow,
                    items = lines,
                    taxPercent = 0.0,
                    notes = action.notes,
                    paymentMode = action.paymentMode
                ) {
                    viewModel.requestInventoryTab(com.example.ui.InventoryTabTarget.PURCHASES)
                }
            }

            override fun recordPurchasePayment(
                purchase: com.example.data.Purchase,
                amount: Double,
                mode: com.example.data.PaymentMode
            ) {
                viewModel.recordPurchasePayment(purchase, amount, mode) {}
            }

            override fun createPurchaseReturn(
                action: VoiceAction.CreatePurchaseReturn,
                inventory: List<com.example.data.InventoryItem>
            ) {
                val invById = inventory.associateBy { it.id }
                val lines = action.items.map { item ->
                    val inv = item.itemId.takeIf { it.isNotBlank() }?.let { invById[it] }
                    item.toPurchaseLineItem(inv?.costPrice ?: 0.0)
                }
                viewModel.createPurchaseReturn(
                    returnNumber = "",
                    linkedPurchaseId = "",
                    linkedInvoiceNumber = "",
                    supplierName = action.supplierName,
                    supplierPhone = "",
                    reason = action.reason,
                    settlementStatus = com.example.data.ReturnSettlementStatus.PENDING_CREDIT,
                    items = lines,
                    taxPercent = 0.0,
                    notes = action.notes
                ) {
                    viewModel.requestInventoryTab(com.example.ui.InventoryTabTarget.RETURNS)
                }
            }

            override fun updatePurchaseReturnStatus(
                purchaseReturn: com.example.data.PurchaseReturn,
                status: com.example.data.ReturnSettlementStatus,
                mode: com.example.data.PaymentMode
            ) {
                viewModel.updatePurchaseReturnStatus(purchaseReturn.id, status, mode) {}
            }

            override fun logItemDemand(action: VoiceAction.LogItemDemand) {
                val invList = (inventoryState as? UiState.Success)?.data ?: emptyList()
                val matchedInv = action.itemId.takeIf { it.isNotBlank() }?.let { id ->
                    invList.firstOrNull { it.id == id }
                } ?: invList.firstOrNull { it.name.equals(action.itemName, ignoreCase = true) }
                viewModel.saveItemDemand(
                    itemId = matchedInv?.id.orEmpty(),
                    itemName = matchedInv?.name ?: action.itemName,
                    requestedQty = action.requestedQty,
                    customerName = action.customerName,
                    customerPhone = action.customerPhone,
                    priority = action.priority,
                    status = com.example.data.DemandStatus.WAITING,
                    notes = action.notes
                ) {
                    viewModel.requestInventoryTab(com.example.ui.InventoryTabTarget.DEMAND)
                }
            }
        }
    }
    LaunchedEffect(voiceBridge) {
        voiceViewModel.attachHostBridge(voiceBridge)
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { event ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = event.actionLabel,
                withDismissAction = event.actionLabel != null,
                duration = event.duration
            )
            if (result == SnackbarResult.ActionPerformed) {
                event.onAction?.invoke()
            }
        }
    }

    // Close voice command dock first on back press
    BackHandler(enabled = voiceDockOpen) {
        voiceViewModel.closeDock()
    }

    // Back press from secondary tabs returns to Overview
    BackHandler(enabled = !voiceDockOpen && !showPrinterSetup && !showDayBook && selectedDestination != AppDestination.OVERVIEW) {
        viewModel.navigateTo(AppDestination.OVERVIEW)
    }

    val screenTitle = when (selectedDestination) {
        AppDestination.OVERVIEW -> settings.businessName.ifBlank { stringResource(R.string.app_name) }
        AppDestination.INVENTORY -> stringResource(R.string.nav_inventory)
        AppDestination.BILLING -> stringResource(R.string.nav_billing)
        AppDestination.CALCULATOR -> stringResource(R.string.nav_calculator)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    header = {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(top = 8.dp, bottom = 12.dp)
                                .size(40.dp)
                        ) {
                            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.ReceiptLong,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                ) {
                    ledgerlyNavItems.forEach { item ->
                        val selected = selectedDestination == item.destination
                        NavigationRailItem(
                            selected = selected,
                            onClick = { viewModel.navigateTo(item.destination) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = stringResource(item.labelRes)
                                )
                            },
                            label = { Text(stringResource(item.labelRes)) },
                            modifier = Modifier.testTag(item.testTag)
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = screenTitle,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (selectedDestination == AppDestination.OVERVIEW) {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    activeScannerMode = when (selectedDestination) {
                                        AppDestination.BILLING -> ScannerMode.BILL
                                        AppDestination.INVENTORY -> ScannerMode.INVENTORY
                                        else -> ScannerMode.LOOKUP
                                    }
                                },
                                modifier = Modifier.testTag("open_scanner_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCodeScanner,
                                    contentDescription = stringResource(R.string.cd_open_scanner),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { showAiSheet = true },
                                modifier = Modifier.testTag("open_ai_insights_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = "Open AI business insights",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("open_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = stringResource(R.string.cd_settings)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        )
                    )
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp
                        ) {
                            ledgerlyNavItems.forEach { item ->
                                val selected = selectedDestination == item.destination
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.navigateTo(item.destination) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(item.labelRes),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                val contentMod = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)

                when (selectedDestination) {
                    AppDestination.OVERVIEW -> {
                        val todayKey = remember { com.example.ui.screens.todayDateKey() }
                        val ovBills = (billsState as? UiState.Success)?.data ?: emptyList()
                        val ovKhata = (khataAccountsState as? UiState.Success)?.data ?: emptyList()
                        val ovPurchases = (purchasesState as? UiState.Success)?.data ?: emptyList()
                        val ovReturns = (purchaseReturnsState as? UiState.Success)?.data ?: emptyList()
                        val ovCashEntries = (cashEntriesState as? UiState.Success)?.data ?: emptyList()
                        val khataActivityKey = ovKhata.map { "${it.id}:${it.lastActivityAt?.seconds ?: 0L}" }
                        LaunchedEffect(todayKey, khataActivityKey) {
                            viewModel.refreshDayBookKhataEntries(todayKey)
                        }
                        val todaySummary = remember(
                            todayKey,
                            ovBills,
                            ovKhata,
                            dayBookKhataEntries,
                            ovPurchases,
                            ovReturns,
                            ovCashEntries
                        ) {
                            com.example.ui.screens.buildDayBookSummary(
                                dateKey = todayKey,
                                bills = ovBills,
                                khataAccounts = ovKhata,
                                khataEntries = dayBookKhataEntries,
                                purchases = ovPurchases,
                                purchaseReturns = ovReturns,
                                cashEntries = ovCashEntries
                            )
                        }
                        val ovInventory = (inventoryState as? UiState.Success)?.data ?: emptyList()
                        val ovOrders = (purchaseOrdersState as? UiState.Success)?.data ?: emptyList()
                        val ovDemands = (itemDemandsState as? UiState.Success)?.data ?: emptyList()
                        val ovDemandSummary = remember(ovInventory, ovBills, ovDemands, ovOrders) {
                            val metrics = com.example.ui.screens.buildDemandMetrics(
                                inventory = ovInventory,
                                bills = ovBills,
                                demands = ovDemands,
                                purchaseOrders = ovOrders,
                                windowDays = 30
                            )
                            com.example.ui.screens.buildDemandOverviewSummary(metrics, ovDemands, ovInventory)
                        }
                        OverviewScreen(
                            inventoryState = inventoryState,
                            billsState = billsState,
                            settings = settings,
                            onNewBill = { viewModel.openNewBillComposer() },
                            onVoiceBill = {
                                aiViewModel.clearVoiceParse()
                                activeVoiceLaunch = null
                                showVoiceBillSheet = true
                            },
                            onAddItem = { viewModel.openNewItemEditor() },
                            onOpenCalculator = { viewModel.navigateTo(AppDestination.CALCULATOR) },
                            onNavigate = { viewModel.navigateTo(it) },
                            onQuickRestock = { item, delta -> viewModel.quickRestockItem(item, delta) },
                            onDraftPurchaseOrders = { viewModel.openAutoPoGenerator() },
                            restockingItemIds = restockingItemIds,
                            dayBookSummary = todaySummary,
                            isDayBookLoading = cashEntriesState is UiState.Loading || isDayBookKhataLoading,
                            onOpenDayBook = { showDayBook = true },
                            demandSummary = ovDemandSummary,
                            onOpenItemDemand = {
                                viewModel.requestInventoryTab(com.example.ui.InventoryTabTarget.DEMAND)
                            },
                            onQuickLogDemand = {
                                openLogDemandTrigger = true
                                viewModel.requestInventoryTab(com.example.ui.InventoryTabTarget.DEMAND)
                            },
                            modifier = contentMod
                        )
                    }
                    AppDestination.INVENTORY -> InventoryScreen(
                        inventoryState = inventoryState,
                        purchasesState = purchasesState,
                        purchaseReturnsState = purchaseReturnsState,
                        purchaseOrdersState = purchaseOrdersState,
                        settings = settings,
                        isBusy = isBusy,
                        openEditorTrigger = showNewItemSheet,
                        prefilledPrice = prefilledItemPrice,
                        onEditorTriggerConsumed = { viewModel.consumeNewItemSheet() },
                        onPrefilledPriceConsumed = { viewModel.consumePrefilledItemPrice() },
                        prefilledSku = prefilledItemSku,
                        itemToEditTrigger = itemToEditFromOutside,
                        onPrefilledSkuConsumed = { viewModel.consumePrefilledItemSku() },
                        onItemToEditConsumed = { viewModel.consumeItemToEditFromOutside() },
                        openAutoPoTrigger = openAutoPoTrigger,
                        onAutoPoTriggerConsumed = { viewModel.consumeAutoPoTrigger() },
                        requestedSubTab = inventoryTabTarget,
                        onRequestedSubTabConsumed = { viewModel.consumeInventoryTab() },
                        onOpenScanner = { activeScannerMode = ScannerMode.INVENTORY },
                        onSaveItem = viewModel::saveInventoryItem,
                        onAdjustStock = viewModel::adjustStock,
                        onDeleteItem = viewModel::deleteInventoryItem,
                        onCreatePurchase = viewModel::createPurchase,
                        onRecordPurchasePayment = viewModel::recordPurchasePayment,
                        onUpdatePurchaseNotes = viewModel::updatePurchaseNotes,
                        onDeletePurchase = viewModel::deletePurchase,
                        onCreatePurchaseReturn = viewModel::createPurchaseReturn,
                        onUpdatePurchaseReturnStatus = { returnId, newStatus, onDone ->
                            viewModel.updatePurchaseReturnStatus(returnId, newStatus, onSuccess = onDone)
                        },
                        onUpdatePurchaseReturnNotes = viewModel::updatePurchaseReturnNotes,
                        onDeletePurchaseReturn = viewModel::deletePurchaseReturn,
                        onCreatePurchaseOrders = viewModel::createPurchaseOrders,
                        onUpdatePurchaseOrderStatus = viewModel::updatePurchaseOrderStatus,
                        onUpdatePurchaseOrderNotes = viewModel::updatePurchaseOrderNotes,
                        onDeletePurchaseOrder = viewModel::deletePurchaseOrder,
                        onConvertPurchaseOrder = viewModel::convertPurchaseOrderToPurchase,
                        bills = (billsState as? UiState.Success)?.data ?: emptyList(),
                        khataAccounts = (khataAccountsState as? UiState.Success)?.data ?: emptyList(),
                        itemDemandsState = itemDemandsState,
                        demandForecastState = demandForecastState,
                        openLogDemandTrigger = openLogDemandTrigger,
                        onLogDemandTriggerConsumed = { openLogDemandTrigger = false },
                        onSaveDemand = { existingId, itemId, itemName, qty, custName, custPhone, priority, status, notes, onDone ->
                            viewModel.saveItemDemand(
                                existingId = existingId,
                                itemId = itemId,
                                itemName = itemName,
                                requestedQty = qty,
                                customerName = custName,
                                customerPhone = custPhone,
                                priority = priority,
                                status = status,
                                notes = notes,
                                onSuccess = onDone
                            )
                        },
                        onUpdateDemandStatus = viewModel::updateItemDemandStatus,
                        onDeleteDemand = viewModel::deleteItemDemand,
                        onQuickRestock = { item, delta -> viewModel.quickRestockItem(item, delta) },
                        onGenerateAiForecast = { metrics, waiting, windowDays ->
                            aiViewModel.generateDemandForecast(settings, metrics, waiting, windowDays)
                        },
                        onClearAiForecast = { aiViewModel.clearDemandForecast() },
                        onNotice = { msg -> viewModel.notifyMessage(msg) },
                        modifier = contentMod
                    )
                    AppDestination.BILLING -> BillingScreen(
                        billsState = billsState,
                        inventoryState = inventoryState,
                        khataAccountsState = khataAccountsState,
                        settings = settings,
                        isBusy = isBusy,
                        openComposerTrigger = showNewBillSheet,
                        prefilledDraft = prefilledBillDraft,
                        onComposerTriggerConsumed = { viewModel.consumeNewBillSheet() },
                        onPrefilledDraftConsumed = { viewModel.consumePrefilledBillDraft() },
                        requestedSubTab = billingTabTarget,
                        onRequestedSubTabConsumed = { viewModel.consumeBillingTab() },
                        resumeHeldBillTrigger = heldBillToResume,
                        onResumeHeldBillConsumed = { viewModel.consumeResumeHeldBill() },
                        onOpenCalculator = { viewModel.navigateTo(AppDestination.CALCULATOR) },
                        onOpenVoiceBilling = {
                            aiViewModel.clearVoiceParse()
                            activeVoiceLaunch = null
                            showVoiceBillSheet = true
                        },
                        onOpenScanner = { activeScannerMode = ScannerMode.BILL },
                        customVoiceShortcuts = customVoiceShortcuts,
                        onLaunchVoiceShortcut = { launch ->
                            aiViewModel.clearVoiceParse()
                            activeVoiceLaunch = launch
                            showVoiceBillSheet = true
                        },
                        onAddVoiceShortcut = {
                            editingVoiceShortcut = null
                            showShortcutEditor = true
                        },
                        onEditVoiceShortcut = { shortcut ->
                            editingVoiceShortcut = shortcut
                            showShortcutEditor = true
                        },
                        onManageVoiceShortcuts = { showShortcutManage = true },
                        observeKhataEntries = viewModel::observeKhataEntries,
                        onCreateBill = { customer, phone, status, items, discountPct, taxPct, notes, recordToKhata, amountPaidNow, khataAcct, paymentMode, onSuccess ->
                            viewModel.createBill(
                                customerName = customer,
                                customerPhone = phone,
                                status = status,
                                items = items,
                                discountPercent = discountPct,
                                taxPercent = taxPct,
                                notes = notes,
                                recordToKhata = recordToKhata,
                                amountPaidNow = amountPaidNow,
                                khataAccountSnapshot = khataAcct,
                                paymentMode = paymentMode,
                                onSuccess = onSuccess
                            )
                        },
                        onHoldBill = { existingBillId, existingInv, holdTag, customer, phone, items, discountPct, taxPct, notes, onSuccess ->
                            viewModel.holdBill(
                                existingBillId = existingBillId,
                                existingInvoiceNumber = existingInv,
                                holdTag = holdTag,
                                customerName = customer,
                                customerPhone = phone,
                                items = items,
                                discountPercent = discountPct,
                                taxPercent = taxPct,
                                notes = notes,
                                onSuccess = onSuccess
                            )
                        },
                        onFinalizeHeldBill = { billId, invNum, customer, phone, targetStatus, items, discountPct, taxPct, notes, recordToKhata, amountPaidNow, khataAcct, paymentMode, onSuccess ->
                            viewModel.finalizeHeldBill(
                                billId = billId,
                                invoiceNumber = invNum,
                                customerName = customer,
                                customerPhone = phone,
                                targetStatus = targetStatus,
                                items = items,
                                discountPercent = discountPct,
                                taxPercent = taxPct,
                                notes = notes,
                                recordToKhata = recordToKhata,
                                amountPaidNow = amountPaidNow,
                                khataAccountSnapshot = khataAcct,
                                paymentMode = paymentMode,
                                onSuccess = { onSuccess() }
                            )
                        },
                        onMarkPaid = viewModel::markBillPaid,
                        onUpdateNotes = viewModel::updateBillNotes,
                        onDeleteBill = viewModel::deleteBill,
                        onSaveKhataCustomer = viewModel::saveKhataCustomer,
                        onRecordKhataPayment = viewModel::recordKhataPayment,
                        onRecordStandaloneKhataCredit = viewModel::recordStandaloneKhataCredit,
                        onDeleteKhataAccount = viewModel::deleteKhataAccount,
                        onNotify = viewModel::notifyMessage,
                        modifier = contentMod
                    )
                    AppDestination.CALCULATOR -> CalculatorScreen(
                        state = calcState,
                        settings = settings,
                        onKey = viewModel::onCalcKey,
                        onRecallHistory = viewModel::recallCalcHistory,
                        onClearHistory = viewModel::clearCalcHistory,
                        onSendToBill = { label, price ->
                            viewModel.openNewBillComposer(
                                PendingBillDraft(
                                    customItemName = label,
                                    customUnitPrice = price
                                )
                            )
                        },
                        onSendToKhata = { label, price ->
                            viewModel.openNewBillComposer(
                                PendingBillDraft(
                                    customItemName = label,
                                    customUnitPrice = price,
                                    recordToKhata = true
                                )
                            )
                        },
                        onUseInItem = { price ->
                            viewModel.openNewItemEditor(prefillPrice = price)
                        },
                        customVoiceShortcuts = customVoiceShortcuts,
                        onLaunchVoiceShortcut = { launch ->
                            aiViewModel.clearVoiceParse()
                            activeVoiceLaunch = launch
                            showVoiceBillSheet = true
                        },
                        onAddVoiceShortcut = {
                            editingVoiceShortcut = null
                            showShortcutEditor = true
                        },
                        onEditVoiceShortcut = { shortcut ->
                            editingVoiceShortcut = shortcut
                            showShortcutEditor = true
                        },
                        onManageVoiceShortcuts = { showShortcutManage = true },
                        modifier = contentMod
                    )
                }
            }
        }

        VoiceCopilotOverlay(
            uiState = voiceUiState,
            isDockOpen = voiceDockOpen,
            handsFreeEnabled = voiceHandsFree,
            handsFreePausedByLifecycle = voiceHandsFreePaused,
            ttsEnabled = voiceTtsEnabled,
            localeOption = voiceLocale,
            lastTranscript = voiceLastTranscript,
            lastCaption = voiceLastCaption,
            hasMicPermission = hasMicPermission,
            useRail = useRail,
            onOrbClick = {
                if (!hasMicPermission) {
                    voiceViewModel.openDockAndListen()
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    voiceViewModel.openDockAndListen()
                }
            },
            onOrbLongClick = {
                if (!hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    voiceViewModel.toggleHandsFree()
                }
            },
            onRequestMicPermission = {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onToggleHandsFree = {
                if (!hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    voiceViewModel.toggleHandsFree()
                }
            },
            onToggleTts = { voiceViewModel.toggleTts() },
            onSelectLocale = { voiceViewModel.setLocale(it) },
            onStartListening = {
                if (!hasMicPermission) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    voiceViewModel.startListening()
                }
            },
            onStopListening = { voiceViewModel.stopListening() },
            onSubmitTypedCommand = { voiceViewModel.submitTypedCommand(it) },
            onConfirmPending = { voiceViewModel.confirmPendingAction() },
            onCancelPending = { voiceViewModel.cancelPendingAction() },
            onSelectDisambiguation = { voiceViewModel.selectDisambiguationOption(it) },
            onCloseDock = { voiceViewModel.closeDock() }
        )
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            settings = settings,
            userDisplayName = userDisplayName,
            userEmail = userEmail,
            isBusy = isBusy,
            onDismiss = { showSettingsSheet = false },
            onOpenPrinterSetup = {
                showSettingsSheet = false
                showPrinterSetup = true
            },
            onSave = { name, currency, tax, prefix, upiId ->
                viewModel.saveSettings(name, currency, tax, prefix, upiId) {
                    showSettingsSheet = false
                }
            },
            onSignOut = {
                showSettingsSheet = false
                signOut(credentialManager, scope)
            }
        )
    }

    if (showPrinterSetup) {
        com.example.ui.printing.ThermalPrinterSetupScreen(
            settings = settings,
            isSaving = isBusy,
            onSaveReceiptTemplate = { phone, address, gstin, header, footer, onDone ->
                viewModel.saveReceiptTemplateSettings(
                    receiptPhone = phone,
                    receiptAddress = address,
                    receiptGstin = gstin,
                    receiptHeaderNote = header,
                    receiptFooterNote = footer,
                    onSuccess = onDone
                )
            },
            onNotify = { msg -> viewModel.notifyMessage(msg) },
            onBack = { showPrinterSetup = false }
        )
    }

    if (showDayBook) {
        com.example.ui.screens.DayBookScreen(
            billsState = billsState,
            khataAccountsState = khataAccountsState,
            khataEntriesForDate = dayBookKhataEntries,
            isKhataEntriesLoading = isDayBookKhataLoading,
            purchasesState = purchasesState,
            purchaseReturnsState = purchaseReturnsState,
            cashEntriesState = cashEntriesState,
            settings = settings,
            isBusy = isBusy,
            onRefreshKhataForDate = { dateKey -> viewModel.refreshDayBookKhataEntries(dateKey) },
            onSaveCashEntry = { existingId, direction, category, title, amount, paymentMode, entryDateKey, notes, onSuccess ->
                viewModel.saveCashEntry(
                    existingId = existingId,
                    direction = direction,
                    category = category,
                    title = title,
                    amount = amount,
                    paymentMode = paymentMode,
                    entryDateKey = entryDateKey,
                    notes = notes,
                    onSuccess = onSuccess
                )
            },
            onDeleteCashEntry = { entryId, onSuccess ->
                viewModel.deleteCashEntry(entryId, onSuccess)
            },
            onNotice = { msg -> viewModel.notifyMessage(msg) },
            onBack = { showDayBook = false }
        )
    }

    if (showAiSheet) {
        val inventoryList = (inventoryState as? UiState.Success)?.data ?: emptyList()
        val billsList = (billsState as? UiState.Success)?.data ?: emptyList()
        AiAssistantSheet(
            messages = aiMessages,
            chatState = aiChatState,
            healthState = aiHealthState,
            onRunHealthCheck = {
                aiViewModel.runHealthCheck(
                    settings = settings,
                    inventory = inventoryList,
                    bills = billsList
                )
            },
            onSendPrompt = { prompt ->
                aiViewModel.sendPrompt(
                    question = prompt,
                    settings = settings,
                    inventory = inventoryList,
                    bills = billsList
                )
            },
            onClearChat = { aiViewModel.clearChat() },
            onDismiss = { showAiSheet = false }
        )
    }

    if (showVoiceBillSheet) {
        val inventoryList = (inventoryState as? UiState.Success)?.data ?: emptyList()
        VoiceBillingSheet(
            settings = settings,
            parseState = voiceParseState,
            isBusy = isBusy,
            launchConfig = activeVoiceLaunch,
            onParseTranscript = { transcript ->
                aiViewModel.parseVoiceBill(
                    transcript = transcript,
                    settings = settings,
                    inventory = inventoryList
                )
            },
            onClearParse = { aiViewModel.clearVoiceParse() },
            onOpenInEditor = { parsed ->
                showVoiceBillSheet = false
                activeVoiceLaunch = null
                aiViewModel.clearVoiceParse()
                viewModel.openNewBillComposer(
                    PendingBillDraft(
                        customerName = parsed.customerName,
                        customerPhone = parsed.customerPhone,
                        discountPercent = parsed.discountPercent,
                        notes = parsed.notes,
                        items = parsed.items
                    )
                )
            },
            onSaveDirectly = { parsed ->
                viewModel.createBill(
                    customerName = parsed.customerName,
                    customerPhone = parsed.customerPhone,
                    status = parsed.status,
                    items = parsed.items,
                    discountPercent = parsed.discountPercent,
                    taxPercent = settings.defaultTaxRate,
                    notes = parsed.notes
                ) {
                    showVoiceBillSheet = false
                    activeVoiceLaunch = null
                    aiViewModel.clearVoiceParse()
                    viewModel.navigateTo(AppDestination.BILLING)
                }
            },
            onDismiss = {
                showVoiceBillSheet = false
                activeVoiceLaunch = null
                aiViewModel.clearVoiceParse()
            }
        )
    }

    if (showShortcutEditor) {
        VoiceShortcutEditorSheet(
            existing = editingVoiceShortcut,
            onSave = { existingId, label, promptText, defaultStatus, languageTag ->
                viewModel.saveVoiceShortcut(
                    existingId = existingId,
                    label = label,
                    promptText = promptText,
                    defaultStatus = defaultStatus,
                    languageTag = languageTag
                ) {
                    showShortcutEditor = false
                    editingVoiceShortcut = null
                }
            },
            onDelete = { shortcutId ->
                viewModel.deleteVoiceShortcut(shortcutId) {
                    showShortcutEditor = false
                    editingVoiceShortcut = null
                }
            },
            onDismiss = {
                showShortcutEditor = false
                editingVoiceShortcut = null
            }
        )
    }

    if (showShortcutManage) {
        VoiceShortcutManageSheet(
            customShortcuts = customVoiceShortcuts,
            onUseShortcut = { launch ->
                showShortcutManage = false
                aiViewModel.clearVoiceParse()
                activeVoiceLaunch = launch
                showVoiceBillSheet = true
            },
            onAddNew = {
                showShortcutManage = false
                editingVoiceShortcut = null
                showShortcutEditor = true
            },
            onEdit = { shortcut ->
                showShortcutManage = false
                editingVoiceShortcut = shortcut
                showShortcutEditor = true
            },
            onDelete = { shortcutId ->
                viewModel.deleteVoiceShortcut(shortcutId)
            },
            onDismiss = { showShortcutManage = false }
        )
    }

    activeScannerMode?.let { scannerMode ->
        val inventoryList = (inventoryState as? UiState.Success)?.data ?: emptyList()
        BarcodeScannerDialog(
            initialMode = scannerMode,
            inventory = inventoryList,
            currencySymbol = settings.currencySymbol,
            onCreateBillWithItems = { scannedItems ->
                activeScannerMode = null
                viewModel.openNewBillComposer(PendingBillDraft(items = scannedItems))
            },
            onAddNewItemWithSku = { sku ->
                activeScannerMode = null
                viewModel.openNewItemEditor(prefillSku = sku)
            },
            onEditItem = { item ->
                activeScannerMode = null
                viewModel.openEditItemEditor(item)
            },
            onQuickRestock = { item, delta ->
                viewModel.quickRestockItem(item, delta)
            },
            onDismiss = { activeScannerMode = null }
        )
    }

    voicePrintBill?.let { billToPrint ->
        val khataList = (khataAccountsState as? UiState.Success)?.data ?: emptyList()
        val linkedKhata = billToPrint.khataCustomerId.takeIf { it.isNotBlank() }?.let { cid ->
            khataList.firstOrNull { it.id == cid }
        }
        com.example.ui.printing.ThermalPrintSheet(
            bill = billToPrint,
            settings = settings,
            linkedKhataAccount = linkedKhata,
            onDismiss = { voicePrintBill = null },
            onNotify = { msg -> viewModel.notifyMessage(msg) }
        )
    }

    voiceReminderAccount?.let { acct ->
        val lastMs = (acct.lastActivityAt ?: acct.createdAt)?.toDate()?.time ?: System.currentTimeMillis()
        val daysElapsed = ((System.currentTimeMillis() - lastMs) / (1000L * 60L * 60L * 24L)).toInt().coerceAtLeast(0)
        com.example.ui.screens.WhatsAppReminderSheet(
            account = acct,
            settings = settings,
            daysElapsed = daysElapsed,
            isOverdue = acct.hasDueBalance && daysElapsed >= 7,
            onDismiss = { voiceReminderAccount = null },
            onNotify = { msg -> viewModel.notifyMessage(msg) }
        )
    }
}

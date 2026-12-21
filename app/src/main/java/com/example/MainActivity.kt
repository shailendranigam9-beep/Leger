package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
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
import com.example.ui.screens.AiAssistantSheet
import com.example.ui.screens.BillingScreen
import com.example.ui.screens.CalculatorScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.SettingsBottomSheet
import com.example.ui.screens.VoiceBillingSheet
import com.example.ui.theme.LedgerlyTheme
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
    val settings by viewModel.settingsState.collectAsStateWithLifecycle()
    val calcState by viewModel.calcState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val showNewBillSheet by viewModel.showNewBillSheet.collectAsStateWithLifecycle()
    val showNewItemSheet by viewModel.showNewItemSheet.collectAsStateWithLifecycle()
    val prefilledBillDraft by viewModel.prefilledBillDraft.collectAsStateWithLifecycle()
    val prefilledItemPrice by viewModel.prefilledItemPrice.collectAsStateWithLifecycle()

    val aiMessages by aiViewModel.messages.collectAsStateWithLifecycle()
    val aiChatState by aiViewModel.chatState.collectAsStateWithLifecycle()
    val aiHealthState by aiViewModel.healthState.collectAsStateWithLifecycle()
    val voiceParseState by aiViewModel.voiceParseState.collectAsStateWithLifecycle()

    var showSettingsSheet by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showVoiceBillSheet by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Back press from secondary tabs returns to Overview
    BackHandler(enabled = selectedDestination != AppDestination.OVERVIEW) {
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
                    AppDestination.OVERVIEW -> OverviewScreen(
                        inventoryState = inventoryState,
                        billsState = billsState,
                        settings = settings,
                        onNewBill = { viewModel.openNewBillComposer() },
                        onVoiceBill = {
                            aiViewModel.clearVoiceParse()
                            showVoiceBillSheet = true
                        },
                        onAddItem = { viewModel.openNewItemEditor() },
                        onOpenCalculator = { viewModel.navigateTo(AppDestination.CALCULATOR) },
                        onNavigate = { viewModel.navigateTo(it) },
                        onQuickRestock = { item, delta -> viewModel.adjustStock(item, delta) },
                        modifier = contentMod
                    )
                    AppDestination.INVENTORY -> InventoryScreen(
                        inventoryState = inventoryState,
                        settings = settings,
                        isBusy = isBusy,
                        openEditorTrigger = showNewItemSheet,
                        prefilledPrice = prefilledItemPrice,
                        onEditorTriggerConsumed = { viewModel.consumeNewItemSheet() },
                        onPrefilledPriceConsumed = { viewModel.consumePrefilledItemPrice() },
                        onSaveItem = viewModel::saveInventoryItem,
                        onAdjustStock = viewModel::adjustStock,
                        onDeleteItem = viewModel::deleteInventoryItem,
                        modifier = contentMod
                    )
                    AppDestination.BILLING -> BillingScreen(
                        billsState = billsState,
                        inventoryState = inventoryState,
                        settings = settings,
                        isBusy = isBusy,
                        openComposerTrigger = showNewBillSheet,
                        prefilledDraft = prefilledBillDraft,
                        onComposerTriggerConsumed = { viewModel.consumeNewBillSheet() },
                        onPrefilledDraftConsumed = { viewModel.consumePrefilledBillDraft() },
                        onOpenCalculator = { viewModel.navigateTo(AppDestination.CALCULATOR) },
                        onOpenVoiceBilling = {
                            aiViewModel.clearVoiceParse()
                            showVoiceBillSheet = true
                        },
                        onCreateBill = viewModel::createBill,
                        onMarkPaid = viewModel::markBillPaid,
                        onUpdateNotes = viewModel::updateBillNotes,
                        onDeleteBill = viewModel::deleteBill,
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
                        onUseInItem = { price ->
                            viewModel.openNewItemEditor(prefillPrice = price)
                        },
                        modifier = contentMod
                    )
                }
            }
        }
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            settings = settings,
            userDisplayName = userDisplayName,
            userEmail = userEmail,
            isBusy = isBusy,
            onDismiss = { showSettingsSheet = false },
            onSave = { name, currency, tax, prefix ->
                viewModel.saveSettings(name, currency, tax, prefix) {
                    showSettingsSheet = false
                }
            },
            onSignOut = {
                showSettingsSheet = false
                signOut(credentialManager, scope)
            }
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
                    aiViewModel.clearVoiceParse()
                    viewModel.navigateTo(AppDestination.BILLING)
                }
            },
            onDismiss = {
                showVoiceBillSheet = false
                aiViewModel.clearVoiceParse()
            }
        )
    }
}

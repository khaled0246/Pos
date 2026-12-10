package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.StringsAr
import com.example.core.i18n.StringsEn
import com.example.core.preferences.AppPreferences
import com.example.core.preferences.ThemeMode
import com.example.core.preferences.UserPrefsState
import com.example.data.cloud.FirestoreSyncRepository
import com.example.data.cloud.NetworkMonitor
import com.example.data.local.SmartPosDatabase
import com.example.data.repository.PosRepository
import com.example.data.repository.PosSyncCoordinator
import com.example.ui.MainPosViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.StoreOnboardingScreen
import com.example.ui.screens.*
import com.example.ui.theme.SmartPosTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

enum class MainTab {
    DASHBOARD,
    POS,
    INVENTORY,
    FINANCE,
    MORE
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SmartPosRootApp()
        }
    }
}

@Composable
private fun SmartPosRootApp() {
    val context = LocalContext.current.applicationContext
    val preferences = remember(context) { AppPreferences(context) }
    val prefs by preferences.prefsFlow.collectAsStateWithLifecycle(initialValue = UserPrefsState())
    val scope = rememberCoroutineScope()

    val isArabic = prefs.languageCode != "en"
    val strings = if (isArabic) StringsAr else StringsEn
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    val systemDark = isSystemInDarkTheme()
    val useDarkTheme = when (prefs.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val firebaseReady = remember(context) { FirebaseApp.getApps(context).isNotEmpty() }

    var currentUser by remember(firebaseReady) {
        mutableStateOf(if (firebaseReady) Firebase.auth.currentUser else null)
    }

    DisposableEffect(firebaseReady) {
        if (!firebaseReady) {
            currentUser = null
            onDispose { }
        } else {
            val auth = Firebase.auth
            currentUser = auth.currentUser
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                currentUser = firebaseAuth.currentUser
            }
            auth.addAuthStateListener(listener)
            onDispose { auth.removeAuthStateListener(listener) }
        }
    }

    CompositionLocalProvider(
        LocalStrings provides strings,
        LocalLayoutDirection provides layoutDirection
    ) {
        SmartPosTheme(darkTheme = useDarkTheme) {
            val user = currentUser
            val guestId = prefs.guestUserId
            val activeUserId = user?.uid ?: guestId.takeIf { it.isNotBlank() }
            if (activeUserId == null) {
                AuthScreen(
                    isDarkTheme = useDarkTheme,
                    onToggleTheme = {
                        scope.launch {
                            preferences.setThemeMode(if (useDarkTheme) ThemeMode.LIGHT else ThemeMode.DARK)
                        }
                    },
                    onToggleLanguage = {
                        scope.launch {
                            preferences.setLanguage(if (isArabic) "en" else "ar")
                        }
                    },
                    onAuthSuccess = {
                        if (firebaseReady) {
                            currentUser = Firebase.auth.currentUser
                        }
                    },
                    onContinueAsGuest = {
                        scope.launch {
                            preferences.startGuestSession(isArabic)
                        }
                    }
                )
            } else {
                val activeEmail = user?.email ?: "$activeUserId@local.guest"
                val activeName = user?.displayName ?: prefs.guestDisplayName.ifBlank {
                    if (isArabic) "زائر" else "Guest"
                }
                key(activeUserId) {
                    AuthenticatedPosShell(
                        userId = activeUserId,
                        userEmail = activeEmail,
                        userDisplayName = activeName,
                        preferences = preferences,
                        onSignedOut = {
                            scope.launch {
                                preferences.clearGuestSession()
                            }
                            if (firebaseReady) {
                                currentUser = Firebase.auth.currentUser
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedPosShell(
    userId: String,
    userEmail: String,
    userDisplayName: String,
    preferences: AppPreferences,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val viewModel: MainPosViewModel = viewModel(
        key = "pos_vm_$userId",
        factory = remember(userId, context) {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val db = SmartPosDatabase.getInstance(context)
                    val cloudRepo = FirestoreSyncRepository(context)
                    val networkMonitor = NetworkMonitor(context)
                    val syncCoordinator = PosSyncCoordinator(db, cloudRepo, networkMonitor)
                    val repo = PosRepository(db, syncCoordinator)
                    return MainPosViewModel(
                        currentUserId = userId,
                        currentUserEmail = userEmail,
                        currentUserName = userDisplayName,
                        repo = repo,
                        syncCoordinator = syncCoordinator,
                        cloudRepo = cloudRepo,
                        preferences = preferences
                    ) as T
                }
            }
        }
    )

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalStrings.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    if (state.isLoading && state.businesses.isEmpty()) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (strings.isArabic) "جاري مزامنة بيانات المتجر..." else "Syncing store data...",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        return
    }

    if (state.businesses.isEmpty()) {
        StoreOnboardingScreen(
            ownerEmail = state.userEmail,
            defaultOwnerName = state.userDisplayName,
            isSubmitting = state.isCreatingStore,
            onSignOut = onSignedOut,
            onCreateStore = { storeName, storeType, branchName, phone, address, taxNumber, taxEnabled, taxRate ->
                viewModel.createStore(
                    storeName = storeName,
                    storeType = storeType,
                    branchName = branchName,
                    phone = phone,
                    address = address,
                    taxNumber = taxNumber,
                    taxEnabled = taxEnabled,
                    taxRate = taxRate
                )
            }
        )
        return
    }

    var currentTab by remember { mutableStateOf(MainTab.DASHBOARD) }
    var moreSubRoute by remember { mutableStateOf(MoreSubRoute.HUB) }

    BackHandler(enabled = currentTab != MainTab.DASHBOARD && !(currentTab == MainTab.MORE && moreSubRoute != MoreSubRoute.HUB)) {
        currentTab = MainTab.DASHBOARD
    }

    val navItems = listOf(
        Triple(MainTab.DASHBOARD, Icons.Default.Dashboard, strings.navDashboard),
        Triple(MainTab.POS, Icons.Default.PointOfSale, strings.navPos),
        Triple(MainTab.INVENTORY, Icons.Default.Inventory2, strings.navInventory),
        Triple(MainTab.FINANCE, Icons.Default.AccountBalanceWallet, strings.navFinance),
        Triple(MainTab.MORE, Icons.Default.GridView, strings.navMore)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        navItems.forEach { (tab, icon, label) ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = {
                                    currentTab = tab
                                    if (tab == MainTab.MORE) moreSubRoute = MoreSubRoute.HUB
                                },
                                icon = {
                                    if (tab == MainTab.MORE && state.unreadNotificationsCount > 0) {
                                        BadgedBox(badge = { Badge { Text(state.unreadNotificationsCount.toString()) } }) {
                                            Icon(icon, contentDescription = label)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = label)
                                    }
                                },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        navItems.forEach { (tab, icon, label) ->
                            NavigationRailItem(
                                selected = currentTab == tab,
                                onClick = {
                                    currentTab = tab
                                    if (tab == MainTab.MORE) moreSubRoute = MoreSubRoute.HUB
                                },
                                icon = {
                                    if (tab == MainTab.MORE && state.unreadNotificationsCount > 0) {
                                        BadgedBox(badge = { Badge { Text(state.unreadNotificationsCount.toString()) } }) {
                                            Icon(icon, contentDescription = label)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = label)
                                    }
                                },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.testTag("rail_${tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (currentTab) {
                        MainTab.DASHBOARD -> DashboardScreen(
                            state = state,
                            onSelectBranch = { viewModel.selectBranch(it) },
                            onSyncNow = { viewModel.syncNow() },
                            onOpenNotifications = {
                                currentTab = MainTab.MORE
                                moreSubRoute = MoreSubRoute.NOTIFICATIONS
                            },
                            onNavigateToPos = { currentTab = MainTab.POS },
                            onNavigateToPurchases = {
                                currentTab = MainTab.MORE
                                moreSubRoute = MoreSubRoute.PURCHASES
                            },
                            onNavigateToInventory = { currentTab = MainTab.INVENTORY },
                            onNavigateToCustomers = {
                                currentTab = MainTab.MORE
                                moreSubRoute = MoreSubRoute.CUSTOMERS
                            },
                            onNavigateToSuppliers = {
                                currentTab = MainTab.MORE
                                moreSubRoute = MoreSubRoute.SUPPLIERS
                            },
                            onNavigateToInvoices = {
                                currentTab = MainTab.MORE
                                moreSubRoute = MoreSubRoute.INVOICES
                            }
                        )
                        MainTab.POS -> PosScreen(
                            state = state,
                            viewModel = viewModel,
                            onNavigateToInventory = { currentTab = MainTab.INVENTORY }
                        )
                        MainTab.INVENTORY -> InventoryScreen(
                            state = state,
                            viewModel = viewModel
                        )
                        MainTab.FINANCE -> FinanceScreen(
                            state = state,
                            viewModel = viewModel
                        )
                        MainTab.MORE -> ManagementScreen(
                            state = state,
                            viewModel = viewModel,
                            activeSubRoute = moreSubRoute,
                            onSubRouteChange = { moreSubRoute = it },
                            onNavigateToInventory = { currentTab = MainTab.INVENTORY },
                            onSignedOut = onSignedOut
                        )
                    }
                }
            }
        }
    }
}

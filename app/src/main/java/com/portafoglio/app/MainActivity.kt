package com.portafoglio.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.fragment.app.FragmentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.portafoglio.app.data.local.TransactionEntity
import com.portafoglio.app.ui.WalletViewModel
import com.portafoglio.app.ui.screens.*
import com.portafoglio.app.ui.security.BiometricHelper
import com.portafoglio.app.ui.theme.WalletFlowTheme
import com.portafoglio.app.ui.theme.WalletTeal

private enum class NavTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Rounded.Home),
    ANALYTICS("analytics", "Statistiche", Icons.Rounded.PieChart),
    PLANNING("planning", "Piani", Icons.AutoMirrored.Rounded.EventNote),
    MORE("more", "Banche", Icons.Rounded.AccountBalance)
}

class MainActivity : FragmentActivity() {
    private val pendingBankCallbackCode = mutableStateOf<String?>(null)
    private var onPemPicked: ((android.net.Uri?) -> Unit)? = null
    private val pemPickerLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri -> onPemPicked?.invoke(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleBankCallbackIntent(intent)
        val app = application as PortafoglioApplication

        setContent {
            val viewModel: WalletViewModel = viewModel(
                factory = WalletViewModel.Factory(app.repository, app.userPreferences)
            )
            val themeMode by viewModel.themeMode.collectAsState()
            val biometricLockEnabled by viewModel.biometricLockEnabled.collectAsState()
            val statusMessage by viewModel.statusMessage.collectAsState()
            val snackbarHostState = remember { SnackbarHostState() }
            var showTransactionSheet by remember { mutableStateOf(false) }
            var editingTransaction by remember { mutableStateOf<TransactionEntity?>(null) }
            var isUnlocked by remember { mutableStateOf(false) }

            val needsUnlock = biometricLockEnabled && !isUnlocked
            LaunchedEffect(needsUnlock) {
                if (needsUnlock && BiometricHelper.canAuthenticate(this@MainActivity)) {
                    BiometricHelper.authenticate(
                        activity = this@MainActivity,
                        onSuccess = { isUnlocked = true },
                        onError = { /* L'utente può riprovare dal pulsante Sblocca */ }
                    )
                } else if (needsUnlock) {
                    isUnlocked = true
                }
            }

            LaunchedEffect(statusMessage) {
                statusMessage?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearStatusMessage()
                }
            }

            val callbackCode by pendingBankCallbackCode
            LaunchedEffect(callbackCode) {
                val code = callbackCode ?: return@LaunchedEffect
                pendingBankCallbackCode.value = null
                viewModel.completeEnableBankingAuth(this@MainActivity, code)
            }

            WalletFlowTheme(themeMode = themeMode) {
                if (needsUnlock) {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Rounded.Fingerprint,
                                contentDescription = null,
                                tint = WalletTeal,
                                modifier = Modifier.size(72.dp)
                            )
                            Spacer(Modifier.height(16.dp))
                            Text("Portafoglio Bloccato", style = MaterialTheme.typography.headlineSmall)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Autenticati con biometria o PIN del dispositivo per accedere.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(24.dp))
                            Button(onClick = {
                                BiometricHelper.authenticate(
                                    activity = this@MainActivity,
                                    onSuccess = { isUnlocked = true },
                                    onError = { msg -> viewModel.showMessage(msg) }
                                )
                            }) {
                                Text("Sblocca")
                            }
                        }
                    }
                    return@WalletFlowTheme
                }

                val navController = rememberNavController()
                val backStack by navController.currentBackStackEntryAsState()
                val currentRoute = backStack?.destination?.route ?: NavTab.HOME.route

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        FloatingActionButton(
                            onClick = {
                                editingTransaction = null
                                showTransactionSheet = true
                            },
                            shape = CircleShape,
                            containerColor = WalletTeal,
                            contentColor = Color.White
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Nuova Transazione")
                        }
                    },
                    bottomBar = {
                        NavigationBar {
                            NavTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentRoute == tab.route,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(NavTab.HOME.route) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = navController,
                        startDestination = NavTab.HOME.route,
                        modifier = Modifier.padding(innerPadding)
                    ) {
                        composable(NavTab.HOME.route) {
                            HomeScreen(
                                viewModel = viewModel,
                                onNavigateToBanks = { navController.navigate(NavTab.MORE.route) },
                                onEditTransaction = { tx ->
                                    editingTransaction = tx
                                    showTransactionSheet = true
                                }
                            )
                        }
                        composable(NavTab.ANALYTICS.route) {
                            AnalyticsScreen(viewModel = viewModel)
                        }
                        composable(NavTab.PLANNING.route) {
                            PlanningScreen(viewModel = viewModel)
                        }
                        composable(NavTab.MORE.route) {
                            MoreScreen(
                                viewModel = viewModel,
                                onPickPemFile = { callback ->
                                    onPemPicked = callback
                                    pemPickerLauncher.launch("*/*")
                                }
                            )
                        }
                    }
                }

                if (showTransactionSheet) {
                    AddTransactionSheet(
                        viewModel = viewModel,
                        editingTransaction = editingTransaction,
                        onDismiss = {
                            showTransactionSheet = false
                            editingTransaction = null
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleBankCallbackIntent(intent)
    }

    private fun handleBankCallbackIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val isCustomScheme = data.scheme == "portafoglio" && data.host == "callback"
        val isHttpsCallback = data.scheme == "https" && data.host == "portafoglio.app" && data.path?.startsWith("/callback") == true
        if (isCustomScheme || isHttpsCallback) {
            val code = data.getQueryParameter("code")
            if (!code.isNullOrBlank()) {
                pendingBankCallbackCode.value = code
            }
        }
    }
}

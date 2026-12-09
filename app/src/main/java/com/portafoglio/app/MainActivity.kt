package com.portafoglio.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.portafoglio.app.data.local.TransactionEntity
import com.portafoglio.app.ui.WalletViewModel
import com.portafoglio.app.ui.screens.*
import com.portafoglio.app.ui.theme.WalletFlowTheme
import com.portafoglio.app.ui.theme.WalletTeal

private enum class NavTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Rounded.Home),
    ANALYTICS("analytics", "Statistiche", Icons.Rounded.PieChart),
    PLANNING("planning", "Piani", Icons.AutoMirrored.Rounded.EventNote),
    MORE("more", "Banche", Icons.Rounded.AccountBalance)
}

class MainActivity : ComponentActivity() {
    private val pendingBankCallback = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleBankCallbackIntent(intent)
        val app = application as PortafoglioApplication

        setContent {
            val viewModel: WalletViewModel = viewModel(
                factory = WalletViewModel.Factory(app.repository)
            )
            val themeMode by viewModel.themeMode.collectAsState()
            val statusMessage by viewModel.statusMessage.collectAsState()
            val snackbarHostState = remember { SnackbarHostState() }
            var showTransactionSheet by remember { mutableStateOf(false) }
            var editingTransaction by remember { mutableStateOf<TransactionEntity?>(null) }

            LaunchedEffect(statusMessage) {
                statusMessage?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearStatusMessage()
                }
            }

            val shouldSyncBankCallback by pendingBankCallback
            LaunchedEffect(shouldSyncBankCallback) {
                if (shouldSyncBankCallback) {
                    pendingBankCallback.value = false
                    viewModel.syncGoCardlessNow(this@MainActivity)
                }
            }

            WalletFlowTheme(themeMode = themeMode) {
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
                            MoreScreen(viewModel = viewModel)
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
        if (data.scheme == "portafoglio" && data.host == "callback") {
            pendingBankCallback.value = true
        }
    }
}

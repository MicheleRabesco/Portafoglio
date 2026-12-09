package com.portafoglio.app

import android.app.Application
import com.portafoglio.app.data.local.UserPreferences
import com.portafoglio.app.data.local.WalletDatabase
import com.portafoglio.app.data.repository.WalletRepository
import com.portafoglio.app.sync.BankSyncWorker
import com.portafoglio.app.sync.PlannedPaymentWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class PortafoglioApplication : Application() {
    val database: WalletDatabase by lazy { WalletDatabase.getInstance(this) }
    val repository: WalletRepository by lazy { WalletRepository(database) }
    val userPreferences: UserPreferences by lazy { UserPreferences(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PlannedPaymentWorker.schedule(this)
        appScope.launch {
            val syncEnabled = userPreferences.backgroundBankSyncEnabled.first()
            BankSyncWorker.setEnabled(this@PortafoglioApplication, syncEnabled)
        }
    }
}

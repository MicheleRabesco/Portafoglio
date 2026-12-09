package com.portafoglio.app

import android.app.Application
import com.portafoglio.app.data.local.WalletDatabase
import com.portafoglio.app.data.repository.WalletRepository

class PortafoglioApplication : Application() {
    val database: WalletDatabase by lazy { WalletDatabase.getInstance(this) }
    val repository: WalletRepository by lazy { WalletRepository(database) }
}

package com.portafoglio.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.portafoglio.app.BuildConfig
import com.portafoglio.app.data.local.*
import com.portafoglio.app.data.repository.WalletRepository
import com.portafoglio.app.sync.AppUpdateInfo
import com.portafoglio.app.sync.AppUpdater
import com.portafoglio.app.sync.BankSyncWorker
import com.portafoglio.app.sync.EnableBankingClient
import com.portafoglio.app.sync.EnableBankingInstitution
import com.portafoglio.app.sync.NotificationLogEntry
import com.portafoglio.app.sync.NotificationSyncLog
import com.portafoglio.app.ui.theme.ThemeMode
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class WalletViewModel(
    private val repo: WalletRepository,
    private val prefs: UserPreferences
) : ViewModel() {

    val accounts: StateFlow<List<AccountEntity>> = repo.accounts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = repo.categories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionEntity>> = repo.transactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val budgets: StateFlow<List<BudgetEntity>> = repo.budgets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val plannedPayments: StateFlow<List<PlannedPaymentEntity>> = repo.plannedPayments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val goals: StateFlow<List<GoalEntity>> = repo.goals
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val debts: StateFlow<List<DebtEntity>> = repo.debts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notificationLogs: StateFlow<List<NotificationLogEntry>> = NotificationSyncLog.entries

    val themeMode: StateFlow<ThemeMode> = prefs.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val hideBalances: StateFlow<Boolean> = prefs.hideBalances
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val biometricLockEnabled: StateFlow<Boolean> = prefs.biometricLockEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val backgroundBankSyncEnabled: StateFlow<Boolean> = prefs.backgroundBankSyncEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isSyncingBank = MutableStateFlow(false)
    val isSyncingBank: StateFlow<Boolean> = _isSyncingBank.asStateFlow()

    private val _bankInstitutions = MutableStateFlow<List<EnableBankingInstitution>>(emptyList())
    val bankInstitutions: StateFlow<List<EnableBankingInstitution>> = _bankInstitutions.asStateFlow()

    private val _updateInfo = MutableStateFlow<AppUpdateInfo?>(null)
    val updateInfo: StateFlow<AppUpdateInfo?> = _updateInfo.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _isDownloadingUpdate = MutableStateFlow(false)
    val isDownloadingUpdate: StateFlow<Boolean> = _isDownloadingUpdate.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun toggleHideBalances() {
        viewModelScope.launch { prefs.setHideBalances(!hideBalances.value) }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setBiometricLockEnabled(enabled) }
    }

    fun setBackgroundBankSyncEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBackgroundBankSyncEnabled(enabled)
            BankSyncWorker.setEnabled(context, enabled)
            _statusMessage.value = if (enabled) "Sync automatico ogni 6h attivato" else "Sync automatico disattivato"
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun showMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun addTransaction(
        type: TransactionType,
        amountCents: Long,
        accountId: Long,
        toAccountId: Long?,
        categoryId: Long?,
        merchant: String,
        note: String,
        timestamp: Long = System.currentTimeMillis()
    ) {
        if (amountCents <= 0L) return
        viewModelScope.launch {
            repo.recordTransaction(
                TransactionEntity(
                    type = type,
                    amountCents = amountCents,
                    accountId = accountId,
                    toAccountId = toAccountId,
                    categoryId = categoryId,
                    merchant = merchant.trim(),
                    note = note.trim(),
                    timestamp = timestamp
                )
            )
            _statusMessage.value = "Transazione registrata"
        }
    }

    fun updateTransaction(
        oldTx: TransactionEntity,
        type: TransactionType,
        amountCents: Long,
        accountId: Long,
        toAccountId: Long?,
        categoryId: Long?,
        merchant: String,
        note: String,
        timestamp: Long
    ) {
        if (amountCents <= 0L) return
        viewModelScope.launch {
            repo.updateTransaction(
                oldTx = oldTx,
                newTx = oldTx.copy(
                    type = type,
                    amountCents = amountCents,
                    accountId = accountId,
                    toAccountId = toAccountId,
                    categoryId = categoryId,
                    merchant = merchant.trim(),
                    note = note.trim(),
                    timestamp = timestamp
                )
            )
            _statusMessage.value = "Transazione aggiornata"
        }
    }

    fun deleteTransaction(tx: TransactionEntity) {
        viewModelScope.launch {
            repo.deleteTransaction(tx)
            _statusMessage.value = "Transazione eliminata"
        }
    }

    fun addAccount(
        name: String,
        type: AccountType,
        initialBalanceCents: Long,
        colorHex: Long,
        bankPackageName: String? = null,
        bankName: String? = null
    ) {
        viewModelScope.launch {
            val icon = when (type) {
                AccountType.CASH -> "wallet"
                AccountType.BANK -> "account_balance"
                AccountType.CARD -> "credit_card"
                AccountType.SAVINGS -> "savings"
            }
            repo.saveAccount(
                AccountEntity(
                    name = name.trim(),
                    type = type,
                    balanceCents = initialBalanceCents,
                    colorHex = colorHex,
                    iconName = icon,
                    bankPackageName = bankPackageName?.takeIf { it.isNotBlank() },
                    bankName = bankName?.takeIf { it.isNotBlank() }
                )
            )
            _statusMessage.value = "Conto \"$name\" aggiunto"
        }
    }

    fun updateAccount(account: AccountEntity) {
        viewModelScope.launch {
            repo.updateAccount(account)
            _statusMessage.value = "Conto aggiornato"
        }
    }

    fun deleteAccount(account: AccountEntity) {
        viewModelScope.launch {
            repo.deleteAccount(account)
            _statusMessage.value = "Conto eliminato"
        }
    }

    fun saveBudget(name: String, categoryId: Long?, limitCents: Long, period: BudgetPeriod, colorHex: Long) {
        viewModelScope.launch {
            repo.saveBudget(
                BudgetEntity(
                    name = name.trim(),
                    categoryId = categoryId,
                    limitCents = limitCents,
                    period = period,
                    colorHex = colorHex
                )
            )
            _statusMessage.value = "Budget salvato"
        }
    }

    fun deleteBudget(budget: BudgetEntity) {
        viewModelScope.launch { repo.deleteBudget(budget) }
    }

    fun savePlannedPayment(
        title: String,
        type: TransactionType,
        amountCents: Long,
        accountId: Long,
        categoryId: Long,
        frequency: PaymentFrequency,
        nextDueDate: Long,
        autoCreate: Boolean = false
    ) {
        viewModelScope.launch {
            repo.savePlannedPayment(
                PlannedPaymentEntity(
                    title = title.trim(),
                    type = type,
                    amountCents = amountCents,
                    accountId = accountId,
                    categoryId = categoryId,
                    frequency = frequency,
                    nextDueDate = nextDueDate,
                    autoCreate = autoCreate
                )
            )
            _statusMessage.value = "Pagamento pianificato salvato"
        }
    }

    fun executePlannedPayment(payment: PlannedPaymentEntity) {
        viewModelScope.launch {
            repo.executePlannedPayment(payment)
            _statusMessage.value = "\"${payment.title}\" registrato!"
        }
    }

    fun deletePlannedPayment(payment: PlannedPaymentEntity) {
        viewModelScope.launch { repo.deletePlannedPayment(payment) }
    }

    fun saveGoal(name: String, targetCents: Long, savedCents: Long, colorHex: Long) {
        viewModelScope.launch {
            repo.saveGoal(
                GoalEntity(
                    name = name.trim(),
                    targetCents = targetCents,
                    savedCents = savedCents,
                    colorHex = colorHex
                )
            )
            _statusMessage.value = "Obiettivo creato"
        }
    }

    fun addFundsToGoal(goal: GoalEntity, amountCents: Long) {
        viewModelScope.launch {
            repo.addFundsToGoal(goal, amountCents)
            _statusMessage.value = "Fondi aggiunti a ${goal.name}"
        }
    }

    fun deleteGoal(goal: GoalEntity) {
        viewModelScope.launch { repo.deleteGoal(goal) }
    }

    fun saveDebt(personName: String, type: DebtType, amountCents: Long, note: String) {
        viewModelScope.launch {
            repo.saveDebt(
                DebtEntity(
                    personName = personName.trim(),
                    type = type,
                    amountCents = amountCents,
                    note = note.trim()
                )
            )
            _statusMessage.value = "Voce registrata"
        }
    }

    fun toggleDebtSettled(debt: DebtEntity) {
        viewModelScope.launch { repo.toggleDebtSettled(debt) }
    }

    fun deleteDebt(debt: DebtEntity) {
        viewModelScope.launch { repo.deleteDebt(debt) }
    }

    fun saveCategory(name: String, type: CategoryType, iconName: String, colorHex: Long) {
        viewModelScope.launch {
            repo.saveCategory(
                CategoryEntity(
                    name = name.trim(),
                    type = type,
                    iconName = iconName,
                    colorHex = colorHex,
                    isDefault = false
                )
            )
            _statusMessage.value = "Categoria \"$name\" aggiunta"
        }
    }

    fun deleteCategory(category: CategoryEntity) {
        viewModelScope.launch {
            repo.deleteCategory(category)
            _statusMessage.value = "Categoria eliminata"
        }
    }

    fun loadEnableBankingInstitutions(context: Context, appId: String, privateKeyPem: String) {
        viewModelScope.launch {
            _isSyncingBank.value = true
            try {
                EnableBankingClient.saveCredentials(context, appId, privateKeyPem)
                _bankInstitutions.value = EnableBankingClient.fetchItalianInstitutions(appId.trim(), privateKeyPem.trim())
                _statusMessage.value = "Trovate ${_bankInstitutions.value.size} banche italiane"
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Errore connessione Enable Banking"
            } finally {
                _isSyncingBank.value = false
            }
        }
    }

    fun startEnableBankingLink(
        context: Context,
        institution: EnableBankingInstitution,
        onConsentUrl: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isSyncingBank.value = true
            try {
                val url = EnableBankingClient.createBankConsentLink(context, institution)
                onConsentUrl(url)
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Errore avvio collegamento"
            } finally {
                _isSyncingBank.value = false
            }
        }
    }

    fun completeEnableBankingAuth(context: Context, authCode: String) {
        viewModelScope.launch {
            _isSyncingBank.value = true
            try {
                val count = EnableBankingClient.completeBankAuth(context, authCode, repo)
                _statusMessage.value = if (count > 0) "Banca collegata: $count conti sincronizzati!" else "Collegamento completato"
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Errore completamento collegamento"
            } finally {
                _isSyncingBank.value = false
            }
        }
    }

    fun syncBankAccountsNow(context: Context) {
        viewModelScope.launch {
            _isSyncingBank.value = true
            try {
                val count = EnableBankingClient.syncLinkedBankAccounts(context, repo)
                _statusMessage.value = if (count > 0) "$count conti sincronizzati!" else "Nessun conto collegato"
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Errore sincronizzazione"
            } finally {
                _isSyncingBank.value = false
            }
        }
    }

    suspend fun exportCsv(): String = repo.exportTransactionsCsv()
    suspend fun exportJson(): String = repo.exportBackupJson()

    fun importCsv(csvContent: String, targetAccountId: Long) {
        viewModelScope.launch {
            val count = repo.importCsvTransactions(csvContent, targetAccountId)
            _statusMessage.value = if (count > 0) "$count transazioni importate da CSV" else "Nessuna transazione valida trovata"
        }
    }

    fun importJsonBackup(jsonContent: String) {
        viewModelScope.launch {
            runCatching { repo.importBackupJson(jsonContent) }
                .onSuccess { count ->
                    _statusMessage.value = if (count > 0) "Ripristinati $count elementi dal backup" else "Backup JSON vuoto"
                }
                .onFailure {
                    _statusMessage.value = "Errore ripristino JSON: formato non valido"
                }
        }
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            try {
                val info = AppUpdater.checkForUpdate(BuildConfig.VERSION_NAME)
                _updateInfo.value = info
                if (info == null) {
                    _statusMessage.value = "Portafoglio è già aggiornato (v${BuildConfig.VERSION_NAME})"
                }
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Errore controllo aggiornamenti"
            } finally {
                _isCheckingUpdate.value = false
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context) {
        val info = _updateInfo.value ?: return
        viewModelScope.launch {
            _isDownloadingUpdate.value = true
            try {
                AppUpdater.downloadAndInstallApk(context, info.downloadUrl)
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Errore download aggiornamento"
            } finally {
                _isDownloadingUpdate.value = false
            }
        }
    }

    class Factory(
        private val repo: WalletRepository,
        private val prefs: UserPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WalletViewModel(repo, prefs) as T
        }
    }
}

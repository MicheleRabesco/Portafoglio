package com.portafoglio.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.portafoglio.app.data.local.*
import com.portafoglio.app.data.repository.WalletRepository
import com.portafoglio.app.sync.BankSyncWorker
import com.portafoglio.app.sync.GoCardlessBankClient
import com.portafoglio.app.sync.GoCardlessInstitution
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

    private val _gcInstitutions = MutableStateFlow<List<GoCardlessInstitution>>(emptyList())
    val gcInstitutions: StateFlow<List<GoCardlessInstitution>> = _gcInstitutions.asStateFlow()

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

    fun loadGoCardlessInstitutions(context: Context, secretId: String, secretKey: String) {
        viewModelScope.launch {
            _isSyncingBank.value = true
            try {
                GoCardlessBankClient.saveCredentials(context, secretId, secretKey)
                val token = GoCardlessBankClient.obtainAccessToken(secretId.trim(), secretKey.trim())
                _gcInstitutions.value = GoCardlessBankClient.fetchItalianInstitutions(token)
                _statusMessage.value = "Trovate ${_gcInstitutions.value.size} banche italiane"
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Errore connessione GoCardless"
            } finally {
                _isSyncingBank.value = false
            }
        }
    }

    fun startGoCardlessBankLink(
        context: Context,
        institution: GoCardlessInstitution,
        onConsentUrl: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isSyncingBank.value = true
            try {
                val secretId = GoCardlessBankClient.getSecretId(context)
                val secretKey = GoCardlessBankClient.getSecretKey(context)
                val token = GoCardlessBankClient.obtainAccessToken(secretId, secretKey)
                val url = GoCardlessBankClient.createBankConsentLink(context, token, institution)
                onConsentUrl(url)
            } catch (e: Exception) {
                _statusMessage.value = e.message ?: "Errore avvio collegamento"
            } finally {
                _isSyncingBank.value = false
            }
        }
    }

    fun syncGoCardlessNow(context: Context) {
        viewModelScope.launch {
            _isSyncingBank.value = true
            try {
                val count = GoCardlessBankClient.syncLinkedBankAccounts(context, repo)
                _statusMessage.value = if (count > 0) "$count conti sincronizzati!" else "Autorizzazione banca non ancora completata"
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

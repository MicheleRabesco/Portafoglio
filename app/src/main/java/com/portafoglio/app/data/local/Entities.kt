package com.portafoglio.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class AccountType(val labelIt: String) {
    CASH("Contanti"),
    BANK("Conto Bancario"),
    CARD("Carta"),
    SAVINGS("Risparmi")
}

enum class TransactionType(val labelIt: String) {
    EXPENSE("Spesa"),
    INCOME("Entrata"),
    TRANSFER("Trasferimento")
}

enum class CategoryType {
    EXPENSE,
    INCOME
}

enum class BudgetPeriod(val labelIt: String) {
    WEEKLY("Settimanale"),
    MONTHLY("Mensile")
}

enum class PaymentFrequency(val labelIt: String) {
    WEEKLY("Ogni settimana"),
    MONTHLY("Ogni mese"),
    YEARLY("Ogni anno")
}

enum class DebtType(val labelIt: String) {
    LENT("Credito (Ho prestato)"),
    BORROWED("Debito (Ho ricevuto)")
}

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: AccountType,
    val balanceCents: Long,
    val currency: String = "EUR",
    val colorHex: Long,
    val iconName: String,
    val bankPackageName: String? = null,
    val bankName: String? = null,
    val lastSyncedAt: Long? = null,
    val includeInTotal: Boolean = true
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: CategoryType,
    val iconName: String,
    val colorHex: Long,
    val isDefault: Boolean = true
)

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["externalId"])]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: TransactionType,
    val amountCents: Long,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val note: String = "",
    val merchant: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val isAutoSynced: Boolean = false,
    val externalId: String? = null
)

@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val categoryId: Long? = null,
    val limitCents: Long,
    val period: BudgetPeriod = BudgetPeriod.MONTHLY,
    val colorHex: Long = 0xFF00BFA5
)

@Entity(tableName = "planned_payments")
data class PlannedPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val type: TransactionType,
    val amountCents: Long,
    val accountId: Long,
    val categoryId: Long,
    val frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
    val nextDueDate: Long,
    val autoCreate: Boolean = false
)

@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetCents: Long,
    val savedCents: Long = 0,
    val targetDate: Long? = null,
    val colorHex: Long = 0xFF00BFA5,
    val iconName: String = "savings"
)

@Entity(tableName = "debts")
data class DebtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val personName: String,
    val type: DebtType,
    val amountCents: Long,
    val note: String = "",
    val dueDate: Long? = null,
    val isSettled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

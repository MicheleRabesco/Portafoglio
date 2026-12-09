package com.portafoglio.app.data.repository

import androidx.room.withTransaction
import com.portafoglio.app.data.local.*
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

class WalletRepository(private val db: WalletDatabase) {

    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val transactionDao = db.transactionDao()
    private val budgetDao = db.budgetDao()
    private val plannedPaymentDao = db.plannedPaymentDao()
    private val goalDao = db.goalDao()
    private val debtDao = db.debtDao()

    val accounts: Flow<List<AccountEntity>> = accountDao.observeAll()
    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val transactions: Flow<List<TransactionEntity>> = transactionDao.observeAll()
    val budgets: Flow<List<BudgetEntity>> = budgetDao.observeAll()
    val plannedPayments: Flow<List<PlannedPaymentEntity>> = plannedPaymentDao.observeAll()
    val goals: Flow<List<GoalEntity>> = goalDao.observeAll()
    val debts: Flow<List<DebtEntity>> = debtDao.observeAll()

    suspend fun recordTransaction(tx: TransactionEntity): Long {
        return db.withTransaction {
            val id = transactionDao.insert(tx)
            applyBalanceEffect(tx, sign = 1)
            id
        }
    }

    suspend fun recordTransactionWithoutBalanceChange(tx: TransactionEntity): Long {
        return transactionDao.insert(tx)
    }

    suspend fun existsByExternalId(externalId: String): Boolean {
        return transactionDao.existsByExternalId(externalId)
    }

    suspend fun existsRecentSimilar(type: TransactionType, amountCents: Long, minTimestamp: Long): Boolean {
        return transactionDao.existsRecentSimilar(type, amountCents, minTimestamp)
    }

    suspend fun getPlannedPaymentsOnce(): List<PlannedPaymentEntity> = plannedPaymentDao.getAllOnce()

    suspend fun updateTransaction(oldTx: TransactionEntity, newTx: TransactionEntity) {
        db.withTransaction {
            applyBalanceEffect(oldTx, sign = -1)
            transactionDao.update(newTx.copy(id = oldTx.id))
            applyBalanceEffect(newTx, sign = 1)
        }
    }

    suspend fun deleteTransaction(tx: TransactionEntity) {
        db.withTransaction {
            transactionDao.delete(tx)
            applyBalanceEffect(tx, sign = -1)
        }
    }

    private suspend fun applyBalanceEffect(tx: TransactionEntity, sign: Int) {
        val amount = tx.amountCents * sign
        when (tx.type) {
            TransactionType.EXPENSE -> accountDao.adjustBalance(tx.accountId, -amount)
            TransactionType.INCOME -> accountDao.adjustBalance(tx.accountId, amount)
            TransactionType.TRANSFER -> {
                accountDao.adjustBalance(tx.accountId, -amount)
                tx.toAccountId?.let { destId ->
                    accountDao.adjustBalance(destId, amount)
                }
            }
        }
    }

    suspend fun saveAccount(account: AccountEntity): Long = accountDao.insert(account)
    suspend fun updateAccount(account: AccountEntity) = accountDao.update(account)
    suspend fun deleteAccount(account: AccountEntity) = accountDao.delete(account)

    suspend fun updateSyncedBankBalance(accountId: Long, newBalanceCents: Long) {
        accountDao.updateSyncedBalance(accountId, newBalanceCents, System.currentTimeMillis())
    }

    suspend fun updateLastSyncedAt(accountId: Long) {
        accountDao.updateLastSyncedAt(accountId, System.currentTimeMillis())
    }

    suspend fun saveCategory(category: CategoryEntity): Long = categoryDao.insert(category)
    suspend fun deleteCategory(category: CategoryEntity) = categoryDao.delete(category)

    suspend fun saveBudget(budget: BudgetEntity): Long = budgetDao.insert(budget)
    suspend fun deleteBudget(budget: BudgetEntity) = budgetDao.delete(budget)

    suspend fun savePlannedPayment(payment: PlannedPaymentEntity): Long = plannedPaymentDao.insert(payment)
    suspend fun deletePlannedPayment(payment: PlannedPaymentEntity) = plannedPaymentDao.delete(payment)

    suspend fun executePlannedPayment(payment: PlannedPaymentEntity, nowMillis: Long = System.currentTimeMillis()) {
        db.withTransaction {
            val tx = TransactionEntity(
                type = payment.type,
                amountCents = payment.amountCents,
                accountId = payment.accountId,
                categoryId = payment.categoryId,
                note = payment.title,
                merchant = payment.title,
                timestamp = nowMillis
            )
            transactionDao.insert(tx)
            applyBalanceEffect(tx, sign = 1)

            val cal = Calendar.getInstance().apply { timeInMillis = payment.nextDueDate }
            do {
                when (payment.frequency) {
                    PaymentFrequency.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                    PaymentFrequency.MONTHLY -> cal.add(Calendar.MONTH, 1)
                    PaymentFrequency.YEARLY -> cal.add(Calendar.YEAR, 1)
                }
            } while (cal.timeInMillis <= nowMillis)
            plannedPaymentDao.update(payment.copy(nextDueDate = cal.timeInMillis))
        }
    }

    suspend fun saveGoal(goal: GoalEntity): Long = goalDao.insert(goal)
    suspend fun addFundsToGoal(goal: GoalEntity, amountCents: Long) {
        goalDao.update(goal.copy(savedCents = (goal.savedCents + amountCents).coerceAtMost(goal.targetCents * 2)))
    }
    suspend fun deleteGoal(goal: GoalEntity) = goalDao.delete(goal)

    suspend fun saveDebt(debt: DebtEntity): Long = debtDao.insert(debt)
    suspend fun toggleDebtSettled(debt: DebtEntity) {
        debtDao.update(debt.copy(isSettled = !debt.isSettled))
    }
    suspend fun deleteDebt(debt: DebtEntity) = debtDao.delete(debt)

    suspend fun findAccountByBankPackage(packageName: String): AccountEntity? {
        return accountDao.getByBankPackage(packageName)
    }

    suspend fun getFirstBankOrDefaultAccount(): AccountEntity? {
        val all = accountDao.getAllOnce()
        return all.firstOrNull { it.type == AccountType.BANK || it.type == AccountType.CARD } ?: all.firstOrNull()
    }

    suspend fun findBestCategoryId(type: TransactionType, hintText: String): Long? {
        val cats = categoryDao.getAllOnce()
        val targetType = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        val filtered = cats.filter { it.type == targetType }
        val lower = hintText.lowercase()
        val matched = when {
            lower.containsAny("esselunga", "coop", "conad", "carrefour", "lidl", "aldi", "supermercat") ->
                filtered.firstOrNull { it.name.contains("Supermercato", ignoreCase = true) }
            lower.containsAny("ristorante", "pizzeria", "bar", "caffè", "mc", "deliveroo", "glovo", "just eat", "trattoria") ->
                filtered.firstOrNull { it.name.contains("Cibo", ignoreCase = true) }
            lower.containsAny("eni", "q8", "ip", "tamoil", "trenitalia", "italo", "uber", "atm", "autostrade", "benzina") ->
                filtered.firstOrNull { it.name.contains("Trasporti", ignoreCase = true) }
            lower.containsAny("netflix", "spotify", "prime", "disney", "apple", "google", "iliad", "vodafone", "tim") ->
                filtered.firstOrNull { it.name.contains("Abbonamenti", ignoreCase = true) }
            lower.containsAny("amazon", "zara", "zalando", "ikea", "mediaworld") ->
                filtered.firstOrNull { it.name.contains("Shopping", ignoreCase = true) }
            lower.containsAny("stipendio", "bonifico", "accredito", "salary") ->
                filtered.firstOrNull { it.name.contains("Stipendio", ignoreCase = true) }
            else -> null
        }
        return matched?.id ?: filtered.lastOrNull()?.id
    }

    private fun String.containsAny(vararg keywords: String): Boolean = keywords.any { this.contains(it) }

    suspend fun exportTransactionsCsv(): String {
        val txs = transactionDao.getAllOnce()
        val accs = accountDao.getAllOnce().associateBy { it.id }
        val cats = categoryDao.getAllOnce().associateBy { it.id }
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ITALY)

        val sb = StringBuilder()
        sb.appendLine("ID,Data,Tipo,ImportoEUR,Conto,ContoDestinazione,Categoria,Esercente,Nota,AutoSync")
        for (tx in txs) {
            val dateStr = sdf.format(Date(tx.timestamp))
            val amount = String.format(Locale.US, "%.2f", tx.amountCents / 100.0)
            val accName = accs[tx.accountId]?.name?.replace(",", " ") ?: ""
            val destName = tx.toAccountId?.let { accs[it]?.name?.replace(",", " ") } ?: ""
            val catName = tx.categoryId?.let { cats[it]?.name?.replace(",", " ") } ?: ""
            val merchant = tx.merchant.replace(",", " ")
            val note = tx.note.replace(",", " ")
            sb.appendLine("${tx.id},$dateStr,${tx.type.name},$amount,$accName,$destName,$catName,$merchant,$note,${tx.isAutoSynced}")
        }
        return sb.toString()
    }

    suspend fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val accArr = JSONArray()
        accountDao.getAllOnce().forEach { a ->
            accArr.put(JSONObject().apply {
                put("id", a.id)
                put("name", a.name)
                put("type", a.type.name)
                put("balanceCents", a.balanceCents)
                put("currency", a.currency)
                put("colorHex", a.colorHex)
                put("iconName", a.iconName)
                put("bankPackageName", a.bankPackageName ?: JSONObject.NULL)
                put("bankName", a.bankName ?: JSONObject.NULL)
            })
        }
        root.put("accounts", accArr)

        val txArr = JSONArray()
        transactionDao.getAllOnce().forEach { t ->
            txArr.put(JSONObject().apply {
                put("id", t.id)
                put("type", t.type.name)
                put("amountCents", t.amountCents)
                put("accountId", t.accountId)
                put("toAccountId", t.toAccountId ?: JSONObject.NULL)
                put("categoryId", t.categoryId ?: JSONObject.NULL)
                put("note", t.note)
                put("merchant", t.merchant)
                put("timestamp", t.timestamp)
                put("isAutoSynced", t.isAutoSynced)
            })
        }
        root.put("transactions", txArr)

        val budgetArr = JSONArray()
        budgetDao.getAllOnce().forEach { b ->
            budgetArr.put(JSONObject().apply {
                put("name", b.name)
                put("categoryId", b.categoryId ?: JSONObject.NULL)
                put("limitCents", b.limitCents)
                put("period", b.period.name)
                put("colorHex", b.colorHex)
            })
        }
        root.put("budgets", budgetArr)

        val goalArr = JSONArray()
        goalDao.getAllOnce().forEach { g ->
            goalArr.put(JSONObject().apply {
                put("name", g.name)
                put("targetCents", g.targetCents)
                put("savedCents", g.savedCents)
                put("targetDate", g.targetDate ?: JSONObject.NULL)
                put("colorHex", g.colorHex)
                put("iconName", g.iconName)
            })
        }
        root.put("goals", goalArr)

        val debtArr = JSONArray()
        debtDao.getAllOnce().forEach { d ->
            debtArr.put(JSONObject().apply {
                put("personName", d.personName)
                put("type", d.type.name)
                put("amountCents", d.amountCents)
                put("note", d.note)
                put("dueDate", d.dueDate ?: JSONObject.NULL)
                put("isSettled", d.isSettled)
                put("createdAt", d.createdAt)
            })
        }
        root.put("debts", debtArr)

        return root.toString(2)
    }

    suspend fun importBackupJson(jsonContent: String): Int {
        val root = JSONObject(jsonContent)
        var restored = 0
        db.withTransaction {
            val accIdMap = mutableMapOf<Long, Long>()
            val accArr = root.optJSONArray("accounts")
            if (accArr != null) {
                for (i in 0 until accArr.length()) {
                    val o = accArr.getJSONObject(i)
                    val oldId = o.optLong("id", 0L)
                    val type = runCatching { AccountType.valueOf(o.getString("type")) }.getOrDefault(AccountType.BANK)
                    val newId = accountDao.insert(
                        AccountEntity(
                            name = o.getString("name"),
                            type = type,
                            balanceCents = o.getLong("balanceCents"),
                            currency = o.optString("currency", "EUR"),
                            colorHex = o.optLong("colorHex", 0xFF00BFA5),
                            iconName = o.optString("iconName", "account_balance"),
                            bankPackageName = o.optString("bankPackageName").takeIf { it.isNotBlank() && it != "null" },
                            bankName = o.optString("bankName").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                    if (oldId > 0L) accIdMap[oldId] = newId
                    restored++
                }
            }

            val fallbackAccountId = accIdMap.values.firstOrNull() ?: accountDao.getAllOnce().firstOrNull()?.id
            val txArr = root.optJSONArray("transactions")
            if (txArr != null && fallbackAccountId != null) {
                for (i in 0 until txArr.length()) {
                    val o = txArr.getJSONObject(i)
                    val type = runCatching { TransactionType.valueOf(o.getString("type")) }.getOrDefault(TransactionType.EXPENSE)
                    val oldAccId = o.optLong("accountId", 0L)
                    val mappedAccId = accIdMap[oldAccId] ?: fallbackAccountId
                    val oldToAccId = if (o.isNull("toAccountId")) null else o.optLong("toAccountId")
                    val mappedToAccId = oldToAccId?.let { accIdMap[it] ?: it }
                    val catId = if (o.isNull("categoryId")) null else o.optLong("categoryId")
                    transactionDao.insert(
                        TransactionEntity(
                            type = type,
                            amountCents = o.getLong("amountCents"),
                            accountId = mappedAccId,
                            toAccountId = mappedToAccId,
                            categoryId = catId,
                            note = o.optString("note", ""),
                            merchant = o.optString("merchant", ""),
                            timestamp = o.optLong("timestamp", System.currentTimeMillis()),
                            isAutoSynced = o.optBoolean("isAutoSynced", false)
                        )
                    )
                    restored++
                }
            }

            val budgetArr = root.optJSONArray("budgets")
            if (budgetArr != null) {
                for (i in 0 until budgetArr.length()) {
                    val o = budgetArr.getJSONObject(i)
                    val period = runCatching { BudgetPeriod.valueOf(o.optString("period", "MONTHLY")) }.getOrDefault(BudgetPeriod.MONTHLY)
                    budgetDao.insert(
                        BudgetEntity(
                            name = o.getString("name"),
                            categoryId = if (o.isNull("categoryId")) null else o.optLong("categoryId"),
                            limitCents = o.getLong("limitCents"),
                            period = period,
                            colorHex = o.optLong("colorHex", 0xFF00BFA5)
                        )
                    )
                    restored++
                }
            }

            val goalArr = root.optJSONArray("goals")
            if (goalArr != null) {
                for (i in 0 until goalArr.length()) {
                    val o = goalArr.getJSONObject(i)
                    goalDao.insert(
                        GoalEntity(
                            name = o.getString("name"),
                            targetCents = o.getLong("targetCents"),
                            savedCents = o.optLong("savedCents", 0L),
                            targetDate = if (o.isNull("targetDate")) null else o.optLong("targetDate"),
                            colorHex = o.optLong("colorHex", 0xFF00BFA5),
                            iconName = o.optString("iconName", "savings")
                        )
                    )
                    restored++
                }
            }

            val debtArr = root.optJSONArray("debts")
            if (debtArr != null) {
                for (i in 0 until debtArr.length()) {
                    val o = debtArr.getJSONObject(i)
                    val type = runCatching { DebtType.valueOf(o.optString("type", "LENT")) }.getOrDefault(DebtType.LENT)
                    debtDao.insert(
                        DebtEntity(
                            personName = o.getString("personName"),
                            type = type,
                            amountCents = o.getLong("amountCents"),
                            note = o.optString("note", ""),
                            dueDate = if (o.isNull("dueDate")) null else o.optLong("dueDate"),
                            isSettled = o.optBoolean("isSettled", false),
                            createdAt = o.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                    restored++
                }
            }
        }
        return restored
    }

    suspend fun importCsvTransactions(csvContent: String, targetAccountId: Long): Int {
        var imported = 0
        val lines = csvContent.lines().filter { it.isNotBlank() }
        if (lines.size <= 1) return 0
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.ITALY)

        db.withTransaction {
            val delimiter = if (lines.first().contains(';')) ';' else ','
            for (line in lines.drop(1)) {
                val cols = line.split(delimiter)
                if (cols.size < 4) continue
                val amountRaw = cols.getOrNull(3)?.trim()?.replace(",", ".")?.toDoubleOrNull() ?: continue
                val amountCents = kotlin.math.abs(kotlin.math.round(amountRaw * 100.0).toLong())
                if (amountCents == 0L) continue

                val typeStr = cols.getOrNull(2)?.trim()?.uppercase() ?: "EXPENSE"
                val type = when {
                    typeStr.contains("INCOME") || typeStr.contains("ENTRAT") || amountRaw > 0 && typeStr.isEmpty() -> TransactionType.INCOME
                    else -> TransactionType.EXPENSE
                }
                val merchant = cols.getOrNull(7)?.trim() ?: cols.getOrNull(4)?.trim() ?: "Import CSV"
                val note = cols.getOrNull(8)?.trim() ?: ""
                val ts = runCatching { sdf.parse(cols[1].trim().take(10))?.time }.getOrNull() ?: System.currentTimeMillis()
                val catId = findBestCategoryId(type, "$merchant $note")

                val tx = TransactionEntity(
                    type = type,
                    amountCents = amountCents,
                    accountId = targetAccountId,
                    categoryId = catId,
                    merchant = merchant,
                    note = note,
                    timestamp = ts
                )
                transactionDao.insert(tx)
                applyBalanceEffect(tx, 1)
                imported++
            }
        }
        return imported
    }
}

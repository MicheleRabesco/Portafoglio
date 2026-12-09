package com.portafoglio.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portafoglio.app.data.local.*
import com.portafoglio.app.ui.WalletViewModel
import com.portafoglio.app.ui.components.formatEuro
import com.portafoglio.app.ui.components.formatShortDate
import com.portafoglio.app.ui.components.parseEuroInputToCents
import com.portafoglio.app.ui.theme.ExpenseRed
import com.portafoglio.app.ui.theme.IncomeGreen
import com.portafoglio.app.ui.theme.WalletTeal
import com.portafoglio.app.ui.theme.WarningAmber
import java.util.Calendar

@Composable
fun PlanningScreen(viewModel: WalletViewModel) {
    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf("Budget", "Pianificati", "Obiettivi & Debiti")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Text(
            "Pianificazione",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )

        TabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title, fontSize = 13.sp, maxLines = 1) }
                )
            }
        }

        when (selectedTab) {
            0 -> BudgetsTab(viewModel)
            1 -> PlannedPaymentsTab(viewModel)
            2 -> GoalsAndDebtsTab(viewModel)
        }
    }
}

@Composable
private fun BudgetsTab(viewModel: WalletViewModel) {
    val budgets by viewModel.budgets.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val categories by viewModel.categories.collectAsState()
    var showAddBudget by remember { mutableStateOf(false) }

    val monthStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val weekStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(
                onClick = { showAddBudget = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Nuovo Budget")
            }
        }

        items(budgets, key = { it.id }) { budget ->
            val periodStart = if (budget.period == BudgetPeriod.WEEKLY) weekStart else monthStart
            val spent = transactions
                .filter {
                    it.type == TransactionType.EXPENSE &&
                        it.timestamp >= periodStart &&
                        (budget.categoryId == null || it.categoryId == budget.categoryId)
                }
                .sumOf { it.amountCents }
            val progress = (spent.toFloat() / budget.limitCents.coerceAtLeast(1L)).coerceIn(0f, 1f)
            val barColor = when {
                progress >= 0.95f -> ExpenseRed
                progress >= 0.75f -> WarningAmber
                else -> Color(budget.colorHex)
            }
            val remaining = budget.limitCents - spent

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(budget.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                budget.period.labelIt,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.deleteBudget(budget) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Elimina", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(9.dp)
                            .clip(RoundedCornerShape(5.dp)),
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Speso: ${formatEuro(spent)}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (remaining >= 0) "Rimangono ${formatEuro(remaining)}" else "Sforato di ${formatEuro(-remaining)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (remaining >= 0) WalletTeal else ExpenseRed,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showAddBudget) {
        var name by remember { mutableStateOf("") }
        var limitText by remember { mutableStateOf("") }
        var selectedPeriod by remember { mutableStateOf(BudgetPeriod.MONTHLY) }
        val expenseCats = categories.filter { it.type == CategoryType.EXPENSE }
        var selectedCatId by remember { mutableStateOf<Long?>(null) }

        AlertDialog(
            onDismissRequest = { showAddBudget = false },
            title = { Text("Crea Budget") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome (es. Spesa)") }, singleLine = true)
                    OutlinedTextField(
                        value = limitText,
                        onValueChange = { limitText = it },
                        label = { Text("Limite (€)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    Text("Periodo:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BudgetPeriod.entries.forEach { period ->
                            FilterChip(
                                selected = selectedPeriod == period,
                                onClick = { selectedPeriod = period },
                                label = { Text(period.labelIt, fontSize = 12.sp) }
                            )
                        }
                    }
                    Text("Categoria (opzionale):", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = selectedCatId == null, onClick = { selectedCatId = null }, label = { Text("Tutte", fontSize = 11.sp) })
                        expenseCats.take(3).forEach { c ->
                            FilterChip(
                                selected = selectedCatId == c.id,
                                onClick = { selectedCatId = c.id },
                                label = { Text(c.name.split(" ").first(), fontSize = 11.sp) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cents = parseEuroInputToCents(limitText)
                    if (name.isNotBlank() && cents > 0) {
                        viewModel.saveBudget(name, selectedCatId, cents, selectedPeriod, 0xFF00BFA5L)
                        showAddBudget = false
                    }
                }) { Text("Salva") }
            },
            dismissButton = { TextButton(onClick = { showAddBudget = false }) { Text("Annulla") } }
        )
    }
}

@Composable
private fun PlannedPaymentsTab(viewModel: WalletViewModel) {
    val payments by viewModel.plannedPayments.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val categories by viewModel.categories.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.EventRepeat, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Nuovo Pagamento Ricorrente")
            }
        }

        items(payments, key = { it.id }) { payment ->
            val color = if (payment.type == TransactionType.INCOME) IncomeGreen else ExpenseRed
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(payment.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${payment.frequency.labelIt} • Prossimo: ${formatShortDate(payment.nextDueDate)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            formatEuro(payment.amountCents),
                            style = MaterialTheme.typography.titleMedium,
                            color = color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    FilledTonalButton(onClick = { viewModel.executePlannedPayment(payment) }) {
                        Text("Registra", fontSize = 12.sp)
                    }
                    IconButton(onClick = { viewModel.deletePlannedPayment(payment) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Elimina")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var amountText by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(TransactionType.EXPENSE) }
        var frequency by remember { mutableStateOf(PaymentFrequency.MONTHLY) }
        var selectedAccId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id ?: 0L) }
        val relevantCats = remember(categories, type) {
            val target = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
            categories.filter { it.type == target }
        }
        var selectedCatId by remember(relevantCats) { mutableStateOf(relevantCats.firstOrNull()?.id ?: 1L) }
        var autoCreate by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Nuovo Pagamento Pianificato") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Titolo (es. Netflix, Affitto)") }, singleLine = true)
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Importo (€)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == TransactionType.EXPENSE, onClick = { type = TransactionType.EXPENSE }, label = { Text("Spesa") })
                        FilterChip(selected = type == TransactionType.INCOME, onClick = { type = TransactionType.INCOME }, label = { Text("Entrata") })
                    }
                    Text("Frequenza:", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaymentFrequency.entries.forEach { freq ->
                            FilterChip(
                                selected = frequency == freq,
                                onClick = { frequency = freq },
                                label = { Text(freq.labelIt.removePrefix("Ogni ").replaceFirstChar { it.uppercase() }, fontSize = 11.sp) }
                            )
                        }
                    }
                    if (accounts.isNotEmpty()) {
                        Text("Conto:", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            accounts.take(3).forEach { acc ->
                                FilterChip(
                                    selected = selectedAccId == acc.id,
                                    onClick = { selectedAccId = acc.id },
                                    label = { Text(acc.name, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    if (relevantCats.isNotEmpty()) {
                        Text("Categoria:", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            relevantCats.take(3).forEach { cat ->
                                FilterChip(
                                    selected = selectedCatId == cat.id,
                                    onClick = { selectedCatId = cat.id },
                                    label = { Text(cat.name.split(" ").first(), fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Registra automaticamente", fontSize = 13.sp)
                        Switch(checked = autoCreate, onCheckedChange = { autoCreate = it })
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = accounts.isNotEmpty(),
                    onClick = {
                        val cents = parseEuroInputToCents(amountText)
                        if (title.isNotBlank() && cents > 0 && selectedAccId > 0L) {
                            viewModel.savePlannedPayment(
                                title = title,
                                type = type,
                                amountCents = cents,
                                accountId = selectedAccId,
                                categoryId = selectedCatId,
                                frequency = frequency,
                                nextDueDate = System.currentTimeMillis() + 7 * 86_400_000L,
                                autoCreate = autoCreate
                            )
                            showAddDialog = false
                        }
                    }
                ) { Text("Salva") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Annulla") } }
        )
    }
}

@Composable
private fun GoalsAndDebtsTab(viewModel: WalletViewModel) {
    val goals by viewModel.goals.collectAsState()
    val debts by viewModel.debts.collectAsState()
    var showAddGoal by remember { mutableStateOf(false) }
    var goalForFunds by remember { mutableStateOf<GoalEntity?>(null) }
    var showAddDebt by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Obiettivi di Risparmio", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { showAddGoal = true }) { Text("+ Aggiungi") }
            }
        }

        items(goals, key = { "goal_${it.id}" }) { goal ->
            val progress = (goal.savedCents.toFloat() / goal.targetCents.coerceAtLeast(1L)).coerceIn(0f, 1f)
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(goal.name, style = MaterialTheme.typography.titleMedium)
                        Row {
                            TextButton(onClick = { goalForFunds = goal }) {
                                Text("+ Fondi")
                            }
                            IconButton(onClick = { viewModel.deleteGoal(goal) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Elimina")
                            }
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = Color(goal.colorHex),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${formatEuro(goal.savedCents)} / ${formatEuro(goal.targetCents)} (${(progress * 100).toInt()}%)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Debiti & Crediti", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { showAddDebt = true }) { Text("+ Aggiungi") }
            }
        }

        items(debts, key = { "debt_${it.id}" }) { debt ->
            val color = if (debt.type == DebtType.LENT) IncomeGreen else ExpenseRed
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            debt.personName,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (debt.isSettled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "${debt.type.labelIt}${if (debt.note.isNotBlank()) " • ${debt.note}" else ""}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            formatEuro(debt.amountCents),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (debt.isSettled) MaterialTheme.colorScheme.onSurfaceVariant else color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    FilledTonalButton(onClick = { viewModel.toggleDebtSettled(debt) }) {
                        Text(if (debt.isSettled) "Saldato ✓" else "Salda", fontSize = 12.sp)
                    }
                    IconButton(onClick = { viewModel.deleteDebt(debt) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Elimina")
                    }
                }
            }
        }
        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showAddGoal) {
        var name by remember { mutableStateOf("") }
        var targetText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddGoal = false },
            title = { Text("Nuovo Obiettivo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome obiettivo") }, singleLine = true)
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = { targetText = it },
                        label = { Text("Importo target (€)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cents = parseEuroInputToCents(targetText)
                    if (name.isNotBlank() && cents > 0) {
                        viewModel.saveGoal(name, cents, 0L, 0xFF00BFA5L)
                        showAddGoal = false
                    }
                }) { Text("Salva") }
            },
            dismissButton = { TextButton(onClick = { showAddGoal = false }) { Text("Annulla") } }
        )
    }

    goalForFunds?.let { goal ->
        var amountText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { goalForFunds = null },
            title = { Text("Aggiungi fondi a ${goal.name}") },
            text = {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Importo (€)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cents = parseEuroInputToCents(amountText)
                    if (cents > 0) {
                        viewModel.addFundsToGoal(goal, cents)
                        goalForFunds = null
                    }
                }) { Text("Aggiungi") }
            },
            dismissButton = { TextButton(onClick = { goalForFunds = null }) { Text("Annulla") } }
        )
    }

    if (showAddDebt) {
        var person by remember { mutableStateOf("") }
        var amountText by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(DebtType.LENT) }
        AlertDialog(
            onDismissRequest = { showAddDebt = false },
            title = { Text("Nuovo Credito / Debito") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = person, onValueChange = { person = it }, label = { Text("Persona") }, singleLine = true)
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Importo (€)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Nota") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = type == DebtType.LENT, onClick = { type = DebtType.LENT }, label = { Text("Ho prestato") })
                        FilterChip(selected = type == DebtType.BORROWED, onClick = { type = DebtType.BORROWED }, label = { Text("Devo") })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cents = parseEuroInputToCents(amountText)
                    if (person.isNotBlank() && cents > 0) {
                        viewModel.saveDebt(person, type, cents, note)
                        showAddDebt = false
                    }
                }) { Text("Salva") }
            },
            dismissButton = { TextButton(onClick = { showAddDebt = false }) { Text("Annulla") } }
        )
    }
}

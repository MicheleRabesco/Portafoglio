package com.portafoglio.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portafoglio.app.data.local.*
import com.portafoglio.app.sync.BankNotificationParser
import com.portafoglio.app.ui.WalletViewModel
import com.portafoglio.app.ui.components.*
import com.portafoglio.app.ui.theme.*
import java.util.Calendar
import java.util.Locale

@Composable
fun HomeScreen(
    viewModel: WalletViewModel,
    onNavigateToBanks: () -> Unit,
    onEditTransaction: (TransactionEntity) -> Unit
) {
    val accounts by viewModel.accounts.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val hideBalances by viewModel.hideBalances.collectAsState()

    var showAccountDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<AccountEntity?>(null) }
    var selectedAccountFilterId by remember { mutableStateOf<Long?>(null) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }

    val totalBalanceCents = remember(accounts) {
        accounts.filter { it.includeInTotal }.sumOf { it.balanceCents }
    }

    val monthStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val monthIncome = remember(transactions, monthStart) {
        transactions.filter { it.timestamp >= monthStart && it.type == TransactionType.INCOME }
            .sumOf { it.amountCents }
    }
    val monthExpense = remember(transactions, monthStart) {
        transactions.filter { it.timestamp >= monthStart && it.type == TransactionType.EXPENSE }
            .sumOf { it.amountCents }
    }

    val filteredTransactions = remember(transactions, selectedAccountFilterId, searchQuery) {
        transactions.filter { tx ->
            val matchesAcc = selectedAccountFilterId == null ||
                tx.accountId == selectedAccountFilterId ||
                tx.toAccountId == selectedAccountFilterId
            val matchesQuery = searchQuery.isBlank() ||
                tx.merchant.contains(searchQuery, ignoreCase = true) ||
                tx.note.contains(searchQuery, ignoreCase = true) ||
                (tx.categoryId?.let { categoryMap[it]?.name?.contains(searchQuery, ignoreCase = true) } == true)
            matchesAcc && matchesQuery
        }
    }

    val groupedTransactions = remember(filteredTransactions) {
        filteredTransactions.take(60).groupBy { formatDateHeader(it.timestamp) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        // Header Saldo Totale
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(colors = listOf(WalletTealDark, WalletTeal))
                    )
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Portafoglio",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Row {
                            IconButton(onClick = { searchVisible = !searchVisible }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Cerca", tint = Color.White)
                            }
                            IconButton(onClick = { viewModel.toggleHideBalances() }) {
                                Icon(
                                    imageVector = if (hideBalances) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Nascondi saldo",
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    Text(
                        text = "Saldo Totale",
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = if (hideBalances) "€ ••••••" else formatEuro(totalBalanceCents),
                        color = Color.White,
                        style = MaterialTheme.typography.headlineLarge
                    )
                }
            }
        }

        if (searchVisible) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Cerca esercente, categoria o nota...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Pulisci")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        // Empty state se non ci sono ancora conti reali
        if (accounts.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            tint = WalletTeal,
                            modifier = Modifier.size(44.dp)
                        )
                        Text("Benvenuto in Portafoglio", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Crea il tuo primo conto (contanti, carta o banca) oppure collega la tua banca per iniziare.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = {
                                editingAccount = null
                                showAccountDialog = true
                            }) {
                                Text("Crea Conto")
                            }
                            OutlinedButton(onClick = onNavigateToBanks) {
                                Text("Collega Banca")
                            }
                        }
                    }
                }
            }
        } else {
            // Carosello Conti
            item {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("I tuoi Conti", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = {
                            editingAccount = null
                            showAccountDialog = true
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Nuovo")
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(accounts, key = { it.id }) { account ->
                            val isSelected = selectedAccountFilterId == account.id
                            val monthStart = remember {
                                java.util.Calendar.getInstance().apply {
                                    set(java.util.Calendar.DAY_OF_MONTH, 1)
                                    set(java.util.Calendar.HOUR_OF_DAY, 0)
                                    set(java.util.Calendar.MINUTE, 0)
                                    set(java.util.Calendar.SECOND, 0)
                                    set(java.util.Calendar.MILLISECOND, 0)
                                }.timeInMillis
                            }
                            val acctMonthInc = remember(transactions, account.id) {
                                transactions.filter { it.accountId == account.id && it.timestamp >= monthStart && it.type == TransactionType.INCOME }
                                    .sumOf { it.amountCents }
                            }
                            val acctMonthExp = remember(transactions, account.id) {
                                transactions.filter { it.accountId == account.id && it.timestamp >= monthStart && it.type == TransactionType.EXPENSE }
                                    .sumOf { it.amountCents }
                            }
                            AccountCard(
                                account = account,
                                monthIncomeCents = acctMonthInc,
                                monthExpenseCents = acctMonthExp,
                                hideBalance = hideBalances,
                                isSelected = isSelected,
                                onClick = {
                                    selectedAccountFilterId = if (isSelected) null else account.id
                                },
                                onEdit = {
                                    editingAccount = account
                                    showAccountDialog = true
                                }
                            )
                        }
                    }
                }
            }

            // Cash Flow Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Flusso del Mese", style = MaterialTheme.typography.titleMedium)
                            val net = monthIncome - monthExpense
                            Text(
                                text = if (hideBalances) "•••" else formatEuro(net, showPlusSign = true),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (net >= 0) IncomeGreen else ExpenseRed
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Entrate", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    if (hideBalances) "€ •••" else formatEuro(monthIncome),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = IncomeGreen
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Spese", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    if (hideBalances) "€ •••" else formatEuro(monthExpense),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ExpenseRed
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        val totalFlow = (monthIncome + monthExpense).coerceAtLeast(1L)
                        val incomeRatio = (monthIncome.toFloat() / totalFlow.toFloat()).coerceIn(0f, 1f)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (monthExpense > 0) ExpenseRed.copy(alpha = 0.85f) else MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            if (incomeRatio > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(incomeRatio)
                                        .background(IncomeGreen)
                                )
                            }
                        }
                    }
                }
            }

            // Movimenti header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedAccountFilterId != null) {
                            "Movimenti: ${accountMap[selectedAccountFilterId]?.name ?: ""}"
                        } else "Movimenti",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (selectedAccountFilterId != null) {
                        TextButton(onClick = { selectedAccountFilterId = null }) {
                            Text("Mostra tutti")
                        }
                    }
                }
            }

            if (filteredTransactions.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Nessuna transazione. Tocca + per aggiungerne una.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                groupedTransactions.forEach { (dateHeader, txs) ->
                    item(key = "header_$dateHeader") {
                        Text(
                            text = dateHeader,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    items(txs, key = { it.id }) { tx ->
                        TransactionRow(
                            tx = tx,
                            category = tx.categoryId?.let { categoryMap[it] },
                            account = accountMap[tx.accountId],
                            toAccount = tx.toAccountId?.let { accountMap[it] },
                            hideBalance = hideBalances,
                            onClick = { onEditTransaction(tx) }
                        )
                    }
                }
            }
        }
    }

    if (showAccountDialog) {
        AccountEditorDialog(
            existing = editingAccount,
            onDismiss = { showAccountDialog = false },
            onSave = { name, type, balanceCents, colorHex, bankPkg ->
                val cur = editingAccount
                if (cur == null) {
                    viewModel.addAccount(name, type, balanceCents, colorHex, bankPkg)
                } else {
                    viewModel.updateAccount(
                        cur.copy(
                            name = name.trim(),
                            type = type,
                            balanceCents = balanceCents,
                            colorHex = colorHex,
                            bankPackageName = bankPkg?.takeIf { it.isNotBlank() }
                        )
                    )
                }
                showAccountDialog = false
            },
            onDelete = editingAccount?.let { acc ->
                {
                    viewModel.deleteAccount(acc)
                    if (selectedAccountFilterId == acc.id) selectedAccountFilterId = null
                    showAccountDialog = false
                }
            }
        )
    }
}

@Composable
private fun AccountCard(
    account: AccountEntity,
    monthIncomeCents: Long,
    monthExpenseCents: Long,
    hideBalance: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val accent = Color(account.colorHex)
    Card(
        modifier = Modifier
            .width(184.dp)
            .height(126.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        border = if (isSelected) BorderStroke(2.dp, WalletTeal) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconForName(account.iconName),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (account.bankPackageName != null) {
                        Icon(
                            Icons.Rounded.Sync,
                            contentDescription = "Collegato",
                            tint = WalletTeal,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Modifica conto",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onEdit() }
                    )
                }
            }
            Column {
                Text(
                    text = account.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (hideBalance) "€ ••••" else formatEuro(account.balanceCents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = if (hideBalance) "+••••  -••••" else "+${formatEuro(monthIncomeCents)}  -${formatEuro(monthExpenseCents)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TransactionRow(
    tx: TransactionEntity,
    category: CategoryEntity?,
    account: AccountEntity?,
    toAccount: AccountEntity?,
    hideBalance: Boolean,
    onClick: () -> Unit
) {
    val iconColor = when (tx.type) {
        TransactionType.TRANSFER -> TransferBlue
        else -> category?.let { Color(it.colorHex) } ?: WalletTeal
    }
    val icon = when (tx.type) {
        TransactionType.TRANSFER -> Icons.Rounded.SwapHoriz
        else -> iconForName(category?.iconName ?: "category")
    }
    val title = when {
        tx.type == TransactionType.TRANSFER -> "Trasferimento → ${toAccount?.name ?: "Conto"}"
        tx.merchant.isNotBlank() -> tx.merchant
        tx.note.isNotBlank() -> tx.note
        else -> category?.name ?: tx.type.labelIt
    }
    val amountColor = when (tx.type) {
        TransactionType.INCOME -> IncomeGreen
        TransactionType.EXPENSE -> ExpenseRed
        TransactionType.TRANSFER -> TransferBlue
    }
    val amountText = when {
        hideBalance -> "€ •••"
        tx.type == TransactionType.INCOME -> "+${formatEuro(tx.amountCents)}"
        tx.type == TransactionType.EXPENSE -> "-${formatEuro(tx.amountCents)}"
        else -> formatEuro(tx.amountCents)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tx.isAutoSynced) {
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Rounded.Bolt, contentDescription = "Auto-sync", tint = WalletTeal, modifier = Modifier.size(14.dp))
                    }
                }
                Text(
                    text = buildString {
                        append(account?.name ?: "Conto")
                        if (category != null && tx.type != TransactionType.TRANSFER) append(" • ${category.name}")
                        append(" • ${formatTime(tx.timestamp)}")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = amountText,
                style = MaterialTheme.typography.titleMedium,
                color = amountColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AccountEditorDialog(
    existing: AccountEntity?,
    onDismiss: () -> Unit,
    onSave: (String, AccountType, Long, Long, String?) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var balanceText by remember {
        mutableStateOf(
            existing?.let { String.format(Locale.US, "%.2f", it.balanceCents / 100.0) } ?: "0.00"
        )
    }
    var selectedType by remember { mutableStateOf(existing?.type ?: AccountType.BANK) }
    val colors = listOf(0xFF00BFA5L, 0xFF1E88E5L, 0xFF8E24AAL, 0xFF263238L, 0xFFFF7043L)
    var selectedColor by remember { mutableStateOf(existing?.colorHex ?: colors[1]) }
    var bankPackage by remember { mutableStateOf(existing?.bankPackageName ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (existing == null) "Nuovo Conto" else "Modifica Conto")
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Elimina", tint = ExpenseRed)
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nome conto (es. Intesa, Contanti)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text("Saldo attuale (€)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AccountType.entries) { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.labelIt.split(" ").first(), fontSize = 11.sp) }
                        )
                    }
                }
                OutlinedTextField(
                    value = bankPackage,
                    onValueChange = { bankPackage = it },
                    label = { Text("Package app banca (opzionale)") },
                    placeholder = { Text("es. com.revolut.revolut") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(BankNotificationParser.supportedBankApps.take(6)) { b ->
                        AssistChip(
                            onClick = {
                                bankPackage = b.packageName
                                if (name.isBlank()) name = b.displayName
                            },
                            label = { Text(b.displayName, fontSize = 11.sp) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    colors.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .clickable { selectedColor = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selectedColor == hex) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cents = parseEuroInputToCents(balanceText)
                    if (name.isNotBlank()) onSave(name, selectedType, cents, selectedColor, bankPackage)
                }
            ) { Text("Salva") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annulla") }
        }
    )
}

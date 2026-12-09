package com.portafoglio.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portafoglio.app.data.local.*
import com.portafoglio.app.ui.WalletViewModel
import com.portafoglio.app.ui.components.formatDateHeader
import com.portafoglio.app.ui.components.iconForName
import com.portafoglio.app.ui.components.parseEuroInputToCents
import com.portafoglio.app.ui.theme.ExpenseRed
import com.portafoglio.app.ui.theme.IncomeGreen
import com.portafoglio.app.ui.theme.TransferBlue
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionSheet(
    viewModel: WalletViewModel,
    editingTransaction: TransactionEntity? = null,
    onDismiss: () -> Unit
) {
    val accounts by viewModel.accounts.collectAsState()
    val categories by viewModel.categories.collectAsState()

    var txType by remember(editingTransaction) {
        mutableStateOf(editingTransaction?.type ?: TransactionType.EXPENSE)
    }
    var amountText by remember(editingTransaction) {
        mutableStateOf(
            editingTransaction?.let {
                String.format(Locale.US, "%.2f", it.amountCents / 100.0)
            } ?: ""
        )
    }
    var selectedAccountId by remember(accounts, editingTransaction) {
        mutableStateOf(editingTransaction?.accountId ?: accounts.firstOrNull()?.id ?: 0L)
    }
    var selectedToAccountId by remember(accounts, editingTransaction) {
        mutableStateOf(
            editingTransaction?.toAccountId
                ?: accounts.firstOrNull { it.id != (editingTransaction?.accountId ?: accounts.firstOrNull()?.id) }?.id
        )
    }

    val filteredCategories = remember(categories, txType) {
        val target = if (txType == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        categories.filter { it.type == target }
    }
    var selectedCategoryId by remember(filteredCategories, editingTransaction) {
        mutableStateOf(
            editingTransaction?.categoryId?.takeIf { id -> filteredCategories.any { it.id == id } }
                ?: filteredCategories.firstOrNull()?.id
        )
    }
    var merchant by remember(editingTransaction) { mutableStateOf(editingTransaction?.merchant ?: "") }
    var note by remember(editingTransaction) { mutableStateOf(editingTransaction?.note ?: "") }
    var timestamp by remember(editingTransaction) {
        mutableStateOf(editingTransaction?.timestamp ?: System.currentTimeMillis())
    }
    var showDatePicker by remember { mutableStateOf(false) }

    val accentColor = when (txType) {
        TransactionType.EXPENSE -> ExpenseRed
        TransactionType.INCOME -> IncomeGreen
        TransactionType.TRANSFER -> TransferBlue
    }

    val parsedCents = parseEuroInputToCents(amountText)
    val canSave = parsedCents > 0L && selectedAccountId > 0L &&
        (txType != TransactionType.TRANSFER || (selectedToAccountId != null && selectedToAccountId != selectedAccountId))

    LaunchedEffect(selectedAccountId, accounts) {
        if (selectedToAccountId == selectedAccountId || accounts.none { it.id == selectedToAccountId }) {
            selectedToAccountId = accounts.firstOrNull { it.id != selectedAccountId }?.id
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (editingTransaction == null) "Nuova Transazione" else "Modifica Transazione",
                    style = MaterialTheme.typography.titleLarge
                )
                Row {
                    if (editingTransaction != null) {
                        IconButton(onClick = {
                            viewModel.deleteTransaction(editingTransaction)
                            onDismiss()
                        }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Elimina", tint = ExpenseRed)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Chiudi")
                    }
                }
            }

            if (accounts.isEmpty()) {
                Text(
                    "Crea prima almeno un conto nella schermata Home per registrare una transazione.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // Segmented Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TransactionType.entries.forEach { type ->
                        val selected = txType == type
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
                                .clickable { txType = type }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = type.labelIt,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                // Importo + Data
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Importo (€)") },
                        placeholder = { Text("0,00") },
                        prefix = { Text("€ ", fontWeight = FontWeight.Bold, color = accentColor, fontSize = 20.sp) },
                        textStyle = LocalTextStyle.current.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = accentColor),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                    ) {
                        Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(formatDateHeader(timestamp), fontSize = 12.sp)
                    }
                }

                // Conto origine
                Text(
                    if (txType == TransactionType.TRANSFER) "Da Conto" else "Conto",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(accounts) { acc ->
                        FilterChip(
                            selected = selectedAccountId == acc.id,
                            onClick = { selectedAccountId = acc.id },
                            label = { Text(acc.name) }
                        )
                    }
                }

                if (txType == TransactionType.TRANSFER) {
                    Text(
                        "A Conto",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(accounts.filter { it.id != selectedAccountId }) { acc ->
                            FilterChip(
                                selected = selectedToAccountId == acc.id,
                                onClick = { selectedToAccountId = acc.id },
                                label = { Text(acc.name) }
                            )
                        }
                    }
                } else {
                    Text(
                        "Categoria",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 168.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredCategories) { cat ->
                            val isSelected = selectedCategoryId == cat.id
                            val catColor = Color(cat.colorHex)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) catColor.copy(alpha = 0.16f) else Color.Transparent)
                                    .clickable { selectedCategoryId = cat.id }
                                    .padding(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(if (isSelected) catColor else catColor.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        iconForName(cat.iconName),
                                        contentDescription = null,
                                        tint = if (isSelected) Color.White else catColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = cat.name,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it },
                        label = { Text("Esercente / Titolo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("Nota") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Button(
                    onClick = {
                        if (editingTransaction == null) {
                            viewModel.addTransaction(
                                type = txType,
                                amountCents = parsedCents,
                                accountId = selectedAccountId,
                                toAccountId = if (txType == TransactionType.TRANSFER) selectedToAccountId else null,
                                categoryId = if (txType == TransactionType.TRANSFER) null else selectedCategoryId,
                                merchant = merchant,
                                note = note,
                                timestamp = timestamp
                            )
                        } else {
                            viewModel.updateTransaction(
                                oldTx = editingTransaction,
                                type = txType,
                                amountCents = parsedCents,
                                accountId = selectedAccountId,
                                toAccountId = if (txType == TransactionType.TRANSFER) selectedToAccountId else null,
                                categoryId = if (txType == TransactionType.TRANSFER) null else selectedCategoryId,
                                merchant = merchant,
                                note = note,
                                timestamp = timestamp
                            )
                        }
                        onDismiss()
                    },
                    enabled = canSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (editingTransaction == null) "Salva" else "Aggiorna", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = timestamp)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { timestamp = it }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Annulla") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

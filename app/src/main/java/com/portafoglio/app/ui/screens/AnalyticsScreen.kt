package com.portafoglio.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.portafoglio.app.data.local.CategoryEntity
import com.portafoglio.app.data.local.TransactionEntity
import com.portafoglio.app.data.local.TransactionType
import com.portafoglio.app.ui.WalletViewModel
import com.portafoglio.app.ui.components.formatEuro
import com.portafoglio.app.ui.theme.ExpenseRed
import com.portafoglio.app.ui.theme.IncomeGreen
import com.portafoglio.app.ui.theme.WalletTeal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private enum class AnalyticsPeriod(val label: String, val daysBack: Int?) {
    WEEK("7 Giorni", 7),
    MONTH("30 Giorni", 30),
    YEAR("Anno", 365),
    ALL("Tutto", null)
}

private data class CategorySlice(
    val category: CategoryEntity?,
    val name: String,
    val amountCents: Long,
    val color: Color,
    val percentage: Float
)

data class MonthlyTrendPoint(
    val label: String,
    val incomeCents: Long,
    val expenseCents: Long
)

fun computeMonthlyTrend(
    transactions: List<TransactionEntity>,
    monthsCount: Int = 6,
    nowMillis: Long = System.currentTimeMillis()
): List<MonthlyTrendPoint> {
    val sdf = SimpleDateFormat("MMM", Locale.ITALIAN)
    val result = mutableListOf<MonthlyTrendPoint>()
    for (offset in (monthsCount - 1) downTo 0) {
        val startCal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -offset)
        }
        val endCal = (startCal.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        val startMs = startCal.timeInMillis
        val endMs = endCal.timeInMillis

        val monthTxs = transactions.filter { it.timestamp in startMs until endMs }
        val income = monthTxs.filter { it.type == TransactionType.INCOME }.sumOf { it.amountCents }
        val expense = monthTxs.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountCents }
        val label = sdf.format(Date(startMs)).replaceFirstChar { it.uppercase() }
        result.add(MonthlyTrendPoint(label = label, incomeCents = income, expenseCents = expense))
    }
    return result
}

@Composable
fun AnalyticsScreen(viewModel: WalletViewModel) {
    val transactions by viewModel.transactions.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val hideBalances by viewModel.hideBalances.collectAsState()

    var selectedPeriod by remember { mutableStateOf(AnalyticsPeriod.MONTH) }
    var chartType by remember { mutableStateOf(TransactionType.EXPENSE) }
    val categoryMap = remember(categories) { categories.associateBy { it.id } }

    val filteredTxs = remember(transactions, selectedPeriod) {
        val days = selectedPeriod.daysBack
        if (days == null) transactions
        else {
            val cutoff = System.currentTimeMillis() - days * 86_400_000L
            transactions.filter { it.timestamp >= cutoff }
        }
    }

    val totalIncome = remember(filteredTxs) {
        filteredTxs.filter { it.type == TransactionType.INCOME }.sumOf { it.amountCents }
    }
    val totalExpense = remember(filteredTxs) {
        filteredTxs.filter { it.type == TransactionType.EXPENSE }.sumOf { it.amountCents }
    }

    val chartTotal = if (chartType == TransactionType.INCOME) totalIncome else totalExpense
    val slices = remember(filteredTxs, categoryMap, chartType, chartTotal) {
        if (chartTotal <= 0L) emptyList()
        else {
            filteredTxs
                .filter { it.type == chartType }
                .groupBy { it.categoryId }
                .map { (catId, list) ->
                    val sum = list.sumOf { it.amountCents }
                    val cat = catId?.let { categoryMap[it] }
                    CategorySlice(
                        category = cat,
                        name = cat?.name ?: "Altro",
                        amountCents = sum,
                        color = cat?.let { Color(it.colorHex) } ?: Color(0xFF78909C),
                        percentage = sum.toFloat() / chartTotal.toFloat()
                    )
                }
                .sortedByDescending { it.amountCents }
        }
    }
    val monthlyTrend = remember(transactions) { computeMonthlyTrend(transactions, monthsCount = 6) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Statistiche", style = MaterialTheme.typography.headlineMedium)
        }
        item {
            val transferTotal = remember(filteredTxs) {
                filteredTxs.filter { it.type == TransactionType.TRANSFER }.sumOf { it.amountCents }
            }
            val savingsRate = if (totalIncome > 0L) {
                (((totalIncome - totalExpense).toDouble() / totalIncome.toDouble()) * 100.0).toInt()
            } else 0
            val verdict = when {
                totalIncome == 0L && totalExpense == 0L -> "Importa gli estratti conto per vedere l'analisi."
                savingsRate >= 20 -> "Ottimo: tasso di risparmio del $savingsRate%."
                savingsRate >= 0 -> "In positivo ($savingsRate%), ma margine ridotto."
                else -> "Attenzione: uscite superiori alle entrate ($savingsRate%)."
            }
            val prevMonthExp = monthlyTrend.dropLast(1).lastOrNull()?.expenseCents ?: 0L
            val currMonthExp = monthlyTrend.lastOrNull()?.expenseCents ?: 0L
            val expDeltaPct = if (prevMonthExp > 0L) {
                (((currMonthExp - prevMonthExp).toDouble() / prevMonthExp.toDouble()) * 100.0).toInt()
            } else null

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Analisi Obiettiva (esclusi giroconti)", style = MaterialTheme.typography.titleMedium)
                    Text(verdict, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (expDeltaPct != null) {
                        val sign = if (expDeltaPct >= 0) "+" else ""
                        Text(
                            "Spese vs mese precedente: $sign$expDeltaPct%",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (expDeltaPct > 10) ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (transferTotal > 0L) {
                        Text(
                            "Giroconti tra conti esclusi dal calcolo: ${formatCurrency(transferTotal, hideBalances)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnalyticsPeriod.entries.forEach { period ->
                    FilterChip(
                        selected = selectedPeriod == period,
                        onClick = { selectedPeriod = period },
                        label = { Text(period.label, fontSize = 12.sp) }
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiCard(
                    title = "Entrate",
                    value = if (hideBalances) "€ •••" else formatEuro(totalIncome),
                    color = IncomeGreen,
                    modifier = Modifier.weight(1f)
                )
                KpiCard(
                    title = "Spese",
                    value = if (hideBalances) "€ •••" else formatEuro(totalExpense),
                    color = ExpenseRed,
                    modifier = Modifier.weight(1f)
                )
                val net = totalIncome - totalExpense
                KpiCard(
                    title = "Netto",
                    value = if (hideBalances) "€ •••" else formatEuro(net, showPlusSign = true),
                    color = if (net >= 0) WalletTeal else ExpenseRed,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ripartizione", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = chartType == TransactionType.EXPENSE,
                                onClick = { chartType = TransactionType.EXPENSE },
                                label = { Text("Spese", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = chartType == TransactionType.INCOME,
                                onClick = { chartType = TransactionType.INCOME },
                                label = { Text("Entrate", fontSize = 11.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))

                    if (slices.isEmpty()) {
                        Text(
                            "Nessun dato nel periodo selezionato",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 32.dp)
                        )
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(190.dp)
                        ) {
                            Canvas(modifier = Modifier.size(170.dp)) {
                                var startAngle = -90f
                                val strokeWidth = 34.dp.toPx()
                                slices.forEach { slice ->
                                    val sweep = slice.percentage * 360f
                                    drawArc(
                                        color = slice.color,
                                        startAngle = startAngle,
                                        sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                                        topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
                                        size = Size(size.width - strokeWidth, size.height - strokeWidth)
                                    )
                                    startAngle += sweep
                                }
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Totale", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    if (hideBalances) "€ •••" else formatEuro(chartTotal),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        items(slices) { slice ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(slice.color)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(slice.name, fontWeight = FontWeight.Medium)
                        }
                        Text(
                            text = if (hideBalances) "•••" else "${formatEuro(slice.amountCents)} (${(slice.percentage * 100).toInt()}%)",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { slice.percentage },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = slice.color,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
        }

        item {
            MonthlyTrendCard(trend = monthlyTrend, hideBalances = hideBalances)
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun MonthlyTrendCard(trend: List<MonthlyTrendPoint>, hideBalances: Boolean) {
    val maxVal = trend.maxOfOrNull { maxOf(it.incomeCents, it.expenseCents) }?.coerceAtLeast(1L) ?: 1L
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Trend Ultimi 6 Mesi", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(IncomeGreen))
                        Spacer(Modifier.width(4.dp))
                        Text("Entrate", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(ExpenseRed))
                        Spacer(Modifier.width(4.dp))
                        Text("Spese", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
            ) {
                val groupWidth = size.width / trend.size.coerceAtLeast(1)
                val barWidth = (groupWidth * 0.28f).coerceAtMost(28.dp.toPx())
                val gap = 4.dp.toPx()
                trend.forEachIndexed { idx, point ->
                    val centerX = groupWidth * idx + groupWidth / 2f
                    val incH = (point.incomeCents.toFloat() / maxVal) * (size.height - 8.dp.toPx())
                    val expH = (point.expenseCents.toFloat() / maxVal) * (size.height - 8.dp.toPx())
                    if (incH > 0f) {
                        drawRect(
                            color = IncomeGreen,
                            topLeft = Offset(centerX - barWidth - gap / 2f, size.height - incH),
                            size = Size(barWidth, incH)
                        )
                    }
                    if (expH > 0f) {
                        drawRect(
                            color = ExpenseRed,
                            topLeft = Offset(centerX + gap / 2f, size.height - expH),
                            size = Size(barWidth, expH)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                trend.forEach { point ->
                    val net = point.incomeCents - point.expenseCents
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(point.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (hideBalances) "•••" else formatEuro(net, showPlusSign = true),
                            fontSize = 9.sp,
                            color = if (net >= 0) WalletTeal else ExpenseRed
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

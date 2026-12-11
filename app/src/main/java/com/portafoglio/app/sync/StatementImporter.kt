package com.portafoglio.app.sync

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.portafoglio.app.data.local.TransactionEntity
import com.portafoglio.app.data.local.TransactionType
import com.portafoglio.app.data.repository.WalletRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.roundToLong

data class ColumnMapping(
    val dateCol: Int,
    val descCol: Int,
    val amountCol: Int? = null,
    val incomeCol: Int? = null,
    val expenseCol: Int? = null
)

data class ParsedStatementRow(
    val timestamp: Long,
    val dateLabel: String,
    val description: String,
    val amountCents: Long,
    val type: TransactionType,
    val signedAmountCents: Long = if (type == TransactionType.EXPENSE) -amountCents else amountCents
)

sealed class StatementParseResult {
    data class Ready(
        val rows: List<ParsedStatementRow>,
        val detectedBankName: String? = null,
        val detectedFinalBalanceCents: Long? = null
    ) : StatementParseResult()
    data class NeedsMapping(
        val headers: List<String>,
        val previewRows: List<List<String>>,
        val allRows: List<List<String>>,
        val suggested: ColumnMapping
    ) : StatementParseResult()
}

object StatementImporter {

    private const val PREFS_NAME = "portafoglio_statement_profiles"

    fun saveMappingForAccount(context: Context, accountId: Long, mapping: ColumnMapping) {
        val raw = "${mapping.dateCol},${mapping.descCol},${mapping.amountCol ?: -1},${mapping.incomeCol ?: -1},${mapping.expenseCol ?: -1}"
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("acct_$accountId", raw)
            .apply()
    }

    fun getSavedMappingForAccount(context: Context, accountId: Long): ColumnMapping? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("acct_$accountId", null) ?: return null
        val p = raw.split(",").mapNotNull { it.toIntOrNull() }
        if (p.size != 5) return null
        return ColumnMapping(
            dateCol = p[0],
            descCol = p[1],
            amountCol = p[2].takeIf { it >= 0 },
            incomeCol = p[3].takeIf { it >= 0 },
            expenseCol = p[4].takeIf { it >= 0 }
        )
    }

    suspend fun parseUri(
        context: Context,
        uri: Uri,
        accountId: Long
    ): StatementParseResult = withContext(Dispatchers.IO) {
        val fileName = getDisplayName(context, uri).lowercase(Locale.ROOT)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Impossibile aprire il file selezionato")

        when {
            fileName.endsWith(".pdf") || isPdfBytes(bytes) -> {
                PDFBoxResourceLoader.init(context.applicationContext)
                val text = PDDocument.load(ByteArrayInputStream(bytes)).use { doc ->
                    PDFTextStripper().getText(doc)
                }
                val parsedRows = parsePdfText(text)
                StatementParseResult.Ready(
                    rows = parsedRows,
                    detectedBankName = detectBankName(text),
                    detectedFinalBalanceCents = extractFinalBalanceCents(text)
                )
            }
            fileName.endsWith(".xlsx") || isZipBytes(bytes) -> {
                val table = parseXlsxTable(bytes)
                processTable(context, accountId, table)
            }
            else -> {
                val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                val table = parseCsvTable(text)
                val res = processTable(context, accountId, table)
                if (res is StatementParseResult.Ready) {
                    res.copy(detectedBankName = detectBankName(text))
                } else res
            }
        }
    }

    fun applyMapping(rows: List<List<String>>, mapping: ColumnMapping): List<ParsedStatementRow> {
        val dataRows = if (rows.size > 1) rows.drop(1) else rows
        val result = mutableListOf<ParsedStatementRow>()
        for (cols in dataRows) {
            val dateStr = cols.getOrNull(mapping.dateCol)?.trim().orEmpty()
            val ts = parseDateMillis(dateStr) ?: continue
            val desc = cols.getOrNull(mapping.descCol)?.trim().orEmpty().ifBlank { "Movimento" }

            var signedCents: Long? = null
            if (mapping.amountCol != null) {
                signedCents = parseAmountCents(cols.getOrNull(mapping.amountCol))
            } else {
                val inc = mapping.incomeCol?.let { parseAmountCents(cols.getOrNull(it)) } ?: 0L
                val exp = mapping.expenseCol?.let { parseAmountCents(cols.getOrNull(it)) } ?: 0L
                if (inc != 0L) signedCents = abs(inc)
                else if (exp != 0L) signedCents = -abs(exp)
            }
            val cents = signedCents ?: continue
            if (cents == 0L) continue

            val type = when {
                isLikelyTransfer(desc) -> TransactionType.TRANSFER
                cents >= 0 -> TransactionType.INCOME
                else -> TransactionType.EXPENSE
            }
            result.add(
                ParsedStatementRow(
                    timestamp = ts,
                    dateLabel = dateStr,
                    description = desc.take(60),
                    amountCents = abs(cents),
                    type = type,
                    signedAmountCents = cents
                )
            )
        }
        return result
    }

    suspend fun importRows(
        repo: WalletRepository,
        accountId: Long,
        rows: List<ParsedStatementRow>
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        var imported = 0
        var skipped = 0
        for (row in rows) {
            val extId = "stmt:$accountId:${row.timestamp / 86_400_000L}:${row.amountCents}:${row.description.take(20)}"
            if (repo.existsByExternalId(extId)) {
                skipped++
                continue
            }
            val catId = if (row.type == TransactionType.TRANSFER) {
                null
            } else {
                repo.findBestCategoryId(row.type, row.description)
            }
            repo.recordTransactionWithoutBalanceChange(
                TransactionEntity(
                    type = row.type,
                    amountCents = row.amountCents,
                    accountId = accountId,
                    categoryId = catId,
                    merchant = row.description.take(40),
                    note = "Estratto conto",
                    timestamp = row.timestamp,
                    isAutoSynced = false,
                    externalId = extId
                )
            )
            imported++
        }
        imported to skipped
    }

    private fun processTable(
        context: Context,
        accountId: Long,
        table: List<List<String>>
    ): StatementParseResult {
        if (table.isEmpty()) throw IllegalStateException("File vuoto o non leggibile")
        val headers = table.first()
        val suggested = detectMapping(headers)
        if (suggested != null) {
            val rows = applyMapping(table, suggested)
            if (rows.isNotEmpty()) return StatementParseResult.Ready(rows)
        }
        val saved = if (accountId > 0L) getSavedMappingForAccount(context, accountId) else null
        if (saved != null && saved.dateCol < headers.size && saved.descCol < headers.size) {
            val rows = applyMapping(table, saved)
            if (rows.isNotEmpty()) return StatementParseResult.Ready(rows)
        }
        val fallback = ColumnMapping(
            dateCol = 0,
            descCol = minOf(1, headers.lastIndex),
            amountCol = minOf(2, headers.lastIndex)
        )
        return StatementParseResult.NeedsMapping(
            headers = headers,
            previewRows = table.drop(1).take(3),
            allRows = table,
            suggested = suggested ?: fallback
        )
    }

    internal fun detectMapping(headers: List<String>): ColumnMapping? {
        val norm = headers.map { it.lowercase(Locale.ROOT).trim() }
        val dateCol = norm.indexOfFirst { h ->
            h.contains("data") || h.contains("date") || h.contains("valuta")
        }
        val descCol = norm.indexOfFirst { h ->
            h.contains("descriz") || h.contains("causal") || h.contains("dettagl") ||
                h.contains("merchant") || h.contains("description") || h.contains("operazione")
        }
        val amountCol = norm.indexOfFirst { h ->
            h.contains("importo") || h.contains("amount") || h.contains("saldo") && false
        }
        val incomeCol = norm.indexOfFirst { h ->
            h.contains("entrat") || h.contains("avere") || h.contains("credit")
        }
        val expenseCol = norm.indexOfFirst { h ->
            h.contains("uscit") || h.contains("dare") || h.contains("debit")
        }

        if (dateCol < 0 || descCol < 0) return null
        if (amountCol >= 0) {
            return ColumnMapping(dateCol = dateCol, descCol = descCol, amountCol = amountCol)
        }
        if (incomeCol >= 0 || expenseCol >= 0) {
            return ColumnMapping(
                dateCol = dateCol,
                descCol = descCol,
                incomeCol = incomeCol.takeIf { it >= 0 },
                expenseCol = expenseCol.takeIf { it >= 0 }
            )
        }
        return null
    }

    internal fun isLikelyTransfer(description: String): Boolean {
        val d = description.lowercase(Locale.ROOT)
        return d.contains("giroconto") ||
            d.contains("girofondi") ||
            d.contains("trasferimento") ||
            d.contains("ricarica carta") ||
            d.contains("ricarica conto") ||
            d.contains("bonifico a me") ||
            d.contains("top up") ||
            d.contains("top-up") ||
            d.contains("transfer from rabesco") ||
            d.contains("transfer for rabesco") ||
            d.contains("transfer from michele rabesco") ||
            d.contains("transfer for michele rabesco")
    }

    internal fun parsePdfText(text: String): List<ParsedStatementRow> {
        val startDateRegex = Regex("""^(\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{4}[/-]\d{1,2}[/-]\d{1,2}|\d{1,2}\s+(?:gen|feb|mar|apr|mag|giu|lug|ago|set|ott|nov|dic)(?:\s+\d{4})?)\b""", RegexOption.IGNORE_CASE)
        val yearOnlyRegex = Regex("""^\d{4}$""")
        val amountRegex = Regex("""([+-]?\s*\d{1,3}(?:\.\d{3})*,\d{2}|[+-]?\s*\d+(?:\.\d{2})?)\s*€?""")

        val blocks = mutableListOf<String>()
        var current = StringBuilder()
        for (rawLine in text.lines()) {
            val line = rawLine.trim().replace(Regex("\\s+"), " ")
            if (line.isBlank()) continue
            if (startDateRegex.containsMatchIn(line)) {
                if (current.isNotEmpty()) blocks.add(current.toString())
                current = StringBuilder(line)
            } else if (current.isNotEmpty()) {
                current.append(" ").append(line)
            }
        }
        if (current.isNotEmpty()) blocks.add(current.toString())

        val rows = mutableListOf<ParsedStatementRow>()
        for (block in blocks) {
            val dateMatch = startDateRegex.find(block) ?: continue
            var dateStr = dateMatch.value
            var rest = block.substring(dateMatch.range.last + 1).trim()
            if (!dateStr.any { it == '/' || it == '-' } && !Regex("""\d{4}""").containsMatchIn(dateStr)) {
                val firstToken = rest.substringBefore(" ")
                if (yearOnlyRegex.matches(firstToken)) {
                    dateStr = "$dateStr $firstToken"
                    rest = rest.substringAfter(" ", "").trim()
                }
            }
            val ts = parseDateMillis(dateStr) ?: continue

            val euroMatches = Regex("""([+-]?\s*\d{1,3}(?:\.\d{3})*,\d{2})\s*€""").findAll(rest).toList()
            val txMatch = when {
                euroMatches.size >= 2 -> euroMatches[euroMatches.size - 2]
                euroMatches.size == 1 -> euroMatches[0]
                else -> amountRegex.findAll(rest).lastOrNull()
            } ?: continue

            val signedCents = parseAmountCents(txMatch.groupValues[1]) ?: continue
            if (signedCents == 0L) continue

            val desc = rest.substring(0, txMatch.range.first).trim().ifBlank { "Movimento PDF" }
            val lowerDesc = desc.lowercase(Locale.ROOT)
            val isIncomeHint = lowerDesc.contains("sell trade") ||
                lowerDesc.contains("interest payment") ||
                lowerDesc.contains("cash reward") ||
                lowerDesc.contains("incoming transfer") ||
                lowerDesc.contains("cancellation") ||
                lowerDesc.contains("top up")
            val type = when {
                isLikelyTransfer(desc) -> TransactionType.TRANSFER
                signedCents > 0 && isIncomeHint -> TransactionType.INCOME
                signedCents < 0 -> TransactionType.EXPENSE
                else -> TransactionType.EXPENSE
            }
            rows.add(
                ParsedStatementRow(
                    timestamp = ts,
                    dateLabel = dateStr,
                    description = desc.take(60),
                    amountCents = abs(signedCents),
                    type = type
                )
            )
        }
        return rows
    }

    private fun parseCsvTable(text: String): List<List<String>> {
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val first = lines.first()
        val delimiter = when {
            first.count { it == ';' } >= first.count { it == ',' } && first.contains(';') -> ';'
            first.contains('\t') -> '\t'
            else -> ','
        }
        return lines.map { splitCsvLine(it, delimiter) }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == delimiter && !inQuotes -> {
                    out.add(sb.toString().trim())
                    sb.clear()
                }
                else -> sb.append(ch)
            }
        }
        out.add(sb.toString().trim())
        return out
    }

    private fun parseXlsxTable(bytes: ByteArray): List<List<String>> {
        val sharedStrings = mutableListOf<String>()
        var sheetXml: ByteArray? = null

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                when (entry.name) {
                    "xl/sharedStrings.xml" -> sharedStrings.addAll(parseSharedStrings(zis.readBytes()))
                    "xl/worksheets/sheet1.xml" -> sheetXml = zis.readBytes()
                }
                entry = zis.nextEntry
            }
        }
        val xml = sheetXml ?: return emptyList()
        return parseSheetXml(xml, sharedStrings)
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var inT = false
        val sb = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> if (parser.name == "t") {
                    inT = true
                    sb.clear()
                }
                XmlPullParser.TEXT -> if (inT) sb.append(parser.text)
                XmlPullParser.END_TAG -> if (parser.name == "t") {
                    inT = false
                    list.add(sb.toString())
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseSheetXml(bytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        var cellType = ""
        var inValue = false
        val sb = StringBuilder()

        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> currentRow = mutableListOf()
                    "c" -> cellType = parser.getAttributeValue(null, "t").orEmpty()
                    "v", "t" -> {
                        inValue = true
                        sb.clear()
                    }
                }
                XmlPullParser.TEXT -> if (inValue) sb.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v", "t" -> {
                        inValue = false
                        val raw = sb.toString()
                        val value = if (cellType == "s") {
                            raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                        } else {
                            raw
                        }
                        currentRow.add(value.trim())
                    }
                    "row" -> if (currentRow.any { it.isNotBlank() }) rows.add(currentRow)
                }
            }
            event = parser.next()
        }
        return rows
    }

    internal fun parseDateMillis(raw: String): Long? {
        val clean = raw.trim()
        val formats = listOf(
            "dd/MM/yyyy" to Locale.US,
            "dd-MM-yyyy" to Locale.US,
            "yyyy-MM-dd" to Locale.US,
            "yyyy/MM/dd" to Locale.US,
            "dd/MM/yy" to Locale.US,
            "dd MMM yyyy" to Locale.ITALIAN,
            "d MMM yyyy" to Locale.ITALIAN
        )
        for ((fmt, loc) in formats) {
            val sdf = SimpleDateFormat(fmt, loc).apply { isLenient = false }
            val parsed = runCatching { sdf.parse(clean)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    internal fun parseAmountCents(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim().replace("€", "").replace("EUR", "", ignoreCase = true).replace(" ", "")
        var negative = false
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true
            s = s.substring(1, s.length - 1)
        }
        if (s.startsWith("-")) {
            negative = true
            s = s.substring(1)
        } else if (s.startsWith("+")) {
            s = s.substring(1)
        }
        val normalized = when {
            s.contains(",") && s.contains(".") -> {
                if (s.lastIndexOf(',') > s.lastIndexOf('.')) {
                    s.replace(".", "").replace(",", ".")
                } else {
                    s.replace(",", "")
                }
            }
            s.contains(",") -> s.replace(",", ".")
            else -> s
        }
        val value = normalized.toDoubleOrNull() ?: return null
        val cents = (value * 100.0).roundToLong()
        return if (negative) -cents else cents
    }

    private fun getDisplayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment.orEmpty()
    }

    private fun isPdfBytes(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()

    private fun isZipBytes(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    internal fun detectBankName(text: String): String? {
        val sample = text.take(2000).lowercase(Locale.ROOT)
        if (sample.contains("account_type") && sample.contains("asset_class") && sample.contains("counterparty_iban")) {
            return "Trade Republic"
        }
        val banks = listOf(
            "trade republic" to "Trade Republic",
            "fineco" to "Fineco",
            "intesa sanpaolo" to "Intesa Sanpaolo",
            "unicredit" to "UniCredit",
            "revolut" to "Revolut",
            "n26" to "N26",
            "bbva" to "BBVA",
            "illimity" to "Illimity",
            "banca sella" to "Banca Sella",
            "poste italiane" to "Poste Italiane",
            "bancoposta" to "BancoPosta",
            "postepay" to "Postepay",
            "hype" to "Hype",
            "ing bank" to "ING",
            "bnl" to "BNL",
            "credem" to "Credem"
        )
        return banks.firstOrNull { (key, _) -> sample.contains(key) }?.second
    }

    internal fun extractFinalBalanceCents(text: String): Long? {
        val saldoFinaleRegex = Regex("""SALDO FINALE[^\d+-]*([+-]?\s*\d{1,3}(?:\.\d{3})*,\d{2})\s*€""", RegexOption.IGNORE_CASE)
        saldoFinaleRegex.find(text)?.let { m ->
            return parseAmountCents(m.groupValues[1])
        }
        val euroMatches = Regex("""([+-]?\s*\d{1,3}(?:\.\d{3})*,\d{2})\s*€""").findAll(text).toList()
        return euroMatches.lastOrNull()?.let { parseAmountCents(it.groupValues[1]) }
    }
}

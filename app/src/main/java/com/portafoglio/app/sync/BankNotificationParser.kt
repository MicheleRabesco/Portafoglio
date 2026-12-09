package com.portafoglio.app.sync

import com.portafoglio.app.data.local.TransactionType

data class ParsedBankNotification(
    val packageName: String,
    val bankName: String,
    val type: TransactionType,
    val amountCents: Long,
    val merchant: String,
    val rawText: String
)

data class SupportedBankApp(
    val packageName: String,
    val displayName: String
)

object BankNotificationParser {

    val supportedBankApps = listOf(
        SupportedBankApp("com.latuabancaperandroid", "Intesa Sanpaolo"),
        SupportedBankApp("com.intesasanpaolo.isybank", "Isybank"),
        SupportedBankApp("com.unicredit", "UniCredit"),
        SupportedBankApp("it.unicredit.mobile", "UniCredit Mobile"),
        SupportedBankApp("com.revolut.revolut", "Revolut"),
        SupportedBankApp("it.fineco.mobile", "Fineco Bank"),
        SupportedBankApp("de.number26.android", "N26"),
        SupportedBankApp("com.bbva.bbvacontigo", "BBVA Italia"),
        SupportedBankApp("posteitaliane.posteapp.apppostepay", "PostePay"),
        SupportedBankApp("posteitaliane.posteapp.appbancoposta", "BancoPosta"),
        SupportedBankApp("it.hype.app", "HYPE"),
        SupportedBankApp("com.buddybank.app", "Buddybank"),
        SupportedBankApp("com.paypal.android.p2pmobile", "PayPal"),
        SupportedBankApp("com.transferwise.android", "Wise"),
        SupportedBankApp("com.google.android.apps.walletnfcrel", "Google Wallet"),
        SupportedBankApp("com.satispay.app", "Satispay"),
        SupportedBankApp("it.nexi.nexipay", "Nexi Pay"),
        SupportedBankApp("it.ingdirect.app", "ING Italia"),
        SupportedBankApp("com.mediolanum.android.fullbanca", "Mediolanum"),
        SupportedBankApp("com.illimity.bank", "illimity"),
        SupportedBankApp("it.bnl.apps.banking", "BNL"),
        SupportedBankApp("com.americanexpress.android.acctsvcs.it", "American Express")
    )

    private val bankMap = supportedBankApps.associateBy { it.packageName }

    private val strictCurrencyRegex = Regex(
        """([+-]?)\s*(?:€|EUR)\s*(\d+(?:[.,]\d{3})*(?:[.,]\d{1,2})?)|([+-]?)\s*(\d+(?:[.,]\d{3})*(?:[.,]\d{1,2})?)\s*(?:€|EUR)""",
        RegexOption.IGNORE_CASE
    )

    private val incomeKeywords = listOf(
        "ricevuto", "accredito", "accreditato", "bonifico in entrata", "rimborso",
        "stipendio", "entrata", "ricarica ricevuta", "received", "credited", "refund", "+"
    )

    private val expenseKeywords = listOf(
        "pagamento", "pagato", "acquisto", "addebito", "addebitato", "spesa",
        "prelievo", "transazione", "carta", "spent", "paid", "debited", "purchase"
    )

    fun isSupportedBankPackage(packageName: String): Boolean = bankMap.containsKey(packageName)

    fun displayNameForPackage(packageName: String): String? = bankMap[packageName]?.displayName

    fun parse(
        packageName: String,
        title: String?,
        text: String?,
        customBankName: String? = null
    ): ParsedBankNotification? {
        val bankName = customBankName ?: bankMap[packageName]?.displayName ?: return null
        val fullText = listOfNotNull(title, text).joinToString(" ").trim()
        if (fullText.isBlank()) return null

        val match = strictCurrencyRegex.find(fullText) ?: return null
        val signPrefix = match.groupValues[1].ifEmpty { match.groupValues[3] }
        val rawNumber = match.groupValues[2].ifEmpty { match.groupValues[4] }
        val amountCents = parseEuroAmountToCents(rawNumber) ?: return null
        if (amountCents <= 0L) return null

        val lower = fullText.lowercase()
        val isIncome = signPrefix == "+" ||
            (incomeKeywords.any { lower.contains(it) } && !expenseKeywords.any { lower.contains(it) })

        val type = if (isIncome) TransactionType.INCOME else TransactionType.EXPENSE
        val merchant = extractMerchant(fullText, bankName)

        return ParsedBankNotification(
            packageName = packageName,
            bankName = bankName,
            type = type,
            amountCents = amountCents,
            merchant = merchant,
            rawText = fullText
        )
    }

    internal fun parseEuroAmountToCents(raw: String): Long? {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return null
        val lastComma = cleaned.lastIndexOf(',')
        val lastDot = cleaned.lastIndexOf('.')
        val normalized = when {
            lastComma > lastDot -> cleaned.replace(".", "").replace(",", ".")
            lastDot > lastComma -> cleaned.replace(",", "")
            else -> cleaned
        }
        val value = normalized.toDoubleOrNull() ?: return null
        return kotlin.math.round(value * 100).toLong()
    }

    private fun extractMerchant(fullText: String, fallbackBank: String): String {
        val pressoRegex = Regex(
            """\b(?:presso|at)\s+([A-Za-z0-9À-ÿ'&.\- ]{2,28})""",
            RegexOption.IGNORE_CASE
        )
        val secondaryRegex = Regex(
            """\b(?:da|from|su)\s+([A-Za-z0-9À-ÿ'&.\- ]{2,28})""",
            RegexOption.IGNORE_CASE
        )
        val found = (pressoRegex.find(fullText) ?: secondaryRegex.find(fullText))
            ?.groupValues?.getOrNull(1)?.trim()
        if (!found.isNullOrBlank()) {
            return found.split(" il ", " on ", " alle ", " con ").first().trim()
        }
        return fallbackBank
    }
}

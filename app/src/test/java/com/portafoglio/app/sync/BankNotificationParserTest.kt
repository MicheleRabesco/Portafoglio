package com.portafoglio.app.sync

import com.portafoglio.app.data.local.TransactionType
import org.junit.Assert.*
import org.junit.Test

class BankNotificationParserTest {

    @Test
    fun `parses Intesa Sanpaolo card expense notification`() {
        val result = BankNotificationParser.parse(
            packageName = "com.latuabancaperandroid",
            title = "Intesa Sanpaolo",
            text = "Pagamento con carta di € 24,50 presso Esselunga"
        )
        assertNotNull(result)
        assertEquals(TransactionType.EXPENSE, result!!.type)
        assertEquals(2450L, result.amountCents)
        assertEquals("Esselunga", result.merchant)
    }

    @Test
    fun `parses Revolut incoming transfer notification`() {
        val result = BankNotificationParser.parse(
            packageName = "com.revolut.revolut",
            title = "Revolut",
            text = "Hai ricevuto +150,00 € da Marco Rossi"
        )
        assertNotNull(result)
        assertEquals(TransactionType.INCOME, result!!.type)
        assertEquals(15000L, result.amountCents)
    }

    @Test
    fun `parses UniCredit thousand separator format`() {
        val result = BankNotificationParser.parse(
            packageName = "com.unicredit",
            title = "UniCredit",
            text = "Bonifico in entrata EUR 1.250,75 accredito stipendio"
        )
        assertNotNull(result)
        assertEquals(TransactionType.INCOME, result!!.type)
        assertEquals(125075L, result.amountCents)
    }

    @Test
    fun `ignores unsupported app packages`() {
        val result = BankNotificationParser.parse(
            packageName = "com.whatsapp",
            title = "WhatsApp",
            text = "Ti devo 20,00 €"
        )
        assertNull(result)
    }

    @Test
    fun `parses Satispay expense notification`() {
        val result = BankNotificationParser.parse(
            packageName = "com.satispay.app",
            title = "Satispay",
            text = "Hai pagato 8,90 € presso Bar Centrale"
        )
        assertNotNull(result)
        assertEquals("Satispay", result!!.bankName)
        assertEquals(TransactionType.EXPENSE, result.type)
        assertEquals(890L, result.amountCents)
        assertEquals("Bar Centrale", result.merchant)
    }

    @Test
    fun `parses Google Wallet tap payment`() {
        val result = BankNotificationParser.parse(
            packageName = "com.google.android.apps.walletnfcrel",
            title = "Google Wallet",
            text = "Pagamento di € 12.30 presso Trenitalia"
        )
        assertNotNull(result)
        assertEquals(TransactionType.EXPENSE, result!!.type)
        assertEquals(1230L, result.amountCents)
        assertEquals("Trenitalia", result.merchant)
    }

    @Test
    fun `ignores zero or missing amount notifications`() {
        assertNull(
            BankNotificationParser.parse(
                packageName = "com.revolut.revolut",
                title = "Revolut",
                text = "Benvenuto in Revolut!"
            )
        )
        assertNull(
            BankNotificationParser.parse(
                packageName = "com.revolut.revolut",
                title = "Revolut",
                text = "Addebito di 0,00 €"
            )
        )
    }

    @Test
    fun `supports customBankName for non-listed packages`() {
        val result = BankNotificationParser.parse(
            packageName = "com.custom.bank",
            title = "Banca Locale",
            text = "Rimborso ricevuto EUR 45,00",
            customBankName = "Banca Locale"
        )
        assertNotNull(result)
        assertEquals("Banca Locale", result!!.bankName)
        assertEquals(TransactionType.INCOME, result.type)
        assertEquals(4500L, result.amountCents)
    }

    @Test
    fun `parseEuroAmountToCents handles IT and US formats`() {
        assertEquals(125075L, BankNotificationParser.parseEuroAmountToCents("1.250,75"))
        assertEquals(125075L, BankNotificationParser.parseEuroAmountToCents("1,250.75"))
        assertEquals(5000L, BankNotificationParser.parseEuroAmountToCents("50"))
        assertNull(BankNotificationParser.parseEuroAmountToCents(""))
    }
}

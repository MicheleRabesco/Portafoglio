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
}

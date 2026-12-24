package app.myfinance.parser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** All names here are made up. */
class ImBankNamesTest {
    @Test
    fun `a few letters typed as the reason are no part of the name`() {
        for (reason in listOf("PAY", "PAYE", "PAYEE", "PAYYEE", "PAUEE", "PAYMENT", "PFZ", "D", "payee")) {
            assertEquals("ANGEL RUSARO", ImBankNames.withoutEmptyReason("ANGEL RUSARO $reason"), reason)
        }
    }

    @Test
    fun `a reason that says something stays, and so do all the names of a person`() {
        for (name in listOf("ANGEL RUSARO BIRTHDAY", "JEAN CLAUDE PATRICE", "JEAN CLAUDE PASCAL", "ANGEL PAYEE", "ANGEL")) {
            assertEquals(name, ImBankNames.withoutEmptyReason(name))
        }
    }

    @Test
    fun `an empty reason is one word that says nothing`() {
        assertTrue(ImBankNames.isEmptyReason("PAYEE"))
        assertTrue(ImBankNames.isEmptyReason("PWT"))
        assertFalse(ImBankNames.isEmptyReason("GARDEN"))
        assertFalse(ImBankNames.isEmptyReason("GARDEN WORK"))
    }
}

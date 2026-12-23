package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BankAccountsTest {
    @Test
    fun `keeps the digits of an account number`() {
        assertEquals("12345678002", BankAccounts.clean("12345678002"))
        assertEquals("12345678002", BankAccounts.clean(" 1234 5678-002 "))
        assertNull(BankAccounts.clean("1234"))
        assertNull(BankAccounts.clean("12345678X02"))
        assertNull(BankAccounts.clean("*182*6*1#"))
        assertNull(BankAccounts.clean(""))
    }

    @Test
    fun `shows only the end of it`() {
        assertEquals("•••• 002", BankAccounts.masked("12345678002"))
    }

    @Test
    fun `reads the account MoMo names when money comes from the bank`() {
        assertEquals("XXXXXXXX002", BankAccounts.inMessage("Sender:JEAN MUGISHA,AcctId:XXXXXXXX002,FSP:IM Bank"))
        assertEquals("12345678002", BankAccounts.inMessage("Sender:JEAN MUGISHA,AcctId:12345678002,FSPId:010,FSP:IM Bank"))
        assertNull(BankAccounts.inMessage("Card offload"))
        assertNull(BankAccounts.inMessage(null))
        assertEquals("002", BankAccounts.visibleEnd("XXXXXXXX002"))
        assertNull(BankAccounts.visibleEnd("XXXXXXXXXXX"))
        assertNull(BankAccounts.visibleEnd(null))
    }
}

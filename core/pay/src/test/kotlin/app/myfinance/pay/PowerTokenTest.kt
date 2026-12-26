package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PowerTokenTest {
    private val digits = "12345-67890-11111-22222"

    @Test
    fun `reads the units that come with the digits`() {
        assertEquals(PowerToken(digits, "27.9"), PowerToken.of(digits, "Electricity units: 27.9kwH"))
        assertEquals(PowerToken(digits, "13"), PowerToken.of(" $digits ", "Electricity units: 13kwH"))
        assertEquals(PowerToken(digits), PowerToken.of(digits, null))
    }

    @Test
    fun `knows the meter of one that was bought from the app`() {
        val description = "Electricity units: 1.4kwH, ${Billers.numberFor(PayeeKind.METER, "12345678901")}"
        assertEquals(PowerToken(digits, "1.4", "12345678901"), PowerToken.of(digits, description))
    }

    @Test
    fun `is there only when the message brought digits`() {
        for (token in listOf(null, "", "-", "and", "1234")) assertNull(PowerToken.of(token, "Electricity units: 27.9kwH"), "$token")
    }
}

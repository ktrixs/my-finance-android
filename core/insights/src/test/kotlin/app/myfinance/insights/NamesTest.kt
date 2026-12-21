package app.myfinance.insights

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NamesTest {
    @Test
    fun `names written in capitals are shown in title case`() {
        assertEquals("Eric Habimana", Names.display("ERIC HABIMANA"))
        assertEquals("Brightwave Ltd", Names.display("  BRIGHTWAVE   LTD "))
        assertEquals("Jean-Paul O'Neil", Names.display("JEAN-PAUL O'NEIL"))
    }

    @Test
    fun `known short names, initials and codes keep their capitals`() {
        assertEquals("MTN Cash Power", Names.display("MTN CASH POWER"))
        assertEquals("J Bosco Kalisa", Names.display("J BOSCO KALISA"))
        assertEquals("I&M Bank", Names.display("I&M BANK"))
        assertEquals("Shop 24 Kimironko", Names.display("SHOP 24 KIMIRONKO"))
        assertEquals("Agent Kalisa B12", Names.display("AGENT KALISA B12"))
    }

    @Test
    fun `a name that already mixes cases is left as written`() {
        assertEquals("FIDOTECH RWANDA Ltd", Names.display("FIDOTECH RWANDA Ltd"))
        assertEquals("pawaPay", Names.display("pawaPay"))
        assertEquals("", Names.display(null))
        assertEquals("12345", Names.display("12345"))
    }
}

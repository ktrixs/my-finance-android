package app.myfinance.ui.components

import app.myfinance.ingest.AccountsNews.Asking
import app.myfinance.ingest.AccountsNews.Told
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a page says about asking your accounts. */
class CheckTextTest {
    private val all = listOf("MoMo", "I&M", "Binance")

    private fun told(new: Int, silent: List<String> = emptyList(), asked: List<String> = all) = CheckText.says(Told(asked, new, silent))

    @Test
    fun `it names whom it asks`() {
        assertEquals("Checking MoMo…", CheckText.says(Asking(listOf("MoMo"))))
        assertEquals("Checking MoMo and Binance…", CheckText.says(Asking(listOf("MoMo", "Binance"))))
        assertEquals("Checking MoMo, I&M and Binance…", CheckText.says(Asking(all)))
    }

    @Test
    fun `it says how much is new, and who didn't answer`() {
        assertEquals("Nothing new", told(0))
        assertEquals("1 new payment", told(1))
        assertEquals("12 new payments", told(12))
        assertEquals("Couldn't reach I&M", told(0, silent = listOf("I&M")))
        assertEquals("2 new payments\nCouldn't reach I&M and Binance", told(2, silent = listOf("I&M", "Binance")))
    }

    @Test
    fun `where payments come in as notifications there is nobody to ask`() {
        assertEquals("New payments come in by themselves", told(0, asked = emptyList()))
    }
}

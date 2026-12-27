package app.myfinance.ui.home

import app.myfinance.ingest.imap.GmailState
import app.myfinance.ingest.imap.ImapProblem
import app.myfinance.parser.Wallet
import app.myfinance.screenshots.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Home says about reading I&M's emails: when it can't be done, and while it is. */
class BankNoticeTest {
    private val data = SampleData

    private fun home(error: String? = null) = HomeStateBuilder.build(
        data.summaries, data.ledger, data.budgets, 0, data.today, zone = data.offset,
        bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = error),
    )

    private val dropped = ImapProblem.Dropped(null).message

    @Test
    fun `only a refused password is for you to look at`() {
        assertNull(home().bankNotice)
        assertEquals(
            BankNotice.Failed("Gmail refused the email or app password. Check the app password in Settings.", triesAgain = false),
            home(ImapProblem.WrongPassword().message).bankNotice,
        )
        assertEquals(
            BankNotice.Failed("The connection to Gmail dropped while reading your alerts. The app tries again by itself.", triesAgain = true),
            home(dropped).bankNotice,
        )
    }

    @Test
    fun `I&M's balance says what the app is doing about new alerts`() {
        val home = home()
        val note = home.wallets.single { it.type == Wallet.IM_BANK }.note
        /** On its own card, and in the list of accounts. */
        val said = { gmail: GmailState ->
            val now = home.with(gmail)
            assertEquals("only I&M's", home.wallets.filter { it.type != Wallet.IM_BANK }, now.wallets.filter { it.type != Wallet.IM_BANK })
            now.accounts.single { it.card.type == Wallet.IM_BANK }.card.note to now.wallets.single { it.type == Wallet.IM_BANK }.note
        }
        assertEquals("$note · checking…" to "$note · checking…", said(GmailState.LOOKING))
        assertEquals("$note · just checked" to note, said(GmailState.WATCHING))
        assertEquals("$note · no connection" to "$note · no connection", said(GmailState.OFFLINE))
        assertEquals(home, home.with(GmailState.OFF))
    }

    @Test
    fun `the total says so as well while it may still change`() {
        val home = home()
        assertTrue(home.totalNote, home.totalNote.startsWith("MoMo + I&M"))
        assertEquals(home.totalNote.substringBeforeLast(" · ") + " · checking I&M…", home.with(GmailState.LOOKING).totalNote)
        assertEquals(home.totalNote, home.with(GmailState.WATCHING).totalNote)

        // Without I&M in it nothing is said.
        val momo = HomeStateBuilder.build(
            data.summaries.filter { it.wallet.type == Wallet.MOMO }, data.ledger, data.budgets, 0, data.today, zone = data.offset, bank = BankLink.NONE,
        )
        assertEquals(momo.totalNote, momo.with(GmailState.LOOKING).totalNote)
    }

    @Test
    fun `an old failure isn't shown while the app is trying again`() {
        for (gmail in listOf(GmailState.LOOKING, GmailState.WATCHING)) assertNull(home(dropped).with(gmail).bankNotice)
        assertEquals(home(dropped).bankNotice, home(dropped).with(GmailState.OFFLINE).bankNotice)
        val refused = home(ImapProblem.WRONG_PASSWORD)
        assertEquals(refused.bankNotice, refused.with(GmailState.LOOKING).bankNotice)
    }
}

package app.myfinance.ui.home

import app.myfinance.ingest.imap.ImapProblem
import app.myfinance.screenshots.SampleData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What Home says when I&M's emails can't be read. */
class BankNoticeTest {
    private val data = SampleData

    private fun notice(error: String?) = HomeStateBuilder.build(
        data.summaries, data.ledger, data.budgets, 0, data.today, zone = data.offset,
        bank = BankLink("sample.owner@example.com", lastSyncMs = 0, error = error),
    ).bankNotice

    @Test
    fun `only a refused password is for you to look at`() {
        assertNull(notice(null))
        assertEquals(
            BankNotice.Failed("Gmail refused the email or app password. Check the app password in Settings."),
            notice(ImapProblem.WrongPassword().message),
        )
        assertEquals(
            BankNotice.Failed("The connection to Gmail dropped while reading your alerts. The app tries again by itself."),
            notice(ImapProblem.Dropped(null).message),
        )
    }
}

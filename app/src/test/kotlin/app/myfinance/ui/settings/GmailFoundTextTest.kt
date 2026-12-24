package app.myfinance.ui.settings

import app.myfinance.data.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What Settings says the last Gmail check found. */
class GmailFoundTextTest {
    @Test
    fun `the last check's counts read as a sentence`() {
        assertNull(gmailFoundText(AppSettings()))
        assertEquals("The last check found no new I&M alert emails.", gmailFoundText(AppSettings(imapLastFound = 0)))
        assertEquals(
            "The last check read 214 alert emails: 17 new, 197 filled in.",
            gmailFoundText(AppSettings(imapLastFound = 214, imapLastSaved = 17, imapLastCompleted = 197)),
        )
        assertEquals(
            "The last check read 253 alert emails: 9 new, 6 counted twice until now, put right.",
            gmailFoundText(AppSettings(imapLastFound = 253, imapLastSaved = 9, imapLastCompleted = 0, imapLastMerged = 6)),
        )
        assertEquals("The last check read 1 alert email: 1 new.", gmailFoundText(AppSettings(imapLastFound = 1, imapLastSaved = 1, imapLastCompleted = 0)))
        assertEquals("The last check read 3 alert emails, all saved before.", gmailFoundText(AppSettings(imapLastFound = 3, imapLastSaved = 0)))
    }
}

package app.myfinance.ingest

import app.myfinance.ingest.NotificationText.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationTextTest {
    @Test
    fun `only MoMo's own sender counts`() {
        assertTrue(NotificationText.isMomoSender("M-Money"))
        assertTrue(NotificationText.isMomoSender(" m-money "))
        assertTrue(NotificationText.isMomoSender("MoMo"))
        assertFalse(NotificationText.isMomoSender("MTN"))
        assertFalse(NotificationText.isMomoSender("Alice"))
        assertFalse(NotificationText.isMomoSender("M-Money friend"))
        assertFalse(NotificationText.isMomoSender(null))
        // MoKash is read too, but says nothing about which SIM card MoMo is on.
        assertFalse(NotificationText.isMomoSender("MoKash"))
        assertEquals(listOf("M-Money", "MoKash"), listOf("M-Money", "MoKash", "MoKash friend", "MTN", "Alice", null).filter(NotificationText::isReadSender))
    }

    @Test
    fun `SMS apps and the default SMS app are read, other apps are not`() {
        assertTrue(NotificationText.isSmsApp("com.google.android.apps.messaging", null))
        assertTrue(NotificationText.isSmsApp("com.example.sms", "com.example.sms"))
        assertFalse(NotificationText.isSmsApp("com.whatsapp", "com.google.android.apps.messaging"))
    }

    @Test
    fun `messages in the M-Money conversation are taken, with the conversation as sender`() {
        val lines = listOf(Line(null, "*165*S*200 RWF transferred to ...", 1_000), Line(null, "Second message", 2_000))
        val found = NotificationText.momoMessages("M-Money", null, lines, bigText = null, text = null)
        assertEquals(2, found.size)
        assertEquals("M-Money", found[0].sender)
        assertEquals(1_000L, found[0].timeMs)
    }

    @Test
    fun `messages from people are skipped, even in the same notification`() {
        val lines = listOf(
            Line("Alice", "Send me 5,000 RWF", 1_000), Line("M-Money", "TxId:1*S*Your payment of ...", 2_000), Line("MoKash", "Umaze kubitsa ...", 3_000),
        )
        val found = NotificationText.momoMessages("3 conversations", null, lines, bigText = null, text = null)
        assertEquals(listOf("TxId:1*S*Your payment of ...", "Umaze kubitsa ..."), found.map { it.text })
    }

    @Test
    fun `a plain notification uses its untruncated big text`() {
        val found = NotificationText.momoMessages("M-Money", null, emptyList(), bigText = "Full text", text = "Full te…")
        assertEquals(listOf("Full text"), found.map { it.text })
        assertTrue(NotificationText.momoMessages("Alice", null, emptyList(), "Hi", "Hi").isEmpty())
    }

    @Test
    fun `summary texts are recognised`() {
        assertTrue(NotificationText.isSummaryText("3 new messages"))
        assertTrue(NotificationText.isSummaryText("1 message"))
        assertFalse(NotificationText.isSummaryText("Your payment of 3 RWF"))
    }
}

package app.myfinance.ingest.imap

import app.myfinance.parser.ParseResult
import app.myfinance.parser.ParserContext
import app.myfinance.parser.ParserEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.Properties
import javax.activation.DataHandler
import javax.activation.UnsupportedDataTypeException
import javax.mail.Session
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.util.ByteArrayDataSource

/** Emails built the way mail servers send them, then read back as the app receives them. */
class MimeTextTest {
    private val session = Session.getInstance(Properties())

    private fun text(body: String, subtype: String) = MimeBodyPart().apply { setText(body, "utf-8", subtype) }

    private fun logo() = MimeBodyPart().apply {
        dataHandler = DataHandler(ByteArrayDataSource(byteArrayOf(-119, 80, 78, 71), "image/png"))
        setHeader("Content-ID", "<logo>")
    }

    private fun multipart(subtype: String, vararg parts: MimeBodyPart) = MimeMultipart(subtype).apply { parts.forEach(::addBodyPart) }

    private fun nested(multipart: MimeMultipart) = MimeBodyPart().apply { setContent(multipart) }

    /** Writes the email out and parses it again, as it arrives from Gmail. */
    private fun received(build: (MimeMessage) -> Unit): MimeMessage {
        val message = MimeMessage(session).apply {
            subject = "IMBank RW Transaction Alert [Debit: 15,000.00 RWF]"
            build(this)
            saveChanges()
        }
        val bytes = ByteArrayOutputStream().also(message::writeTo).toByteArray()
        return MimeMessage(session, ByteArrayInputStream(bytes))
    }

    private val html = "<html><body><table><tr><td>Amount</td><td>15,000.00</td></tr></table></body></html>"

    @Test
    fun `the HTML is found under an empty plain-text copy, beside the logo`() {
        // What the I&M alerts most likely look like: text first, then the HTML with its inline logo.
        val message = received {
            it.setContent(multipart("alternative", text("", "plain"), nested(multipart("related", text(html, "html"), logo()))))
        }
        assertEquals(html, MimeText.bodyOf(message)?.trim())
    }

    @Test
    fun `HTML wins over plain text side by side`() {
        val message = received { it.setContent(multipart("alternative", text("Amount 15,000.00", "plain"), text(html, "html"))) }
        assertEquals(html, MimeText.bodyOf(message)?.trim())
    }

    @Test
    fun `HTML is found inside a mixed email with an attachment`() {
        val pdf = MimeBodyPart().apply {
            dataHandler = DataHandler(ByteArrayDataSource(byteArrayOf(37, 80, 68, 70), "application/pdf"))
            fileName = "statement.pdf"
        }
        val message = received {
            it.setContent(multipart("mixed", nested(multipart("alternative", text("x", "plain"), text(html, "html"))), pdf))
        }
        assertEquals(html, MimeText.bodyOf(message)?.trim())
    }

    @Test
    fun `plain text is taken when there is no HTML`() {
        val message = received { it.setText("Amount: 15,000.00", "utf-8") }
        assertEquals("Amount: 15,000.00", MimeText.bodyOf(message)?.trim())
    }

    @Test
    fun `a charset Java doesn't know is read as UTF-8`() {
        val raw = (
            "Subject: Alert\r\nMIME-Version: 1.0\r\nContent-Type: text/html; charset=\"x-bank-ascii\"\r\n" +
                "Content-Transfer-Encoding: 7bit\r\n\r\n$html\r\n"
            ).toByteArray()
        val message = MimeMessage(session, ByteArrayInputStream(raw))
        assertEquals(html, MimeText.bodyOf(message)?.trim())
    }

    @Test
    fun `a phone with no handler for HTML still gets the text, in its own charset`() {
        val raw = (
            "Content-Type: text/html; charset=iso-8859-1\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\n" +
                "<p>Montant=3D15,000.00 =E0 KIGALI</p>\r\n"
            ).toByteArray()
        val part = object : MimeBodyPart(ByteArrayInputStream(raw)) {
            override fun getContent(): Any = throw UnsupportedDataTypeException("no object DCH for MIME type text/html")
        }
        assertEquals("<p>Montant=15,000.00 \u00e0 KIGALI</p>", MimeText.bodyOf(part)?.trim())
    }

    @Test
    fun `an alert built like I&M's is read in full, balance and all`() {
        val template = requireNotNull(javaClass.getResource("/fixtures/imbank/alert_layout_2026_12.html")).readText()
        val alert = mapOf(
            "BANNER" to "Debit", "GREETING_NAME" to "MUGISHA JEAN", "ACCOUNT" to "1234*****56",
            "REFERENCE" to "2010 / 0220521", "BRANCH" to "KIGALI HQ", "DESCRIPTION" to "MB EKASH TO ALICE UWASE PDF",
            "AMOUNT" to "15,000.00", "CURRENCY" to "RWF", "VALUE_DATE" to "21-12-2026", "AS_AT" to "09:12",
            "BALANCE" to "120,000.00",
        ).entries.fold(template) { acc, (k, v) -> acc.replace("{{$k}}", v) }
        val message = received {
            it.setContent(multipart("alternative", text("", "plain"), nested(multipart("related", text(alert, "html"), logo()))))
        }
        val email = AlertEmail("iMbanking@imbank.co.rw", message.subject, MimeText.bodyOf(message).orEmpty(), Instant.parse("2026-12-21T07:13:05Z"))

        val result = ParserEngine.default().parse(AlertEmails.toRawMessage(email), ParserContext(ownerName = "Jean Mugisha"))
        assertTrue("result was $result", result is ParseResult.Parsed)
        val tx = (result as ParseResult.Parsed).transaction
        assertEquals("ALICE UWASE", tx.counterparty)
        assertEquals("2010 / 0220521", tx.externalId)
        assertEquals(0, java.math.BigDecimal("120000").compareTo(tx.balanceAfter))
        assertEquals("MUGISHA JEAN", tx.accountHolder)
    }
}

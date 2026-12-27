package app.myfinance.ingest.imap

import app.myfinance.ingest.imap.MimeText.Piece
import com.sun.mail.imap.protocol.BODYSTRUCTURE
import com.sun.mail.imap.protocol.FetchResponse
import com.sun.mail.imap.protocol.IMAPResponse
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

/** Emails as a mail server describes them (RFC 3501, 7.4.2), and their text as it is sent. */
class MimeTextTest {
    private fun text(kind: String, size: Int, charset: String = "utf-8", encoding: String = "QUOTED-PRINTABLE") =
        "(\"TEXT\" \"$kind\" (\"CHARSET\" \"$charset\") NIL NIL \"$encoding\" $size 2 NIL NIL NIL NIL)"

    private fun several(kind: String, vararg parts: String) = "(${parts.joinToString("")} \"$kind\" (\"BOUNDARY\" \"b\") NIL NIL NIL)"

    private val logo = "(\"IMAGE\" \"PNG\" (\"NAME\" \"logo.png\") \"<logo>\" NIL \"BASE64\" 5000 NIL (\"INLINE\" NIL) NIL NIL)"
    private val pdf = "(\"APPLICATION\" \"PDF\" (\"NAME\" \"a.pdf\") NIL NIL \"BASE64\" 9000 NIL (\"ATTACHMENT\" (\"FILENAME\" \"a.pdf\")) NIL NIL)"

    /** Where the app looks for the text of an email built like that, in this order. */
    private fun sections(structure: String): List<String> = pieces(structure).map { it.section }

    private fun pieces(structure: String): List<Piece> =
        MimeText.pieces(FetchResponse(IMAPResponse("* 1 FETCH (BODYSTRUCTURE $structure)")).getItem(BODYSTRUCTURE::class.java))

    @Test
    fun `the HTML is found under an empty plain-text copy, beside the logo`() {
        // How I&M's alerts are built: text first, then the HTML with the logo it shows.
        assertEquals(listOf("2.1"), sections(several("ALTERNATIVE", text("PLAIN", 0), several("RELATED", text("HTML", 900), logo))))
        // And the other way round.
        assertEquals(listOf("1.2"), sections(several("RELATED", several("ALTERNATIVE", text("PLAIN", 0), text("HTML", 900)), logo)))
    }

    @Test
    fun `HTML wins over plain text, and that is there in case the HTML has nothing in it`() {
        assertEquals(listOf("2", "1"), sections(several("ALTERNATIVE", text("PLAIN", 40), text("HTML", 900))))
        assertEquals(listOf("1.2", "1.1"), sections(several("MIXED", several("ALTERNATIVE", text("PLAIN", 1), text("HTML", 900)), pdf)))
    }

    @Test
    fun `an email in one part has its text at 1`() {
        assertEquals(listOf(Piece("1", "7BIT", "us-ascii")), pieces(text("plain", 40, "us-ascii", "7BIT")))
        assertEquals(listOf(Piece("1", "BASE64", "utf-8")), pieces(text("html", 40, encoding = "BASE64")))
        assertEquals(emptyList<String>(), sections(pdf))
    }

    @Test
    fun `text is read by the way it was sent`() {
        val html = "<p>Montant=15,000.00 à KIGALI</p>"
        assertEquals(html, MimeText.read(Piece("1", "QUOTED-PRINTABLE", "iso-8859-1"), "<p>Montant=3D15,000.00 =E0 KIG=\r\nALI</p>".toByteArray()))
        assertEquals(html, MimeText.read(Piece("1", "base64", "UTF-8"), Base64.getMimeEncoder().encode(html.toByteArray())))
        assertEquals(html, MimeText.read(Piece("1", "8BIT", "utf-8"), html.toByteArray()))
        assertEquals(html, MimeText.read(Piece("1", null, null), html.toByteArray()))
    }

    @Test
    fun `a charset or an encoding Java doesn't know stops nothing`() {
        assertEquals("Amount: 15,000.00", MimeText.read(Piece("1", "7BIT", "x-bank-ascii"), "Amount: 15,000.00".toByteArray()))
        assertEquals("Amount: 15,000.00", MimeText.read(Piece("1", "x-bank", "utf-8"), "Amount: 15,000.00".toByteArray()))
    }
}

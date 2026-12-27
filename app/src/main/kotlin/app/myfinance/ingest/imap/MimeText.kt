package app.myfinance.ingest.imap

import com.sun.mail.imap.protocol.BODYSTRUCTURE
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.charset.Charset
import javax.mail.MessagingException
import javax.mail.internet.MimeUtility

/**
 * Finds an alert's text in an email. Bank emails often carry a plain-text copy (sometimes empty) first, with the HTML
 * that holds the details one level deeper, beside the logo it shows. So the HTML is looked for everywhere before any
 * plain text is taken.
 */
object MimeText {
    /** A part of an email with text in it: where it is ("1.2"), and how it was made fit for sending. */
    data class Piece(val section: String, val encoding: String?, val charset: String?)

    /** The parts of an email that can have its text, the likeliest first. Empty ones are left out. */
    fun pieces(email: BODYSTRUCTURE): List<Piece> {
        val parts = parts(email, "", 0)
        return listOf("html", "plain").flatMap { kind ->
            parts.filter { (_, part) -> part.type.equals("text", ignoreCase = true) && part.subtype.equals(kind, ignoreCase = true) && part.size != 0 }
                .map { (section, part) -> Piece(section, part.encoding, part.cParams?.get("charset")) }
        }
    }

    /** An email in one part has it at "1"; in one with several, they count from there: "2", and "2.1" for the first inside that. */
    private fun parts(part: BODYSTRUCTURE, at: String, depth: Int): List<Pair<String, BODYSTRUCTURE>> = when {
        depth > MAX_DEPTH -> emptyList()
        part.isMulti -> part.bodies.orEmpty().toList().flatMapIndexed { i, inside ->
            parts(inside, if (at.isEmpty()) "${i + 1}" else "$at.${i + 1}", depth + 1)
        }
        else -> listOf(at.ifEmpty { "1" } to part)
    }

    /** The text of [piece], from its [bytes] as they were sent. */
    fun read(piece: Piece, bytes: ByteArray): String {
        val plain = try {
            MimeUtility.decode(ByteArrayInputStream(bytes), piece.encoding ?: "7bit").use { it.readBytes() }
        } catch (_: MessagingException) {
            bytes
        } catch (_: IOException) {
            bytes
        }
        return String(plain, charset(piece.charset))
    }

    /** The text's own charset when Java knows it, else UTF-8 (the alerts are plain ASCII). */
    private fun charset(name: String?): Charset =
        name?.let { runCatching { Charset.forName(MimeUtility.javaCharset(it)) }.getOrNull() } ?: Charsets.UTF_8

    /** Emails nest a few levels at most; this stops a malformed one from going on forever. */
    private const val MAX_DEPTH = 8
}

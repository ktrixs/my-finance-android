package app.myfinance.ingest.imap

import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import javax.mail.MessagingException
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.internet.ContentType
import javax.mail.internet.MimeUtility

/**
 * Finds an alert's text in an email. Bank emails often carry a plain-text copy (sometimes empty) first,
 * with the HTML that holds the details one level deeper, beside the logo it shows. So the HTML is looked
 * for everywhere before any plain text is taken.
 */
object MimeText {
    fun bodyOf(part: Part): String? = find(part, "text/html", 0) ?: find(part, "text/plain", 0)

    private fun find(part: Part, type: String, depth: Int): String? {
        if (depth > MAX_DEPTH) return null
        if (part.isMimeType("multipart/*")) {
            val multipart = try {
                part.content as? Multipart
            } catch (e: IOException) {
                null
            } catch (e: MessagingException) {
                null
            } ?: return null
            for (i in 0 until multipart.count) find(multipart.getBodyPart(i), type, depth + 1)?.let { return it }
            return null
        }
        if (!part.isMimeType(type)) return null
        return textOf(part)?.takeIf { it.isNotBlank() }
    }

    private fun textOf(part: Part): String? = try {
        when (val content = part.content) {
            is String -> content
            is InputStream -> content.use { decode(it.readBytes(), part) }
            else -> null
        }
    } catch (e: IOException) {
        // A charset name Java doesn't know, or no handler for the type on this phone: decode the bytes here.
        try {
            part.inputStream.use { decode(it.readBytes(), part) }
        } catch (e: IOException) {
            null
        } catch (e: MessagingException) {
            null
        }
    } catch (e: MessagingException) {
        null
    }

    /** The part's bytes in its own charset when Java knows it, else UTF-8 (the alerts are plain ASCII). */
    private fun decode(bytes: ByteArray, part: Part): String {
        val name = runCatching { ContentType(part.contentType).getParameter("charset") }.getOrNull()
        val charset = name?.let { runCatching { Charset.forName(MimeUtility.javaCharset(it)) }.getOrNull() } ?: Charsets.UTF_8
        return String(bytes, charset)
    }

    /** Emails nest a few levels at most; this stops a malformed one from going on forever. */
    private const val MAX_DEPTH = 8
}

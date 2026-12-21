package app.myfinance.ingest.imap

import com.sun.mail.imap.IMAPFolder
import java.time.Instant
import java.util.Date
import java.util.Properties
import javax.inject.Inject
import javax.mail.AuthenticationFailedException
import javax.mail.FetchProfile
import javax.mail.Folder
import javax.mail.Message
import javax.mail.MessagingException
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.Store
import javax.mail.internet.InternetAddress
import javax.mail.search.AndTerm
import javax.mail.search.ComparisonTerm
import javax.mail.search.FromStringTerm
import javax.mail.search.ReceivedDateTerm

/** One bank alert email as fetched: who sent it, its subject, its HTML (or text) and its Date header. */
data class AlertEmail(val from: String?, val subject: String?, val body: String, val sentAt: Instant)

/** Why Gmail could not be read. */
sealed class ImapProblem(message: String) : Exception(message) {
    class WrongPassword : ImapProblem("Gmail refused the email or app password.")

    class Unreachable(cause: Throwable) : ImapProblem("Could not reach Gmail: ${cause.message ?: cause.javaClass.simpleName}")
}

/**
 * Reads I&M alert emails over IMAP with a Gmail app password. Only messages from the bank's address are
 * searched for and downloaded; the rest of the mailbox is never fetched.
 */
class ImapAlertClient @Inject constructor() {
    /** Signs in and opens the mailbox, to check the email and app password. */
    fun verify(email: String, appPassword: String) {
        withStore(email, appPassword) { store -> allMailFolder(store).close() }
    }

    /** Alert emails from [senderDomain] received since [since], oldest first. */
    fun fetch(email: String, appPassword: String, since: Instant, senderDomain: String = BANK_DOMAIN): List<AlertEmail> =
        withStore(email, appPassword) { store ->
            val folder = allMailFolder(store)
            try {
                val term = AndTerm(FromStringTerm(senderDomain), ReceivedDateTerm(ComparisonTerm.GE, Date.from(since)))
                val found = folder.search(term)
                folder.fetch(found, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE); add(FetchProfile.Item.CONTENT_INFO) })
                found.mapNotNull { message -> toAlert(message) }
                    // ReceivedDateTerm matches whole days, so trim to the exact moment.
                    .filter { !it.sentAt.isBefore(since) }
                    .sortedBy { it.sentAt }
            } finally {
                folder.close(false)
            }
        }

    private fun <T> withStore(email: String, appPassword: String, block: (Store) -> T): T {
        val session = Session.getInstance(
            Properties().apply {
                put("mail.store.protocol", "imaps")
                put("mail.imaps.host", HOST)
                put("mail.imaps.port", PORT.toString())
                put("mail.imaps.ssl.enable", "true")
                put("mail.imaps.ssl.checkserveridentity", "true")
                put("mail.imaps.connectiontimeout", "20000")
                put("mail.imaps.timeout", "60000")
            },
        )
        val store = session.getStore("imaps")
        try {
            // Google shows app passwords in groups of four ("abcd efgh ijkl mnop"); the spaces are not part of it.
            store.connect(HOST, PORT, email.trim(), appPassword.replace(" ", ""))
            return block(store)
        } catch (e: AuthenticationFailedException) {
            throw ImapProblem.WrongPassword()
        } catch (e: MessagingException) {
            throw ImapProblem.Unreachable(e)
        } finally {
            try {
                store.close()
            } catch (_: MessagingException) {
                // Already disconnected.
            }
        }
    }

    /** Gmail's "All Mail", found by its special-use flag because its name depends on the account's language. */
    private fun allMailFolder(store: Store): Folder {
        val all = store.defaultFolder.list("*").firstOrNull { folder ->
            (folder as? IMAPFolder)?.attributes?.any { it.equals("\\All", ignoreCase = true) } == true
        }
        return (all ?: store.getFolder("INBOX")).apply { open(Folder.READ_ONLY) }
    }

    private fun toAlert(message: Message): AlertEmail? {
        val sentAt = (message.sentDate ?: message.receivedDate)?.toInstant() ?: return null
        val from = (message.from?.firstOrNull() as? InternetAddress)?.address
        val body = bodyOf(message) ?: return null
        return AlertEmail(from = from, subject = message.subject, body = body, sentAt = sentAt)
    }

    /** The HTML part when there is one, else the plain text. */
    private fun bodyOf(part: Part): String? {
        if (part.isMimeType("text/html")) return part.content as? String
        if (part.isMimeType("text/plain")) return part.content as? String
        if (part.isMimeType("multipart/*")) {
            val multipart = part.content as? Multipart ?: return null
            val parts = (0 until multipart.count).map { multipart.getBodyPart(it) }
            parts.firstOrNull { it.isMimeType("text/html") }?.let { return it.content as? String }
            for (child in parts) bodyOf(child)?.let { return it }
        }
        return null
    }

    companion object {
        const val HOST = "imap.gmail.com"
        const val PORT = 993

        /** I&M Bank Rwanda sends its alerts from this domain (iMbanking@imbank.co.rw). */
        const val BANK_DOMAIN = "imbank.co.rw"
    }
}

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
import javax.mail.Session
import javax.mail.Store
import javax.mail.internet.InternetAddress
import javax.mail.search.AndTerm
import javax.mail.search.ComparisonTerm
import javax.mail.search.FromStringTerm
import javax.mail.search.ReceivedDateTerm
import javax.mail.search.SubjectTerm

/** Which emails to read: those of one sender, or with [subject] only the ones whose subject has it. */
data class MailSearch(val sender: String, val subject: String? = null) {
    companion object {
        /** I&M Bank Rwanda sends its alerts from this domain (IMebanking@imbank.co.rw). */
        val BANK = MailSearch("imbank.co.rw")
    }
}

/** One alert email as fetched: who sent it, its subject, its HTML (or text) and its Date header. */
data class AlertEmail(val from: String?, val subject: String?, val body: String, val sentAt: Instant)

/** Why Gmail could not be read. */
sealed class ImapProblem(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class WrongPassword : ImapProblem(WRONG_PASSWORD)

    class Unreachable(cause: Throwable) : ImapProblem("Could not reach Gmail: ${cause.message ?: cause.javaClass.simpleName}", cause)

    /** The connection went away while emails were being read. What came before is kept. */
    class Dropped(cause: Throwable?) :
        ImapProblem("The connection to Gmail dropped while reading your alerts.", cause)

    companion object {
        const val WRONG_PASSWORD = "Gmail refused the email or app password."
    }
}

/** Where the mailbox is: Gmail, or a stand-in when the app is tested. */
data class MailServer(val host: String, val port: Int, val encrypted: Boolean) {
    companion object {
        val GMAIL = MailServer("imap.gmail.com", 993, encrypted = true)
    }
}

/**
 * Reads I&M's alert emails over IMAP with a Gmail app password and, once you turned that on, Binance's about card
 * payments. Only what a [MailSearch] asks for is searched for and downloaded; the rest of the mailbox is never fetched.
 */
class ImapAlertClient(private val server: MailServer) {
    @Inject constructor() : this(MailServer.GMAIL)

    /** Signs in and opens the mailbox, to check the email and app password. */
    fun verify(email: String, appPassword: String) {
        withStore(email, appPassword) { store -> allMailFolder(store).close() }
    }

    /**
     * Reads the emails [search] asks for that were received since [since], oldest first, and hands them to [onRead] a
     * few at a time, so that what was read before a connection drops isn't lost. Returns how many there were.
     */
    suspend fun read(
        email: String,
        appPassword: String,
        since: Instant,
        search: MailSearch = MailSearch.BANK,
        onRead: suspend (List<AlertEmail>) -> Unit,
    ): Int = withStore(email, appPassword) { store ->
        val folder = allMailFolder(store)
        try {
            val terms = listOfNotNull(
                FromStringTerm(search.sender),
                search.subject?.let { SubjectTerm(it) },
                ReceivedDateTerm(ComparisonTerm.GE, Date.from(since)),
            )
            val found = folder.search(AndTerm(terms.toTypedArray()))
            folder.fetch(found, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE); add(FetchProfile.Item.CONTENT_INFO) })
            // The search goes by whole days, so trim to the exact moment.
            val wanted = found.mapNotNull { message -> sentAt(message)?.takeIf { !it.isBefore(since) }?.let { it to message } }
                .sortedBy { (sentAt, _) -> sentAt }
            for (batch in wanted.chunked(BATCH)) onRead(batch.map { (sentAt, message) -> toAlert(folder, message, sentAt) })
            wanted.size
        } finally {
            closeQuietly { folder.close(false) }
        }
    }

    private inline fun <T> withStore(email: String, appPassword: String, block: (Store) -> T): T {
        val protocol = if (server.encrypted) "imaps" else "imap"
        val session = Session.getInstance(
            Properties().apply {
                put("mail.store.protocol", protocol)
                put("mail.$protocol.host", server.host)
                put("mail.$protocol.port", server.port.toString())
                put("mail.imaps.ssl.enable", "true")
                put("mail.imaps.ssl.checkserveridentity", "true")
                put("mail.$protocol.connectiontimeout", "20000")
                put("mail.$protocol.timeout", "60000")
            },
        )
        val store = session.getStore(protocol)
        try {
            // Google shows app passwords in groups of four ("abcd efgh ijkl mnop"); the spaces are not part of it.
            store.connect(server.host, server.port, email.trim(), appPassword.replace(" ", ""))
            return block(store)
        } catch (e: AuthenticationFailedException) {
            throw ImapProblem.WrongPassword()
        } catch (e: MessagingException) {
            throw ImapProblem.Unreachable(e)
        } finally {
            closeQuietly { store.close() }
        }
    }

    private inline fun closeQuietly(close: () -> Unit) {
        try {
            close()
        } catch (_: MessagingException) {
            // Already disconnected.
        } catch (_: IllegalStateException) {
            // The connection took the folder with it.
        }
    }

    /** Gmail's "All Mail", found by its special-use flag because its name depends on the account's language. */
    private fun allMailFolder(store: Store): Folder {
        val all = store.defaultFolder.list("*").firstOrNull { folder ->
            (folder as? IMAPFolder)?.attributes?.any { it.equals("\\All", ignoreCase = true) } == true
        }
        return (all ?: store.getFolder("INBOX")).apply { open(Folder.READ_ONLY) }
    }

    private fun sentAt(message: Message): Instant? = (message.sentDate ?: message.receivedDate)?.toInstant()

    /**
     * An email whose text comes back empty is either really empty or was cut off by a connection that is gone.
     * Asking whether the folder is still open sends Gmail a line, so it tells the two apart; taking the second for the
     * first would save the payment from its subject alone, without who it went to.
     */
    private fun toAlert(folder: Folder, message: Message, sentAt: Instant): AlertEmail {
        val from = (message.from?.firstOrNull() as? InternetAddress)?.address
        var problem: MessagingException? = null
        val body = try {
            MimeText.bodyOf(message).orEmpty()
        } catch (e: MessagingException) {
            problem = e
            ""
        }
        if (body.isBlank() && !folder.isOpen) throw ImapProblem.Dropped(problem)
        return AlertEmail(from = from, subject = message.subject, body = body, sentAt = sentAt)
    }

    companion object {
        /** Emails read before they are saved. */
        private const val BATCH = 20
    }
}

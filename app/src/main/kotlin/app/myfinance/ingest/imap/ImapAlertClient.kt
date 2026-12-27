package app.myfinance.ingest.imap

import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPStore
import java.time.Instant
import java.util.Properties
import javax.inject.Inject
import javax.mail.AuthenticationFailedException
import javax.mail.Folder
import javax.mail.FolderNotFoundException
import javax.mail.MessagingException
import javax.mail.Session

/** Which emails to read: those of one sender, or with [subject] only the ones whose subject has it. */
data class MailSearch(val sender: String, val subject: String? = null) {
    companion object {
        /** I&M Bank Rwanda sends its alerts from this domain (IMebanking@imbank.co.rw). */
        val BANK = MailSearch("imbank.co.rw")
    }
}

/**
 * One alert email as fetched: who sent it, its subject, its HTML (or text) and its Date header. [uid] is its number in
 * the mailbox, which stays its own.
 */
data class AlertEmail(val from: String?, val subject: String?, val body: String, val sentAt: Instant, val uid: Long = 0)

/** Why Gmail could not be read. */
sealed class ImapProblem(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class WrongPassword : ImapProblem(WRONG_PASSWORD)

    class Unreachable(cause: Throwable) : ImapProblem("Could not reach Gmail.", cause)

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
 * Signs in to Gmail over IMAP with an app password, for I&M's alert emails and, once you turned that on, Binance's about
 * card payments. Only what a [MailSearch] asks for is searched for and downloaded; the rest of the mailbox is never
 * fetched.
 */
class ImapAlertClient(private val server: MailServer) {
    @Inject constructor() : this(MailServer.GMAIL)

    /** Signs in and opens the mailbox, to check the email and app password. */
    suspend fun verify(email: String, appPassword: String) = open(email, appPassword).use { }

    /**
     * Signs in and opens the folder that has all mail. [folder] is what it was called the last time, which saves asking.
     * Throws an [ImapProblem] when that doesn't work.
     */
    suspend fun open(email: String, appPassword: String, folder: String? = null): AlertMailbox {
        val line = MailLine()
        try {
            return line.waitFor {
                val store = session(line).getStore(protocol) as IMAPStore
                // Google shows app passwords in groups of four ("abcd efgh ijkl mnop"); the spaces are not part of it.
                store.connect(server.host, server.port, email.trim(), appPassword.replace(" ", ""))
                AlertMailbox(store, folder?.let { store.opened(it) } ?: store.allMail(), line)
            }
        } catch (e: AuthenticationFailedException) {
            line.hangUp()
            throw if (BUSY.containsMatchIn(e.message.orEmpty())) ImapProblem.Unreachable(e) else ImapProblem.WrongPassword()
        } catch (e: MessagingException) {
            line.hangUp()
            throw ImapProblem.Unreachable(e)
        }
    }

    private val protocol = if (server.encrypted) "imaps" else "imap"

    private fun session(line: MailLine): Session = Session.getInstance(
        Properties().apply {
            put("mail.store.protocol", protocol)
            put("mail.$protocol.host", server.host)
            put("mail.$protocol.port", server.port.toString())
            put("mail.imaps.ssl.enable", "true")
            put("mail.imaps.ssl.checkserveridentity", "true")
            put("mail.$protocol.connectiontimeout", "15000")
            put("mail.$protocol.timeout", "30000")
            // Its plain sockets are made here, to be able to close them. JavaMail encrypts what goes over them.
            put("mail.$protocol.socketFactory", line)
            put("mail.$protocol.socketFactory.fallback", "false")
        },
    )

    /** The folder of that name, or null when it is called something else now. */
    private fun IMAPStore.opened(name: String): IMAPFolder? = try {
        (getFolder(name) as IMAPFolder).apply { open(Folder.READ_ONLY) }
    } catch (_: FolderNotFoundException) {
        null
    }

    /** Gmail's "All Mail", found by its special-use flag because its name depends on the account's language. */
    private fun IMAPStore.allMail(): IMAPFolder {
        val all = defaultFolder.list("*").firstOrNull { folder ->
            (folder as? IMAPFolder)?.attributes?.any { it.equals("\\All", ignoreCase = true) } == true
        }
        return ((all ?: getFolder("INBOX")) as IMAPFolder).apply { open(Folder.READ_ONLY) }
    }

    private companion object {
        /** Gmail also refuses a sign-in for a while when it is too busy, or was asked too much; the password is right then. */
        val BUSY = Regex("simultaneous|limits|unavailable|temporary|system error|try again", RegexOption.IGNORE_CASE)
    }
}

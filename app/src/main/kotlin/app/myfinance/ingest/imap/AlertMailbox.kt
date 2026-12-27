package app.myfinance.ingest.imap

import com.sun.mail.iap.Argument
import com.sun.mail.iap.Response
import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPStore
import com.sun.mail.imap.protocol.BODY
import com.sun.mail.imap.protocol.BODYSTRUCTURE
import com.sun.mail.imap.protocol.ENVELOPE
import com.sun.mail.imap.protocol.FetchResponse
import com.sun.mail.imap.protocol.IMAPProtocol
import com.sun.mail.imap.protocol.IMAPResponse
import com.sun.mail.imap.protocol.INTERNALDATE
import com.sun.mail.imap.protocol.Item
import com.sun.mail.imap.protocol.UID
import com.sun.mail.imap.protocol.UIDSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.mail.MessagingException
import javax.mail.internet.MimeUtility
import kotlin.time.Duration

/**
 * A mailbox you are signed in to, open for reading: see [use]. Every question to Gmail takes a trip there and
 * back, a tenth of a second or two on a phone, so each of these asks for all it needs at once. Throws
 * [ImapProblem.Dropped] when the connection is gone, and is of no use after that.
 */
class AlertMailbox internal constructor(
    private val store: IMAPStore,
    private val folder: IMAPFolder,
    private val line: MailLine,
) {
    /** What the folder with all mail is called, for opening it without asking the next time. */
    val folderName: String = folder.fullName

    /** As long as this is the same, so are the emails' numbers. */
    val validity: Long = folder.uidValidity

    /** The emails that came with nothing in them, as when a connection breaks: another connection may bring more. */
    val empty: MutableSet<Long> = HashSet()

    /** How many emails there were the last time that somebody looked. */
    private var count = folder.messageCount

    /** The numbers of the emails that [search] asks for, received since the day of [since], the oldest first. */
    suspend fun find(search: MailSearch, since: Instant): List<Long> = ask { gmail ->
        val words = Argument().writeAtom("FROM").writeString(search.sender)
        search.subject?.let { words.writeAtom("SUBJECT").writeString(it) }
        words.writeAtom("SINCE").writeAtom(DAY.format(since))
        gmail.answers("UID SEARCH", words).filter { it is IMAPResponse && it.keyEquals("SEARCH") }
            .flatMap { found -> generateSequence { found.readLong().takeIf { it != -1L } }.toList() }
            .sorted()
    }

    /** The emails with these numbers, by when they were sent. One that has been deleted is left out. */
    suspend fun read(uids: List<Long>): List<AlertEmail> = if (uids.isEmpty()) emptyList() else ask { gmail ->
        val emails = gmail.fetch(uids, "ENVELOPE INTERNALDATE BODYSTRUCTURE", ENVELOPE::class.java).mapNotNull { (uid, envelope, answer) ->
            val sentAt = envelope.date ?: answer.getItem(INTERNALDATE::class.java)?.date ?: return@mapNotNull null
            val pieces = answer.getItem(BODYSTRUCTURE::class.java)?.let(MimeText::pieces).orEmpty()
            Found(uid, envelope, sentAt.toInstant(), pieces)
        }
        val texts = texts(gmail, emails)
        emails.sortedWith(compareBy({ it.sentAt }, { it.uid })).map { it.email(texts[it.uid].orEmpty()) }
    }

    /** What [emails] say, by their numbers. Nearly all of them have it in the same place, so one question brings them all. */
    private fun texts(gmail: IMAPProtocol, emails: List<Found>): Map<Long, String> {
        val texts = HashMap<Long, String>()
        var left = emails.filter { it.pieces.isNotEmpty() }
        while (left.isNotEmpty()) {
            for ((section, alike) in left.groupBy { it.pieces.first().section }) {
                val pieces = alike.associate { it.uid to it.pieces.first() }
                for ((uid, body) in gmail.fetch(alike.map { it.uid }, "BODY.PEEK[$section]", BODY::class.java)) {
                    val bytes = body.byteArrayInputStream?.readBytes() ?: continue
                    texts[uid] = MimeText.read(pieces[uid] ?: continue, bytes)
                }
            }
            left = left.filter { texts[it.uid].isNullOrBlank() }.map { it.copy(pieces = it.pieces.drop(1)) }.filter { it.pieces.isNotEmpty() }
        }
        return texts
    }

    /**
     * Waits until an email comes in, whoever it is from, and tells whether one did: false after [atMost]. Gmail says so
     * by itself within a second or two; should it not, the next look brings the same.
     */
    suspend fun awaitNews(atMost: Duration): Boolean {
        if (hasNews()) return true
        if (ask { gmail -> gmail.hasCapability("IDLE") }) {
            coroutineScope {
                val waiting = async { wait { folder.idle(true) } }
                // Any question ends the waiting.
                while (withTimeoutOrNull(atMost) { waiting.join() } == null) askForNews()
            }
        } else {
            delay(atMost)
        }
        askForNews()
        return hasNews()
    }

    private suspend fun hasNews(): Boolean {
        val before = count
        count = ask { folder.messageCount }
        return count > before
    }

    /** Has to come before a search that is to find something new: Gmail searches in what it knew the last time it was asked. */
    private suspend fun askForNews() {
        ask { gmail -> gmail.answers("NOOP") }
    }

    /** Runs [block], and signs out after it. */
    suspend fun <T> use(block: suspend (AlertMailbox) -> T): T = try {
        block(this)
    } catch (e: CancellationException) {
        line.hangUp()
        throw e
    } finally {
        withContext(NonCancellable + Dispatchers.IO) { signOut() }
    }

    /** After hanging up there is nobody left to say it to, and it takes no time. */
    private fun signOut() {
        try {
            store.close()
        } catch (_: MessagingException) {
            // Already disconnected.
        } catch (_: IllegalStateException) {
            // The connection took the folder with it.
        } finally {
            line.hangUp()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> ask(question: (IMAPProtocol) -> T): T = wait { folder.doCommand { gmail -> question(gmail) } as T }

    private suspend fun <T> wait(answer: () -> T): T = try {
        line.waitFor(answer)
    } catch (e: MessagingException) {
        throw ImapProblem.Dropped(e)
    }

    /**
     * What Gmail answers about the emails with these numbers, with the [item] of each. An answer without one says something
     * else, for instance that you have just read that email on another device.
     */
    private fun <T : Item> IMAPProtocol.fetch(uids: List<Long>, what: String, item: Class<T>): List<Answer<T>> =
        answers("UID FETCH ${UIDSet.toString(UIDSet.createUIDSets(uids.toLongArray()))} (UID $what)")
            .filterIsInstance<FetchResponse>()
            .mapNotNull { Answer(it.getItem(UID::class.java)?.uid ?: return@mapNotNull null, it.getItem(item) ?: return@mapNotNull null, it) }

    /** Throws when Gmail refuses, or when the connection goes before it has answered in full. */
    private fun IMAPProtocol.answers(command: String, words: Argument? = null): Array<Response> {
        val answers = command(command, words)
        notifyResponseHandlers(answers)
        handleResult(answers.last())
        return answers
    }

    private data class Answer<T>(val uid: Long, val item: T, val all: FetchResponse)

    /** An email before its text has been asked for, and the [pieces] that can have it, the likeliest first. */
    private data class Found(val uid: Long, val envelope: ENVELOPE, val sentAt: Instant, val pieces: List<MimeText.Piece>) {
        fun email(text: String) = AlertEmail(
            from = envelope.from?.firstOrNull()?.address,
            subject = envelope.subject?.let { MimeUtility.decodeText(MimeUtility.unfold(it)) },
            body = text,
            sentAt = sentAt,
            uid = uid,
        )
    }

    private companion object {
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.US).withZone(ZoneOffset.UTC)
    }
}

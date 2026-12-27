package app.myfinance.ingest.imap

import java.io.BufferedReader
import java.io.Closeable
import java.io.OutputStream
import java.net.Socket
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong
import javax.net.ServerSocketFactory
import javax.net.ssl.SSLServerSocketFactory
import kotlin.concurrent.thread

/**
 * As much of a mail server as the app talks to, on this computer: it lists its folders, finds emails in the one with
 * all mail by the words in their sender and subject and their day, and sends their HTML. Like Gmail it tells of an
 * email that comes in while the app waits for one, and looks for new ones only after it has said that there are any.
 * With [sockets] that encrypt, the app has to talk to it the way it talks to Gmail.
 */
class FakeMailbox(emails: List<AlertEmail>, sockets: ServerSocketFactory = ServerSocketFactory.getDefault()) : Closeable {
    /** Makes it cut the connection once that many emails have been sent. */
    @Volatile var dropAfter: Int? = null

    /** How long each answer takes, as over a phone's connection. */
    @Volatile var answerMs = 0L

    /** Off for a server that says nothing by itself about new emails, only when asked. */
    @Volatile var tells = true

    /** Off for a server that nobody can wait at for new emails. */
    @Volatile var waits = true

    /** How many searches a new email is left out of at first: a mailbox can take a moment to know what is in one. */
    @Volatile var searchesBehind = 0

    /** What the folder with all mail is called, which goes by the language of the mailbox. */
    @Volatile var allMail = "[Gmail]/All Mail"

    /** A server gives this another value when its emails' numbers no longer mean the same, and each mailbox has its own. */
    @Volatile var uidValidity = VALIDITIES.incrementAndGet()

    /** Why it lets nobody in, as Gmail words it: [WRONG_PASSWORD] once the app password was taken back. */
    @Volatile var refusal: String? = null

    /** Emails whose HTML was asked for, over all connections: 1 for the first. */
    val sent = CopyOnWriteArrayList<Int>()

    /** What it was asked, over all connections. */
    val asked = CopyOnWriteArrayList<String>()

    /** How often the app signed in. */
    val signIns: Int get() = asked.count { it.startsWith("LOGIN") }

    private val emails = CopyOnWriteArrayList(emails)
    private val lines = CopyOnWriteArrayList<Line>()
    private val socket = sockets.createServerSocket(0)
    val server = MailServer("localhost", socket.localPort, encrypted = sockets is SSLServerSocketFactory)

    /** How many connections are open. */
    val connections: Int get() = lines.size

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    val line = Line(client)
                    lines += line
                    runCatching { client.use { line.serve() } }
                    lines -= line
                }
            }
        }
    }

    /** An email comes in. */
    fun deliver(email: AlertEmail) {
        emails += email
        lines.forEach { it.hear() }
    }

    /** Every connection goes away, as when the phone leaves its network. */
    fun hangUp() = lines.forEach { runCatching { it.client.close() } }

    override fun close() {
        socket.close()
        hangUp()
    }

    /** One connection. */
    private inner class Line(val client: Socket) {
        private val out: OutputStream = client.getOutputStream()
        private var waiting = false
        private var open = false

        /** How many emails this connection has been told of. */
        private var told = 0
        private var searches = 0

        @Synchronized
        fun hear() {
            if (waiting && tells) runCatching { tell() }
        }

        private fun tell() {
            if (told == emails.size) return
            told = emails.size
            searches = 0
            say("* $told EXISTS")
        }

        fun serve() {
            val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            // A connection takes a few trips before the first word: to open it, and to encrypt it.
            Thread.sleep(answerMs * TRIPS_TO_CONNECT)
            say("* OK ready")
            while (true) {
                val (tag, command) = input.command() ?: return
                asked += command
                if (answerMs > 0) Thread.sleep(answerMs)
                if (!answer(tag, command, input)) return
            }
        }

        /** False once the connection is to end. */
        private fun answer(tag: String, command: String, input: BufferedReader): Boolean {
            when (command.removePrefix("UID ").substringBefore(' ').uppercase(Locale.ROOT)) {
                "CAPABILITY" -> say("* CAPABILITY IMAP4rev1" + if (waits) " IDLE" else "")
                "LOGIN" -> refusal?.let {
                    say("$tag NO $it")
                    return true
                }
                "LIST" -> {
                    val name = command.substringAfter("\"\" ").trim('"')
                    if (name in listOf("*", "INBOX")) say("* LIST (\\HasNoChildren) \"/\" \"INBOX\"")
                    if (name in listOf("*", allMail)) say("* LIST (\\HasNoChildren \\All) \"/\" \"$allMail\"")
                }
                "EXAMINE", "SELECT" -> {
                    if (command.substringAfter(' ').trim('"') != allMail) {
                        say("$tag NO [NONEXISTENT] Unknown Mailbox (Failure)")
                        return true
                    }
                    open = true
                    told = emails.size
                    say("* FLAGS (\\Seen)")
                    say("* OK [UIDVALIDITY $uidValidity] ok")
                    say("* $told EXISTS")
                    say("* 0 RECENT")
                    say("* OK [UIDNEXT ${uid(told + 1)}] ok")
                }
                "NOOP" -> if (open) synchronized(this) { tell() }
                "IDLE" -> {
                    synchronized(this) {
                        say("+ idling")
                        waiting = true
                        if (tells) tell()
                    }
                    val end = input.readLine() ?: return false
                    check(end == "DONE") { end }
                    if (answerMs > 0) Thread.sleep(answerMs)
                    synchronized(this) { waiting = false }
                }
                "SEARCH" -> {
                    // One that has just come in, and that the search doesn't know yet.
                    val known = if (searches++ < searchesBehind) told - 1 else told
                    val found = (1..known).filter { emails[it - 1].fits(command) }
                    say("* SEARCH" + found.joinToString("") { " ${if (command.startsWith("UID ")) uid(it) else it}" })
                }
                "FETCH" -> if (!fetch(command)) return false
                "LOGOUT" -> {
                    say("* BYE bye")
                    say("$tag OK done")
                    return false
                }
            }
            say("$tag OK done")
            return true
        }

        private fun fetch(command: String): Boolean {
            val byUid = command.startsWith("UID ")
            val (set, what) = command.removePrefix("UID ").removePrefix("FETCH ").let { it.substringBefore(' ') to it.substringAfter(' ') }
            val numbers = numbers(set, byUid)
            val section = SECTION.find(what)
            for (number in numbers) {
                val email = emails[number - 1]
                val uid = if (byUid || "UID" in what) "UID ${uid(number)} " else ""
                if (section == null) {
                    say("* $number FETCH ($uid${if ("ENVELOPE" in what) described(number, email) else ""})")
                } else {
                    if (dropAfter == 0) return false
                    dropAfter = dropAfter?.minus(1)
                    sent += number
                    say(section, number, uid, if (section.groupValues[1] == HTML) quoted(email.body) else "")
                }
            }
            return true
        }

        private fun numbers(set: String, byUid: Boolean): List<Int> = set.split(',').flatMap { range ->
            val (from, to) = range.substringBefore(':') to range.substringAfter(':')
            val number = { text: String -> if (text == "*") told else text.toInt() - if (byUid) FIRST_UID - 1 else 0 }
            (number(from)..number(to)).filter { it in 1..told }
        }

        /** The part asked for, or a piece of it: "BODY[1.2]<0.16384>". */
        private fun say(part: MatchResult, number: Int, uid: String, text: String) {
            val start = part.groupValues[2].toIntOrNull()
            val bytes = text.toByteArray(Charsets.ISO_8859_1).drop(start ?: 0).take(part.groupValues[3].toIntOrNull() ?: Int.MAX_VALUE).toByteArray()
            val origin = if (start == null) "" else "<$start>"
            out.write("* $number FETCH (${uid}BODY[${part.groupValues[1]}]$origin {${bytes.size}}\r\n".toByteArray(Charsets.ISO_8859_1))
            out.write(bytes)
            say(")")
        }

        private fun say(text: String) {
            out.write("$text\r\n".toByteArray(Charsets.ISO_8859_1))
            out.flush()
        }
    }

    private fun AlertEmail.fits(search: String): Boolean {
        val asked = { name: String -> Regex("""\b$name (?:"([^"]*)"|(\S+))""").find(search)?.groupValues?.drop(1)?.first { it.isNotEmpty() } }
        val since = asked("SINCE")?.let { LocalDate.parse(it, SEARCH_DAY) }
        return listOf("FROM" to from, "SUBJECT" to subject).all { (name, text) -> text.orEmpty().contains(asked(name).orEmpty(), ignoreCase = true) } &&
            (since == null || !sentAt.atOffset(ZoneOffset.UTC).toLocalDate().isBefore(since))
    }

    private fun BufferedReader.command(): Pair<String, String>? {
        val line = readLine() ?: return null
        return line.substringBefore(' ') to line.substringAfter(' ')
    }

    /**
     * An email as the bank sends it: a plain text with nothing in it beside the HTML, and both beside the logo that the
     * HTML shows.
     */
    private fun described(number: Int, email: AlertEmail): String {
        val date = email.sentAt.atOffset(ZoneOffset.UTC)
        val from = "((NIL NIL \"${email.from!!.substringBefore('@')}\" \"${email.from!!.substringAfter('@')}\"))"
        val html = quoted(email.body)
        val plain = "(\"TEXT\" \"PLAIN\" (\"CHARSET\" \"utf-8\") NIL NIL \"7BIT\" 0 0 NIL NIL NIL)"
        val rich = "(\"TEXT\" \"HTML\" (\"CHARSET\" \"utf-8\") NIL NIL \"QUOTED-PRINTABLE\" ${html.length} ${html.count { it == '\n' }} NIL NIL NIL)"
        val both = "($plain$rich \"ALTERNATIVE\" (\"BOUNDARY\" \"b2\") NIL NIL)"
        val logo = "(\"IMAGE\" \"PNG\" (\"NAME\" \"logo.png\") \"<logo>\" NIL \"BASE64\" 5000 NIL (\"INLINE\" NIL) NIL)"
        return "ENVELOPE (\"${HEADER_DATE.format(date)}\" \"${email.subject}\" $from $from $from NIL NIL NIL NIL \"<$number@bank>\") " +
            "INTERNALDATE \"${INTERNAL_DATE.format(date)}\" RFC822.SIZE ${html.length + 6_000} " +
            "BODYSTRUCTURE ($both$logo \"RELATED\" (\"BOUNDARY\" \"b1\") NIL NIL)"
    }

    companion object {
        const val WRONG_PASSWORD = "[AUTHENTICATIONFAILED] Invalid credentials (Failure)"

        /** An email's lasting number is another than its place in the folder. */
        const val FIRST_UID = 501

        fun uid(number: Int): Int = FIRST_UID + number - 1

        private val VALIDITIES = AtomicLong()

        /** Where an email's HTML is; see [described]. */
        private const val HTML = "1.2"
        private const val TRIPS_TO_CONNECT = 3
        private val SECTION = Regex("""BODY(?:\.PEEK)?\[([^]]*)](?:<(\d+)\.(\d+)>)?""")
        private val SEARCH_DAY = DateTimeFormatter.ofPattern("d-MMM-yyyy", Locale.US)
        private val HEADER_DATE = DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss Z", Locale.US)
        private val INTERNAL_DATE = DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm:ss Z", Locale.US)

        /** As emails carry text: what isn't plain ASCII, and "=", by its number. */
        private fun quoted(text: String): String = text.toByteArray(Charsets.UTF_8).joinToString("") { byte ->
            val code = byte.toInt() and 0xFF
            if (code == '='.code || code > 126) "=%02X".format(code) else code.toChar().toString()
        }
    }
}

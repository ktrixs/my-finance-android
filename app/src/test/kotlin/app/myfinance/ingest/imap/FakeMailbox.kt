package app.myfinance.ingest.imap

import java.io.BufferedReader
import java.io.Closeable
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.concurrent.thread

/**
 * As much of a mail server as the app talks to, on this computer: it lists one folder, finds emails in it by the words
 * in their sender and subject, whatever their day, and sends their HTML. [dropAfter] makes it cut the connection once
 * that many emails have been sent.
 */
class FakeMailbox(private val emails: List<AlertEmail>) : Closeable {
    var dropAfter: Int? = null

    /** Emails whose HTML was asked for, over all connections. */
    val sent = ArrayList<Int>()

    private val socket = ServerSocket(0)
    val server = MailServer("127.0.0.1", socket.localPort, encrypted = false)

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { client.use(::serve) } }
            }
        }
    }

    override fun close() = socket.close()

    private fun serve(client: Socket) {
        val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val out = client.getOutputStream()
        out.line("* OK ready")
        var served = 0
        while (true) {
            val (tag, command) = input.command() ?: return
            when (command.substringBefore(' ').uppercase(Locale.ROOT)) {
                "CAPABILITY" -> out.line("* CAPABILITY IMAP4rev1")
                "LIST" -> out.line("* LIST (\\HasNoChildren \\All) \"/\" \"All Mail\"")
                "EXAMINE", "SELECT" -> {
                    out.line("* FLAGS (\\Seen)")
                    out.line("* ${emails.size} EXISTS")
                    out.line("* 0 RECENT")
                    out.line("* OK [UIDVALIDITY 1] ok")
                }
                "SEARCH" -> out.line("* SEARCH" + emails.indices.filter { emails[it].fits(command) }.joinToString("") { " ${it + 1}" })
                "FETCH" -> {
                    if ("ENVELOPE" in command) {
                        emails.forEachIndexed { i, email -> out.line(envelope(i + 1, email)) }
                    } else {
                        if (served == dropAfter) return
                        served++
                        val number = command.split(' ')[1].toInt()
                        sent += number
                        out.html(number, emails[number - 1].body, command)
                    }
                }
                "LOGOUT" -> {
                    out.line("* BYE bye")
                    out.line("$tag OK done")
                    return
                }
            }
            out.line("$tag OK done")
        }
    }

    private fun AlertEmail.fits(search: String): Boolean = listOf("FROM" to from, "SUBJECT" to subject).all { (name, text) ->
        val words = Regex("""\b$name (?:"([^"]*)"|(\S+))""").find(search)?.groupValues?.drop(1)?.first { it.isNotEmpty() }
        words == null || text.orEmpty().contains(words, ignoreCase = true)
    }

    private fun BufferedReader.command(): Pair<String, String>? {
        val line = readLine() ?: return null
        return line.substringBefore(' ') to line.substringAfter(' ')
    }

    private fun OutputStream.line(text: String) {
        write("$text\r\n".toByteArray(Charsets.ISO_8859_1))
        flush()
    }

    /** The part of the text asked for: "BODY[TEXT]<0.16384>". */
    private fun OutputStream.html(number: Int, html: String, command: String) {
        val from = Regex("""<(\d+)\.(\d+)>""").find(command)
        val start = from?.groupValues?.get(1)?.toInt() ?: 0
        val length = from?.groupValues?.get(2)?.toInt() ?: Int.MAX_VALUE
        val bytes = html.toByteArray(Charsets.ISO_8859_1).drop(start).take(length).toByteArray()
        val origin = if (from == null) "" else "<$start>"
        write("* $number FETCH (BODY[TEXT]$origin {${bytes.size}}\r\n".toByteArray(Charsets.ISO_8859_1))
        write(bytes)
        line(")")
    }

    private fun envelope(number: Int, email: AlertEmail): String {
        val date = email.sentAt.atOffset(ZoneOffset.UTC)
        val from = "((NIL NIL \"${email.from!!.substringBefore('@')}\" \"${email.from!!.substringAfter('@')}\"))"
        val size = email.body.toByteArray(Charsets.ISO_8859_1).size
        val lines = email.body.count { it == '\n' }
        return "* $number FETCH (ENVELOPE (\"${HEADER_DATE.format(date)}\" \"${email.subject}\" $from $from $from NIL NIL NIL NIL \"<$number@bank>\") " +
            "INTERNALDATE \"${INTERNAL_DATE.format(date)}\" RFC822.SIZE $size " +
            "BODYSTRUCTURE (\"TEXT\" \"HTML\" (\"CHARSET\" \"utf-8\") NIL NIL \"7BIT\" $size $lines NIL NIL NIL))"
    }

    companion object {
        private val HEADER_DATE = DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss Z", Locale.US)
        private val INTERNAL_DATE = DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm:ss Z", Locale.US)

        fun alert(sentAt: Instant, subject: String, body: String) = AlertEmail("IMebanking@imbank.co.rw", subject, body, sentAt)
    }
}

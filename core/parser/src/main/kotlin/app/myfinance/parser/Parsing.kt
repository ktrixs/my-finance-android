package app.myfinance.parser

import java.math.BigDecimal
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One parser per provider (Strategy pattern). */
interface MessageParser {
    /** Cheap check: is this message from this parser's provider at all? */
    fun canHandle(message: RawMessage): Boolean

    fun parse(message: RawMessage, context: ParserContext): ParseResult
}

/** Runs the first parser that claims a message. */
class ParserEngine(private val parsers: List<MessageParser>) {
    fun parse(message: RawMessage, context: ParserContext): ParseResult =
        parsers.firstOrNull { it.canHandle(message) }?.parse(message, context)
            ?: ParseResult.Ignored(IgnoreReason.NOT_SUPPORTED_PROVIDER)

    companion object {
        /** MoKash goes before MoMo, which claims every message about RWF. */
        fun default(): ParserEngine = ParserEngine(listOf(MokashSmsParser(), MomoSmsParser(), ImBankEmailParser()))
    }
}

/** Shared helpers for amounts, dates, names and dedup keys. */
internal object ParseUtils {
    /** Matches "2,000", "2000", "1,234.50". */
    const val AMOUNT = """\d[\d,]*(?:\.\d+)?"""

    private val SPACES = Regex("""\s+""")

    fun amount(text: String): BigDecimal = BigDecimal(text.replace(",", "").trim())

    fun normalizeSpaces(text: String): String = text.replace(' ', ' ').replace(SPACES, " ").trim()

    private fun nameTokens(s: String): List<String> =
        normalizeSpaces(s).uppercase(Locale.ROOT).split(' ')
            .map { it.trim('.', ',') }
            .filter { it.isNotEmpty() }

    /**
     * True when [candidate] names the owner. Word order and case are ignored, because banks
     * write "MUGISHA JEAN" in one place and "JEAN MUGISHA" in another. One extra word
     * is allowed for the short code I&M appends to eKash descriptions ("... JEAN MUGISHA PFZ").
     */
    fun isOwnerName(candidate: String?, ownerName: String?): Boolean {
        if (candidate.isNullOrBlank() || ownerName.isNullOrBlank()) return false
        val owner = nameTokens(ownerName).toSet()
        val cand = nameTokens(candidate).toSet()
        return owner.isNotEmpty() && cand.containsAll(owner) && cand.size - owner.size <= 1
    }

    /**
     * True when [text] begins with the owner's whole name, in either order, and goes on with other words: I&M
     * writes the reason typed for a transfer, and its own code, straight after the name ("JEAN MUGISHA MOMO TOP
     * UP PFZ"). The owner's name further on is only part of a reason ("ANGEL RUSARO FROM JEAN MUGISHA").
     */
    fun startsWithOwnerName(text: String?, ownerName: String?): Boolean {
        if (text.isNullOrBlank() || ownerName.isNullOrBlank()) return false
        val owner = nameTokens(ownerName)
        return owner.size >= 2 && nameTokens(text).take(owner.size).sorted() == owner.sorted()
    }

    private val LOCAL_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun localDateTime(text: String, zone: ZoneId): OffsetDateTime =
        LocalDateTime.parse(text.trim(), LOCAL_FORMAT).atZone(zone).toOffsetDateTime()

    /** ISO-8601 with or without offset / fraction; no offset means [zone]. */
    fun isoDateTime(text: String, zone: ZoneId): OffsetDateTime {
        val t = text.trim()
        return runCatching { OffsetDateTime.parse(t) }
            .getOrElse { LocalDateTime.parse(t).atZone(zone).toOffsetDateTime() }
    }

    /**
     * Deterministic key from the fields that identify a transaction. Used when the
     * message carries no provider id, and so the same alert seen twice (SMS and
     * notification, or a re-delivered email) is stored once.
     */
    fun hashKey(wallet: Wallet, vararg parts: Any?): String {
        val canonical = buildString {
            append(wallet.name)
            parts.forEach { part ->
                append('|')
                append(
                    when (part) {
                        null -> ""
                        is BigDecimal -> part.stripTrailingZeros().toPlainString()
                        is OffsetDateTime -> part.toInstant().toString()
                        is String -> normalizeSpaces(part).lowercase(Locale.ROOT)
                        else -> part.toString()
                    },
                )
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return "${wallet.name}:h:" + digest.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun idKey(wallet: Wallet, externalId: String): String = "${wallet.name}:id:${externalId.trim()}"
}

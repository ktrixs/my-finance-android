package app.myfinance.ingest.imap

import app.myfinance.ingest.TransactionMapper
import app.myfinance.parser.Direction
import app.myfinance.parser.ParseResult
import app.myfinance.parser.ParserContext
import app.myfinance.parser.ParserEngine
import app.myfinance.parser.SourceChannel
import app.myfinance.parser.Wallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime

class AlertEmailsTest {
    private val now = Instant.parse("2026-12-21T10:00:00Z")

    private val twoDays = Duration.ofDays(2)

    @Test
    fun `the first check looks back 400 days, later ones two days before the last`() {
        assertEquals(now.minus(Duration.ofDays(400)), AlertEmails.syncSince(now, lastSyncMs = null))
        val last = Instant.parse("2026-12-20T08:00:00Z")
        assertEquals(last.minus(twoDays), AlertEmails.syncSince(now, last.toEpochMilli()))
        val longAgo = Instant.parse("2025-01-01T00:00:00Z")
        assertEquals(now.minus(Duration.ofDays(400)), AlertEmails.syncSince(now, longAgo.toEpochMilli()))
    }

    @Test
    fun `a check whose connection dropped goes on from the newest alert it read`() {
        val reached = Instant.parse("2026-09-02T12:00:00Z")
        assertEquals(reached.minus(twoDays), AlertEmails.syncSince(now, lastSyncMs = null, reachedMs = reached.toEpochMilli()))
        val last = Instant.parse("2026-12-20T08:00:00Z")
        assertEquals(reached.minus(twoDays), AlertEmails.syncSince(now, last.toEpochMilli(), reached.toEpochMilli()))
    }

    @Test
    fun `an email becomes a message dated by its Date header, in Kigali time`() {
        val email = AlertEmail("iMbanking@imbank.co.rw", "Subject", "<p>x</p>", Instant.parse("2026-12-19T07:30:00Z"))
        val raw = AlertEmails.toRawMessage(email)
        assertEquals(SourceChannel.EMAIL, raw.channel)
        assertEquals("iMbanking@imbank.co.rw", raw.sender)
        assertEquals("Subject", raw.subject)
        assertEquals(OffsetDateTime.parse("2026-12-19T09:30:00+02:00"), raw.receivedAt)
    }

    /** Made-up names and amounts in I&M's real alert layout, end to end from email to database row. */
    @Test
    fun `an I&M alert email ends up as an I&M row`() {
        val template = requireNotNull(javaClass.getResource("/fixtures/imbank/alert_layout_2026_12.html")).readText()
        val html = mapOf(
            "BANNER" to "Debit",
            "GREETING_NAME" to "MUGISHA JEAN",
            "ACCOUNT" to "1234*****56",
            "REFERENCE" to "2010 / 0220417",
            "BRANCH" to "KIGALI HQ",
            "DESCRIPTION" to "MB EKASH TO JEAN MUGISHA ABC",
            "AMOUNT" to "15,000.00",
            "CURRENCY" to "RWF",
            "VALUE_DATE" to "19/12/2026",
            "AS_AT" to "09:12",
            "BALANCE" to "120,000.00",
        ).entries.fold(template) { acc, (k, v) -> acc.replace("{{$k}}", v) }
        val email = AlertEmail(
            from = "iMbanking@imbank.co.rw",
            subject = "IMBank RW Transaction Alert [Debit: 15,000.00 RWF]",
            body = html,
            sentAt = Instant.parse("2026-12-19T07:13:05Z"),
        )

        val result = ParserEngine.default().parse(AlertEmails.toRawMessage(email), ParserContext(ownerName = "Jean Mugisha"))
        assertTrue("result was $result", result is ParseResult.Parsed)
        val tx = (result as ParseResult.Parsed).transaction
        val row = TransactionMapper.toEntity(tx, walletId = 2, source = SourceChannel.EMAIL, nowMs = 0)

        assertEquals(Wallet.IM_BANK, tx.wallet)
        assertEquals(Direction.DEBIT, row.direction)
        assertEquals(15_000L, row.amountMinor)
        assertEquals(120_000L, row.balanceAfterMinor)
        assertEquals("RWF", row.currency)
        assertEquals(SourceChannel.EMAIL, row.source)
    }
}

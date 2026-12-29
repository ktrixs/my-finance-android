package app.myfinance.data.backup

import app.myfinance.data.LedgerRow
import app.myfinance.data.Money
import app.myfinance.insights.Analytics
import app.myfinance.insights.CategorySource
import app.myfinance.insights.Names
import app.myfinance.parser.Direction
import app.myfinance.ui.TxText
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Transactions as a spreadsheet (CSV) that Excel and Google Sheets open: one row each, money in as
 * positive amounts and money out as negative, so a column total is what moved. The last column has what
 * the app counts of each, so that its total is income less spending, but for the fees.
 */
object CsvExport {
    val HEADER = listOf(
        "Date", "Time", "Account", "What", "Category", "Counts as", "Payment to make", "Amount", "Fee", "Currency",
        "Balance after", "Who", "Phone", "Details", "Note", "Sorted by", "Reference", "Amount in RWF", "Counted in RWF",
    )

    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    /** Writes [rows] in the order given, after a byte-order mark so Excel reads the text as UTF-8. */
    fun write(rows: List<LedgerRow>, out: Appendable) {
        out.append('\uFEFF')
        line(out, HEADER.map(::text))
        rows.forEach { line(out, cells(it)) }
    }

    fun cells(row: LedgerRow): List<String> {
        val e = row.entity
        val at = Instant.ofEpochMilli(e.occurredAt).atOffset(ZoneOffset.ofTotalSeconds(e.utcOffsetSeconds))
        return listOf(
            text(at.format(DATE)),
            text(at.format(TIME)),
            text(TxText.wallet(row.wallet.type)),
            text(TxText.title(row)),
            text(row.categorized.category.name),
            text(TxText.kind(row)),
            text(row.planned?.name),
            number(signed(e.amountMinor, e.currency, e.direction)),
            number(Money.fromMinor(row.feeMinor, e.currency)),
            text(e.currency),
            e.balanceAfterMinor?.let { number(Money.fromMinor(it, e.currency)) }.orEmpty(),
            text(e.counterparty?.let(Names::display)),
            text(e.counterpartyPhone),
            text(e.description),
            text(e.note),
            text(sortedBy(row.categorized.source)),
            text(e.externalId),
            // Binance at the rate of the day; empty while the app knows no rate.
            row.inRwf.txn.takeIf { it.currency == LedgerRow.RWF }?.let { number(signed(it.amountMinor, it.currency, it.direction)) }.orEmpty(),
            // Nothing for your own money moving, a loan, or what came back.
            row.inRwf.takeIf { it.txn.currency == LedgerRow.RWF }
                ?.let { number(signed(if (Analytics.counts(it)) it.countsMinor else 0, it.txn.currency, it.txn.direction)) }.orEmpty(),
        )
    }

    private fun signed(minor: Long, currency: String, direction: Direction): BigDecimal =
        Money.fromMinor(minor, currency).let { if (direction == Direction.DEBIT) it.negate() else it }

    private fun sortedBy(source: CategorySource): String = when (source) {
        CategorySource.YOU -> "You"
        CategorySource.RULE -> "Your rule"
        CategorySource.AUTO -> "The app"
        CategorySource.UNSORTED -> "Not sorted yet"
        CategorySource.LOAN -> "Loan repayment"
        CategorySource.GUESS -> "Guess"
    }

    private fun line(out: Appendable, cells: List<String>) {
        cells.forEachIndexed { i, cell ->
            if (i > 0) out.append(',')
            out.append(cell)
        }
        out.append("\r\n")
    }

    private fun number(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()

    /**
     * A text cell, quoted when it needs to be. Text starting like a formula (=, +, -, @) gets a
     * leading apostrophe, so a payee's name can never run as a formula in a spreadsheet.
     */
    fun text(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        val safe = if (value[0] in FORMULA_STARTS) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + safe.replace("\"", "\"\"") + "\""
        } else {
            safe
        }
    }

    private val FORMULA_STARTS = setOf('=', '+', '-', '@', '\t', '\r')
}

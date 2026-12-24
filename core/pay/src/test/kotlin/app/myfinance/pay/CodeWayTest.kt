package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CodeWayTest {
    private val menu = CodeWay.startOf(PayRoute.EKASH_NUMBER)

    @Test
    fun `starts with the codes MTN names itself`() {
        fun first(route: PayRoute, to: String) = MtnCodes.code(route, to, 5_000, CodeWay.startOf(route).filledIn)
        assertEquals("*182*1*1#", first(PayRoute.MOMO_NUMBER, "0780000001"))
        assertEquals("*182*1*2#", first(PayRoute.EKASH_NUMBER, "0730000001"))
        assertEquals("*182*1*2#", first(PayRoute.EKASH_ACCOUNT, "12345678002"))
        assertEquals("*182*8*1*05234#", first(PayRoute.MOMO_PAY, "05234"))
    }

    @Test
    fun `fills in one thing more at a time, and only once the last one is known to work`() {
        assertEquals(FilledIn.PAYEE, menu.nextAfter(payment = 7))
        val asked = menu.trying(FilledIn.PAYEE)
        assertEquals(FilledIn.PAYEE, asked.filledIn)
        assertEquals(asked, asked.trying(FilledIn.PAYEE), "tapped twice")
        assertNull(asked.nextAfter(payment = 7), "already asked for")

        val used = asked.usedFor(payment = 8)
        assertNull(used.nextAfter(payment = 7))
        assertEquals(FilledIn.ALL, used.nextAfter(payment = 8), "it was the one to go through")
        assertEquals(FilledIn.ALL, used.trying(FilledIn.ALL).filledIn)
        assertEquals(used, used.usedFor(payment = 9), "the first one stays the one to go by")

        val works = used.tried(wentThrough = true)
        assertEquals(CodeWay(FilledIn.PAYEE, FilledIn.ALL), works)
        assertEquals(works, works.usedFor(payment = 9))
        val all = works.trying(FilledIn.ALL).usedFor(10).tried(wentThrough = true)
        assertNull(all.nextAfter(payment = 11), "nothing left to fill in")
    }

    @Test
    fun `goes back to what worked when a try didn't go through`() {
        val used = menu.trying(FilledIn.PAYEE).usedFor(payment = 8)
        assertEquals(menu, used.tried(wentThrough = false))
        assertEquals(FilledIn.PAYEE, menu.nextAfter(payment = 9), "who knows why, so it may be offered again")
    }

    @Test
    fun `never offers again what MTN refused`() {
        val refused = menu.trying(FilledIn.PAYEE).usedFor(payment = 8).refused(FilledIn.PAYEE)
        assertEquals(CodeWay(FilledIn.NOTHING, FilledIn.NOTHING), refused)
        assertNull(refused.nextAfter(payment = 8))
        assertEquals(refused, refused.refused(FilledIn.ALL), "an older payment tells nothing new")
        assertEquals(refused, refused.trying(FilledIn.PAYEE))

        val shop = CodeWay.startOf(PayRoute.MOMO_PAY).trying(FilledIn.ALL).refused(FilledIn.ALL)
        assertEquals(CodeWay(FilledIn.PAYEE, FilledIn.PAYEE), shop)
    }

    @Test
    fun `offers nothing more once you said it is fine like this`() {
        assertNull(menu.enough().nextAfter(payment = 7))
        val number = menu.trying(FilledIn.PAYEE).usedFor(payment = 8).tried(wentThrough = true)
        assertEquals(CodeWay(FilledIn.PAYEE, FilledIn.PAYEE), number.enough())
    }

    @Test
    fun `doesn't offer an MTN number the code that MTN refused`() {
        val number = CodeWay.startOf(PayRoute.MOMO_NUMBER).trying(FilledIn.PAYEE).usedFor(payment = 8)
        assertEquals(FilledIn.PAYEE, number.filledIn)
        assertNull(number.nextAfter(payment = 8))
    }

    @Test
    fun `is kept as text`() {
        val trying = menu.trying(FilledIn.PAYEE)
        for (way in listOf(menu, trying, trying.usedFor(payment = 42))) assertEquals(way, CodeWay.parse(way.format()))
        assertEquals("PAYEE,ALL,42", trying.usedFor(payment = 42).format())
        for (text in listOf("", "PAYEE", "PAYEE,SOME", "HALF,ALL,1")) assertNull(CodeWay.parse(text), text)
    }
}

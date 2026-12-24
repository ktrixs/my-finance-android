package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CodeWayTest {
    /** What is left after MTN refused a code with everything in it, for an MTN number. */
    private val menu = CodeWay.START.refused(FilledIn.ALL, CodeWay.surer(PayRoute.MOMO_NUMBER, FilledIn.ALL)!!)

    @Test
    fun `leaves only the PIN to type, for every kind of payment`() {
        fun first(route: PayRoute, to: String) = MtnCodes.code(route, to, 5_000, CodeWay.START.filledIn)
        assertEquals("*182*1*1*0780000001*5000#", first(PayRoute.MOMO_NUMBER, "0780000001"))
        assertEquals("*182*1*2*0730000001*5000#", first(PayRoute.EKASH_NUMBER, "0730000001"))
        assertEquals("*182*1*2*12345678002*5000#", first(PayRoute.EKASH_ACCOUNT, "12345678002"))
        assertEquals("*182*8*1*05234*5000#", first(PayRoute.MOMO_PAY, "05234"))
        assertNull(CodeWay.START.more)
        assertEquals(CodeWay.START, CodeWay.START.usedFor(payment = 7), "nothing on trial")
    }

    @Test
    fun `always has something surer to open, down to MTN's whole menu`() {
        fun down(route: PayRoute, to: String) =
            generateSequence(CodeWay.START.filledIn) { CodeWay.surer(route, it) }.map { MtnCodes.code(route, to, 5_000, it) }.toList()
        assertEquals(listOf("*182*1*1*0780000001*5000#", "*182*1*1#", "*182#"), down(PayRoute.MOMO_NUMBER, "0780000001"))
        assertEquals(listOf("*182*1*2*0730000001*5000#", "*182*1*2#", "*182#"), down(PayRoute.EKASH_NUMBER, "0730000001"))
        assertEquals(listOf("*182*8*1*05234*5000#", "*182*8*1*05234#", "*182#"), down(PayRoute.MOMO_PAY, "05234"))
        assertEquals(FilledIn.KIND, CodeWay.surer(PayRoute.EKASH_NUMBER, FilledIn.PAYEE))
    }

    @Test
    fun `goes by MTN's menu once MTN refused more than that, and can try again when that worked`() {
        assertEquals(FilledIn.KIND, menu.filledIn)
        assertEquals(FilledIn.ALL, menu.more, "it may only have been out of order")

        val asked = menu.trying()
        assertEquals(FilledIn.ALL, asked.filledIn)
        assertEquals(asked, asked.trying(), "tapped twice")
        assertNull(asked.more, "already asked for")
        val used = asked.usedFor(payment = 8)
        assertNull(used.more)
        assertEquals(used, used.usedFor(payment = 9), "the first one stays the one to go by")
        assertEquals(CodeWay.START, used.tried(wentThrough = true))
    }

    @Test
    fun `goes back to what worked when a try didn't go through`() {
        val after = menu.trying().usedFor(payment = 8).tried(wentThrough = false)
        assertEquals(menu, after)
        assertEquals(FilledIn.ALL, after.more, "who knows why, so it may be offered again")
    }

    @Test
    fun `tries a little less when MTN refused a try, until nothing is left to try`() {
        fun CodeWay.refusedAtOnce(): CodeWay {
            val used = trying().usedFor(payment = 8)
            return used.refused(used.filledIn, CodeWay.surer(PayRoute.MOMO_NUMBER, used.filledIn)!!)
        }
        val once = menu.refusedAtOnce()
        assertEquals(CodeWay(FilledIn.KIND, FilledIn.PAYEE), once)
        val twice = once.refusedAtOnce()
        assertEquals(CodeWay(FilledIn.KIND, FilledIn.KIND), twice)
        assertNull(twice.more)
        assertEquals(twice, twice.trying())
    }

    @Test
    fun `comes back from MTN's whole menu to only the PIN, after a day on which MTN refused everything`() {
        val whole = menu.refused(FilledIn.KIND, CodeWay.surer(PayRoute.MOMO_NUMBER, FilledIn.KIND)!!)
        assertEquals(FilledIn.NOTHING, whole.filledIn)
        assertNull(CodeWay.surer(PayRoute.MOMO_NUMBER, whole.filledIn))
        assertEquals(FilledIn.ALL, whole.more)
        assertEquals(CodeWay.START, whole.trying().usedFor(payment = 8).tried(wentThrough = true))
    }

    @Test
    fun `offers nothing more once you said it is fine like this`() {
        assertNull(menu.enough().more)
        assertEquals(CodeWay(FilledIn.KIND, FilledIn.KIND), menu.enough())
    }

    @Test
    fun `is kept as text`() {
        for (way in listOf(menu, menu.trying(), menu.trying().usedFor(payment = 42))) assertEquals(way, CodeWay.parse(way.format()))
        assertEquals("KIND,ALL,42", menu.trying().usedFor(payment = 42).format())
        for (text in listOf("", "PAYEE", "PAYEE,SOME", "HALF,ALL,1")) assertNull(CodeWay.parse(text), text)
    }
}

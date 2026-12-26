package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CodeWayTest {
    private val start = CodeWay.start(PayRoute.MOMO_NUMBER)

    /** What is left after MTN refused a code with everything in it, for an MTN number. */
    private val menu = start.refusedAs(PayRoute.MOMO_NUMBER, FilledIn.ALL)

    private fun CodeWay.refusedAs(route: PayRoute, what: FilledIn) = refused(route, what, CodeWay.surer(route, what)!!)

    private fun amountFor(route: PayRoute) = if (route.asksHowMuch) 5_000 else AMOUNT_AT_MTN

    @Test
    fun `leaves only the PIN to type, for every payment whose amount is typed in the app`() {
        fun first(route: PayRoute, to: String) = MtnCodes.code(route, to, 5_000, CodeWay.start(route).filledIn)
        assertEquals("*182*1*1*0780000001*5000#", first(PayRoute.MOMO_NUMBER, "0780000001"))
        assertEquals("*182*1*2*0730000001*5000#", first(PayRoute.EKASH_NUMBER, "0730000001"))
        assertEquals("*182*1*2*12345678002*5000#", first(PayRoute.EKASH_ACCOUNT, "12345678002"))
        assertEquals("*182*8*1*05234*5000#", first(PayRoute.MOMO_PAY, "05234"))
        assertEquals("*182*2*1*1*1*5000#", first(PayRoute.AIRTIME, OWN_LINE))
        assertEquals("*182*2*1*1*2*5000*0780000001#", first(PayRoute.AIRTIME, "0780000001"))
        assertEquals("*720*1*12345678901*5000#", first(PayRoute.ELECTRICITY, "12345678901"))
        assertNull(start.more)
        assertEquals(start, start.usedFor(payment = 7), "nothing on trial")
    }

    @Test
    fun `starts with all that a code can hold, and offers no more than that`() {
        for (route in PayRoute.entries) {
            assertEquals(MtnCodes.levels(route).last(), CodeWay.start(route).filledIn, "$route")
            assertNull(CodeWay.start(route).more, "$route")
        }
    }

    @Test
    fun `always has something surer to open, down to MTN's whole menu`() {
        fun down(route: PayRoute, to: String) = generateSequence(CodeWay.start(route).filledIn) { CodeWay.surer(route, it) }
            .map { MtnCodes.code(route, to, amountFor(route), it) }.toList()
        assertEquals(listOf("*182*1*1*0780000001*5000#", "*182*1*1#", "*182#"), down(PayRoute.MOMO_NUMBER, "0780000001"))
        assertEquals(listOf("*182*1*2*0730000001*5000#", "*182*1*2#", "*182#"), down(PayRoute.EKASH_NUMBER, "0730000001"))
        assertEquals(listOf("*182*8*1*05234*5000#", "*182*8*1*05234#", "*182#"), down(PayRoute.MOMO_PAY, "05234"))
        assertEquals(FilledIn.KIND, CodeWay.surer(PayRoute.EKASH_NUMBER, FilledIn.PAYEE))
        assertEquals(listOf("*182*2*1*1*1*5000#", "*182*2*1#", "*182#"), down(PayRoute.AIRTIME, OWN_LINE))
        assertEquals(listOf("*720*1*12345678901*5000#", "*720*1#", "*182#"), down(PayRoute.ELECTRICITY, "12345678901"))
        assertEquals(listOf("*182*3*5*30001234#", "*182*3*5#", "*182#"), down(PayRoute.WATER, "30001234"))
        assertEquals(listOf("*182*3*7*880000000001#", "*182*3*7#", "*182#"), down(PayRoute.IREMBO, "880000000001"))
        assertEquals(listOf("*182*3*6*4000001234#", "*182*3*6#", "*182#"), down(PayRoute.TAXES, "4000001234"))
        assertEquals(listOf("*182*3*1#", "*182#"), down(PayRoute.TV, "20000000001"))
        assertEquals(listOf("*182*2*4#", "*182#"), down(PayRoute.CANALBOX, ""))
        assertEquals(listOf("*345#", "*182#"), down(PayRoute.BUNDLES, OWN_LINE))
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
        assertEquals(start, used.tried(wentThrough = true))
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
            return used.refusedAs(PayRoute.MOMO_NUMBER, used.filledIn)
        }
        val once = menu.refusedAtOnce()
        assertEquals(CodeWay(FilledIn.KIND, FilledIn.PAYEE), once)
        val twice = once.refusedAtOnce()
        assertEquals(CodeWay(FilledIn.KIND, FilledIn.KIND), twice)
        assertNull(twice.more)
        assertEquals(twice, twice.trying())
    }

    @Test
    fun `leaves out a level that a kind of payment has no code for`() {
        val airtime = CodeWay.start(PayRoute.AIRTIME).refusedAs(PayRoute.AIRTIME, FilledIn.ALL)
        assertEquals(CodeWay(FilledIn.KIND, FilledIn.ALL), airtime)
        val again = airtime.trying().usedFor(payment = 8).refusedAs(PayRoute.AIRTIME, FilledIn.ALL)
        assertEquals(CodeWay(FilledIn.KIND, FilledIn.KIND), again, "the amount goes before the number, so there is nothing in between")
    }

    @Test
    fun `comes back from MTN's whole menu to only the PIN, after a day on which MTN refused everything`() {
        val whole = menu.refusedAs(PayRoute.MOMO_NUMBER, FilledIn.KIND)
        assertEquals(FilledIn.NOTHING, whole.filledIn)
        assertNull(CodeWay.surer(PayRoute.MOMO_NUMBER, whole.filledIn))
        assertEquals(FilledIn.ALL, whole.more)
        assertEquals(start, whole.trying().usedFor(payment = 8).tried(wentThrough = true))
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

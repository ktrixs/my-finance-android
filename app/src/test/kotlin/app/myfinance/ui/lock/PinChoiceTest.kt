package app.myfinance.ui.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A PIN on its way from the first digit to the last one of the second time. */
class PinChoiceTest {
    /** Types [digits], and says for each whether it was the last. */
    private fun PinChoice.types(digits: String) = digits.map(::type)

    @Test
    fun `a new one is typed twice, and the last digit of the second time is the end`() {
        val pin = PinChoice()
        assertEquals("nobody knows yet how many there will be", List(5) { false }, pin.types("25801"))
        pin.choose()
        assertEquals(PinAsk.AGAIN to "", pin.asks to pin.typed)
        assertEquals(5, pin.length)
        assertEquals(listOf(false, false, false, false, true), pin.types("25801"))
        assertTrue(pin.isSame())
        assertEquals("25801", pin.typed)
    }

    @Test
    fun `three digits are no PIN, and a ninth isn't taken`() {
        val pin = PinChoice()
        pin.types("258")
        assertFalse(pin.isWhole)
        pin.choose()
        assertEquals("still the first time", PinAsk.NEW to "258", pin.asks to pin.typed)
        pin.types("012345")
        assertEquals("25801234", pin.typed)
        assertTrue(pin.isWhole)
    }

    @Test
    fun `a slip of the finger is typed again, or another one is chosen`() {
        val pin = PinChoice()
        pin.types("2580")
        pin.choose()
        pin.types("2589")
        assertFalse(pin.isSame())
        assertEquals(PinAsk.AGAIN to "", pin.asks to pin.typed)
        assertEquals("That's not the same PIN. Type it again.", pin.error)
        assertEquals(1, pin.wrong)

        pin.type('2')
        assertNull("the next digit is a new try", pin.error)
        assertTrue(pin.chooseAnother())
        assertEquals(PinAsk.NEW to "", pin.asks to pin.typed)
        assertFalse("there is nothing before that", pin.chooseAnother())
        pin.types("1470")
        pin.choose()
        pin.types("1470")
        assertTrue(pin.isSame())
    }

    @Test
    fun `whoever has one types that first`() {
        val pin = PinChoice(PinAsk.NOW, nowHas = 4)
        assertEquals(4, pin.length)
        assertEquals(listOf(false, false, false, true), pin.types("1111"))
        pin.refuse("Wrong PIN")
        assertEquals(PinAsk.NOW to "", pin.asks to pin.typed)
        assertEquals("Wrong PIN", pin.error)
        pin.types("2580")
        pin.wasRight()
        assertEquals(PinAsk.NEW to "", pin.asks to pin.typed)
        assertNull(pin.length)
    }

    @Test
    fun `where it isn't known how many digits it has, none of them is the last`() {
        val pin = PinChoice(PinAsk.NOW)
        assertEquals(List(6) { false }, pin.types("258013"))
        pin.delete()
        assertEquals("25801", pin.typed)
    }
}

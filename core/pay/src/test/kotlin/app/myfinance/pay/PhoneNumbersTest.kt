package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PhoneNumbersTest {
    @Test
    fun `reads a number however a contact writes it`() {
        listOf(
            "0780000001", "0780 000 001", "0780-000-001", "+250780000001", "+250 780 000 001", "250780000001", "00250780000001",
            "780000001", "+250 (0)780 000 001", "+250 0780 000 001", "\u202A+250 780 000 001\u202C", "0780\u00A0000\u00A0001",
        ).forEach { assertEquals("0780000001", PhoneNumbers.local(it), it) }
    }

    @Test
    fun `refuses what can't be a whole Rwandan mobile number`() {
        listOf(
            null, "", "078", "078000000", "07800000011", "2507XXXXXXXX", "*********001", "0252000001", "+254 712 000 001",
            "0780000001 ext 2", "Aline", "٠٧٨٠٠٠٠٠٠١",
        ).forEach { assertNull(PhoneNumbers.local(it), "$it") }
    }

    @Test
    fun `tells the network by how a number starts`() {
        assertEquals(Network.MTN, PhoneNumbers.network("0780000001"))
        assertEquals(Network.MTN, PhoneNumbers.network("0790000001"))
        assertEquals(Network.AIRTEL, PhoneNumbers.network("0720000001"))
        assertEquals(Network.AIRTEL, PhoneNumbers.network("0730000001"))
        assertNull(PhoneNumbers.network("0750000001"))
    }

    @Test
    fun `tells how a number starts as soon as three digits are there`() {
        listOf("073", "0730", "0730000001", "73", "+250 73", "250730", "00250 730 000 001", "+250 0730").forEach {
            assertEquals("073", PhoneNumbers.start(it), it)
        }
        listOf("", "0", "07", "7", "250", "+250 7", "2", "0252", "aline 073", "Patrick").forEach { assertNull(PhoneNumbers.start(it), it) }
    }

    @Test
    fun `tells a number in the making from a shop's code`() {
        listOf("07", "0780", "+", "+250", "2507", "250 78", "00250 7", "+250 078", "25007").forEach { assertTrue(PhoneNumbers.begins(it), it) }
        listOf("", "0", "05234", "123456", "78123", "250", "25012", "Aline").forEach { assertFalse(PhoneNumbers.begins(it), it) }
    }

    @Test
    fun `spaces a number the way people read it, also half typed`() {
        assertEquals("0780 000 001", PhoneNumbers.spaced("0780000001"))
        assertEquals("0780 00", PhoneNumbers.spaced("078000"))
        assertEquals("078", PhoneNumbers.spaced("078"))
        assertEquals("250780000001", PhoneNumbers.abroad("0780000001"))
    }

    @Test
    fun `reads the end MoMo leaves of a masked number`() {
        assertEquals("996", PhoneNumbers.visibleEnd("*********996"))
        assertEquals("780000001", PhoneNumbers.visibleEnd("250780000001"), "without the country, of a number that isn't masked")
        assertNull(PhoneNumbers.visibleEnd("2507XXXXXXXX"))
        assertNull(PhoneNumbers.visibleEnd("***********6"), "a tenth of all numbers end in 6")
        assertNull(PhoneNumbers.visibleEnd(null))
    }

    @Test
    fun `compares with a number MoMo masked`() {
        assertEquals(true, PhoneNumbers.matches("250780000001", "0780000001"))
        assertEquals(true, PhoneNumbers.matches("*********001", "0780000001"))
        assertEquals(false, PhoneNumbers.matches("*********002", "0780000001"))
        assertEquals(false, PhoneNumbers.matches("250790000001", "0780000001"))
        assertNull(PhoneNumbers.matches("2507XXXXXXXX", "0780000001"))
        assertNull(PhoneNumbers.matches(null, "0780000001"))
    }
}

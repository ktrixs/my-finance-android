package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MomoSimTest {
    private val work = SimCard(id = 3, slot = 1, name = "Work", mtn = true)
    private val own = SimCard(id = 7, slot = 2, name = "MTN", mtn = true)
    private val airtel = SimCard(id = 5, slot = 1, name = "Airtel", mtn = false)

    @Test
    fun `asks when two cards are MTN's and nothing tells them apart`() {
        val sim = MomoSim.among(listOf(work, own), chosen = null, messages = null)
        assertNull(sim.card, "never just the first one")
        assertTrue(sim.unknown)
        assertNull(sim.other)
        assertEquals(sim, MomoSim.among(listOf(work, own), chosen = 9, messages = 12), "cards that were in the phone before")
    }

    @Test
    fun `goes by the card MoMo's messages come in on`() {
        val sim = MomoSim.among(listOf(work, own), chosen = null, messages = own.id)
        assertEquals(own, sim.card)
        assertTrue(sim.sure)
        assertFalse(sim.unknown)
        assertEquals(work, sim.other)
    }

    @Test
    fun `goes by what you say before anything else`() {
        val sim = MomoSim.among(listOf(work, own), chosen = work.id, messages = own.id)
        assertEquals(work, sim.card)
        assertFalse(sim.sure)
        assertEquals(own, sim.other)
        assertEquals(own, sim.messagesOn, "to show you, when you choose")
    }

    @Test
    fun `has nothing to choose when only one card is MTN's`() {
        val sim = MomoSim.among(listOf(airtel, own), chosen = null, messages = null)
        assertEquals(own, sim.card)
        assertNull(sim.other)
        assertEquals(listOf(own), sim.cards)
        assertEquals(own, MomoSim.among(listOf(airtel, own), chosen = airtel.id, messages = airtel.id).card)
    }

    @Test
    fun `leaves it to Android when it can't be on any of them, or the app can't see them`() {
        for (cards in listOf(emptyList(), listOf(airtel), listOf(airtel, airtel.copy(id = 6, slot = 2)))) {
            val sim = MomoSim.among(cards, chosen = null, messages = null)
            assertNull(sim.card)
            assertFalse(sim.unknown)
        }
    }

    @Test
    fun `counts a card that doesn't say whose it is as one it can be`() {
        val silent = SimCard(id = 8, slot = 1, name = "SIM", mtn = null)
        assertTrue(MomoSim.among(listOf(silent, own), chosen = null, messages = null).unknown)
        assertEquals(silent, MomoSim.among(listOf(silent, airtel), chosen = null, messages = null).card)
    }

    @Test
    fun `takes the card that most of the last messages came in on`() {
        assertEquals(7, MomoSim.ofMessages(listOf(7, 3, 7, 7)))
        assertEquals(3, MomoSim.ofMessages(listOf(3, 7)), "the newer one when it is even")
        assertNull(MomoSim.ofMessages(emptyList()))
    }
}

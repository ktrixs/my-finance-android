package app.myfinance.pay

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BillersTest {
    @Test
    fun `every bill has a company, and is known by its name`() {
        for (route in PayRoute.entries) {
            val name = Billers.nameOf(route)
            assertEquals(route.to.isBill, name != null, "$route")
            if (name != null) assertEquals(route, Billers.routeOf(name), name)
        }
    }

    @Test
    fun `knows the companies by the other names they go by`() {
        val names = mapOf(
            "Airtime" to PayRoute.AIRTIME,
            "Cash Power" to PayRoute.ELECTRICITY,
            "EUCL" to PayRoute.ELECTRICITY,
            "Water" to PayRoute.WATER,
            "Irembo" to PayRoute.IREMBO,
            "Canal+" to PayRoute.TV,
            "Star Times" to PayRoute.TV,
            "Canal Box Rwanda" to PayRoute.CANALBOX,
            "Bundles and Packs" to PayRoute.BUNDLES,
            "Rwanda Revenue Authority" to PayRoute.TAXES,
            "Taxes" to PayRoute.TAXES,
        )
        for ((name, route) in names) assertEquals(route, Billers.routeOf(name), name)
    }

    @Test
    fun `says which number a bill was for, where it has one`() {
        assertEquals("bill 880000000001", Billers.numberFor(PayeeKind.IREMBO, "880000000001"))
        assertNull(Billers.numberFor(PayeeKind.TV, ""))
        assertNull(Billers.numberFor(PayeeKind.BUNDLES, OWN_LINE))
        assertNull(Billers.numberFor(PayeeKind.LINE, "0790000001"), "that is a phone number, which has a place of its own")
    }

    @Test
    fun `a shop that sells water is no water bill`() {
        for (name in listOf("CITY WATER Ltd", "LAKESIDE TAX ADVISERS", "HILLVIEW TV REPAIR")) assertNull(Billers.routeOf(name), name)
    }

    @Test
    fun `takes a word only when it is a whole one`() {
        for (name in listOf("KAMALIZA TRADING", "REGIS TAXI SERVICE", "WATERFRONT CAFE", "eKash", "", null)) assertNull(Billers.routeOf(name), "$name")
    }
}

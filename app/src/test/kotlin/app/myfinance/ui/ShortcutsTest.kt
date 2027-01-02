package app.myfinance.ui

import android.app.Application
import app.myfinance.MainActivity
import app.myfinance.R
import app.myfinance.pay.PayRoute
import app.myfinance.reminders.Opens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/** The shortcuts on the app's icon. Android reads them from a file that the compiler doesn't check against the code. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ShortcutsTest {
    private val context = RuntimeEnvironment.getApplication()

    /** Every value of [attribute] on the tags called [tag], in order. */
    private fun values(tag: String, attribute: String): List<String> {
        val found = ArrayList<String>()
        val xml = context.resources.getXml(R.xml.shortcuts)
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType == XmlPullParser.START_TAG && xml.name == tag) found += xml.getAttributeValue(ANDROID, attribute)
        }
        return found
    }

    @Test
    fun `each opens paying on its own way to pay`() {
        val opens = values("extra", "value").map(Opens::valueOf)
        assertEquals(listOf(PayRoute.MOMO_NUMBER, PayRoute.EKASH_NUMBER, PayRoute.MOMO_PAY, PayRoute.EKASH_ACCOUNT), opens.map { it.pays })
    }

    /** A notification on screen is known by where its reminder leads: a number that changed would leave the old one standing. */
    @Test
    fun `reminders keep the numbers they had`() {
        assertEquals(
            listOf(Opens.HOME, Opens.INSIGHTS, Opens.SEND, Opens.PAY_SHOP, Opens.TO_BANK, Opens.SEND_AIRTEL, Opens.TO_SORT, Opens.PLAN),
            Opens.entries.toList(),
        )
    }

    @Test
    fun `each opens this app's window, the way its own notifications do`() {
        val own = MainActivity.open(context, Opens.SEND)
        assertEquals(setOf(own.component!!.className), values("intent", "targetClass").toSet())
        assertEquals(setOf(own.component!!.packageName), values("intent", "targetPackage").toSet())
        assertEquals("which screen, and nothing more", own.extras!!.keySet(), values("extra", "name").toSet())
        assertEquals("SEND", own.getStringExtra(values("extra", "name").first()))
    }

    @Test
    fun `a request is picked up once, and Home needs none`() {
        val requests = OpenRequests()
        requests.ask(null)
        requests.ask(Opens.HOME)
        assertNull(requests.requests.value)
        requests.ask(Opens.TO_BANK)
        assertEquals(Opens.TO_BANK, requests.requests.value)
        requests.done()
        assertNull(requests.requests.value)
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}

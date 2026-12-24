package app.myfinance.ui.components

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import app.myfinance.ingest.IngestSummary
import app.myfinance.sms.SmsFeature
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h1600dp-mdpi", application = Application::class)
class MomoSectionsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = RuntimeEnvironment.getApplication()

    private class Sms(override val available: Boolean) : SmsFeature {
        override val permissions = listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

        override suspend fun importInbox(): IngestSummary = error("not read here")

        override suspend fun catchUp() = error("not read here")

        override suspend fun momoSim(cards: List<Int>): Int? = error("not read here")
    }

    private fun show(smsBuild: Boolean) = compose.setContent {
        MyFinanceTheme { Column { MomoSections(Sms(smsBuild), SmsImportStatus.Idle, onImport = {}) } }
    }

    private fun allowSms() = shadowOf(context).grantPermissions(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)

    /** Android keeps the apps with notification access as one text, which the support library remembers between tests. */
    private fun setNotificationAccess(on: Boolean) {
        val listeners = if (on) ComponentName(context, "app.myfinance.Listener").flattenToString() else ""
        Settings.Secure.putString(context.contentResolver, "enabled_notification_listeners", listeners)
    }

    @Before
    fun noAccessYet() = setNotificationAccess(false)

    private fun says(text: String) = compose.onNodeWithText(text).assertIsDisplayed()

    private fun doesNotSay(text: String) = compose.onNodeWithText(text).assertDoesNotExist()

    @Test
    fun `the build that reads SMS asks for that first, with notifications as the other way`() {
        show(smsBuild = true)
        says("Allow SMS reading")
        says("Turn on notification access")
        doesNotSay("Notification access is off")
        val sms = compose.onNodeWithText("MoMo SMS").fetchSemanticsNode().boundsInRoot.top
        val notifications = compose.onNodeWithText("MoMo from notifications").fetchSemanticsNode().boundsInRoot.top
        assertTrue(sms < notifications)
    }

    @Test
    fun `once SMS reading is allowed, nothing else is asked for`() {
        allowSms()
        show(smsBuild = true)
        says("SMS reading is allowed")
        says("Import MoMo SMS from the inbox")
        doesNotSay("Turn on notification access")
        doesNotSay("MoMo from notifications")
    }

    @Test
    fun `notification access that is on stays in sight`() {
        allowSms()
        setNotificationAccess(true)
        show(smsBuild = true)
        says("SMS reading is allowed")
        says("Notification access is on")
    }

    @Test
    fun `the build without SMS reading needs notification access`() {
        show(smsBuild = false)
        says("MoMo alerts")
        says("Notification access is off")
        says("Turn on notification access")
        doesNotSay("MoMo SMS")
    }
}

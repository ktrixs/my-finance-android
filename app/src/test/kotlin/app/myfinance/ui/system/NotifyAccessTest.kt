package app.myfinance.ui.system

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** What happens when something needs the app's notifications: Android's question, or its page once it doesn't ask any more. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class NotifyAccessTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Android's question, which somebody answers with [yes] after so many milliseconds. */
    private var yes = false
    private var answeredAfter = 0L
    private var questions = 0
    private val android = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            questions++
            ShadowSystemClock.advanceBy(Duration.ofMillis(answeredAfter))
            allowed(yes)
            dispatchResult(requestCode, yes)
        }
    }
    private val answers = mutableListOf<Boolean>()
    private lateinit var access: NotifyAccess

    private fun allowed(yes: Boolean) =
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(NotificationManager::class.java)).setNotificationsEnabled(yes)

    /** The page of Android's settings that was opened since the last time this was asked. */
    private fun opened(): Intent? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    private fun ask(insists: Boolean = true) {
        compose.runOnUiThread { access.ask(insists) }
        compose.waitForIdle()
    }

    @Before
    fun show() {
        allowed(false)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = android
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { access = rememberNotifyAccess { answers += it } }
        }
        compose.waitForIdle()
        assertFalse(access.can)
    }

    @Test
    fun `Android asks, and what you say counts`() {
        yes = true
        answeredAfter = 2_500
        ask()
        assertEquals(listOf(true), answers)
        assertTrue(access.can)
        assertNull(opened())
    }

    @Test
    fun `whoever says no isn't sent anywhere`() {
        answeredAfter = 2_500
        ask()
        assertEquals(listOf(false), answers)
        assertNull(opened())
    }

    @Test
    fun `when Android doesn't ask any more its page opens, and what you did there counts`() {
        answeredAfter = 150
        ask()
        assertEquals(1, questions)
        val page = opened()!!
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, page.action)
        assertEquals(RuntimeEnvironment.getApplication().packageName, page.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals("nothing is known yet", emptyList<Boolean>(), answers)

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        allowed(true)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(listOf(true), answers)
        assertTrue(access.can)
    }

    @Test
    fun `whoever comes back from there without having done anything has said no`() {
        answeredAfter = 150
        ask()
        repeat(2) {
            compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
        }
        assertEquals("told once", listOf(false), answers)
    }

    @Test
    fun `nobody is sent there for something they didn't tap`() {
        answeredAfter = 150
        ask(insists = false)
        assertEquals(listOf(false), answers)
        assertNull(opened())
    }

    @Test
    @Config(sdk = [29])
    fun `before Android 13 there is only the page`() {
        ask()
        assertEquals(0, questions)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, opened()?.action)
    }
}

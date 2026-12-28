package app.myfinance.ui.system

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.fragment.app.FragmentActivity
import app.myfinance.sms.StandInSms
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

/** What happens when something needs MoMo's SMS: Android's question, or App info once it doesn't ask any more. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SmsQuestionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** Android's question, which somebody answers with [says] after so many milliseconds. */
    private var says: (List<String>) -> Map<String, Boolean> = { asked -> asked.associateWith { false } }
    private var answeredAfter = 0L
    private val questions = mutableListOf<List<String>>()
    private val android = object : ActivityResultRegistry() {
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            val asked = (input as Array<*>).map { it as String }
            questions += asked
            ShadowSystemClock.advanceBy(Duration.ofMillis(answeredAfter))
            dispatchResult(requestCode, says(asked))
        }
    }
    private var allowed = 0
    /** Where the question is put from, if not from the page that the test shows. */
    private var from by mutableStateOf<Context?>(null)
    private lateinit var question: () -> Unit

    /** The page of Android's settings that was opened since the last time this was asked. */
    private fun opened(): Intent? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity

    private fun ask() {
        compose.runOnUiThread { question() }
        compose.waitForIdle()
    }

    @Before
    fun show() {
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = android
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner, LocalContext provides (from ?: LocalContext.current)) {
                question = rememberSmsQuestion(StandInSms(available = true), onAllowed = { allowed++ })
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `Android asks for all that reading SMS takes, and a yes is heard`() {
        says = { asked -> asked.associateWith { true } }
        answeredAfter = 2_500
        ask()
        assertEquals(listOf(listOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)), questions)
        assertEquals(1, allowed)
        assertNull(opened())
    }

    @Test
    fun `whoever says no isn't sent anywhere`() {
        answeredAfter = 2_500
        ask()
        assertEquals(0, allowed)
        assertNull(opened())
    }

    @Test
    fun `when Android doesn't ask any more, App info opens`() {
        answeredAfter = 150
        ask()
        val info = opened()!!
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, info.action)
        assertEquals("package:${RuntimeEnvironment.getApplication().packageName}", info.dataString)
        assertEquals(0, allowed)
    }

    @Test
    fun `a quick first no is yours, not Android's`() {
        from = Robolectric.buildActivity(FragmentActivity::class.java).get()
        compose.waitForIdle()
        says = { asked ->
            // From the first refusal on, and until the second.
            asked.forEach { shadowOf(RuntimeEnvironment.getApplication().packageManager).setShouldShowRequestPermissionRationale(it, true) }
            asked.associateWith { false }
        }
        answeredAfter = 400
        ask()
        assertEquals(1, questions.size)
        assertNull(opened())
    }

    @Test
    fun `a question that is taken away says nothing`() {
        says = { emptyMap() }
        answeredAfter = 150
        ask()
        assertEquals(0, allowed)
        assertNull(opened())
    }
}

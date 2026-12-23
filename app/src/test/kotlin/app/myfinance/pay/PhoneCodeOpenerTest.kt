package app.myfinance.pay

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.READ_PHONE_STATE
import android.app.Application
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowTelephonyManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Which way a code goes, by what the phone has and what you allowed. The code itself is made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], application = Application::class)
class PhoneCodeOpenerTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val phone = shadowOf(context.getSystemService(TelephonyManager::class.java))
    private val telecom = shadowOf(context.getSystemService(TelecomManager::class.java))
    private val opener = PhoneCodeOpener(context)
    private val code = "*182*1*1*0780000001*5000#"

    @Before
    fun aPhoneWithOneMtnSim() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, true)
        sims(MTN)
        shadowOf(context).checkActivities(true)
    }

    private fun sims(vararg operators: String) {
        phone.setPhoneCount(2)
        phone.setActiveModemCount(2)
        repeat(2) { phone.setSimState(it, if (it < operators.size) TelephonyManager.SIM_STATE_READY else TelephonyManager.SIM_STATE_ABSENT) }
        phone.setSimOperator(operators.firstOrNull().orEmpty())
    }

    private fun withDialer() {
        val packages = shadowOf(context.packageManager)
        val dialer = ComponentName("phone.dialer", "phone.dialer.Main")
        packages.addActivityIfNotPresent(dialer)
        packages.addIntentFilterForActivity(
            dialer,
            IntentFilter(Intent.ACTION_DIAL).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("tel")
            },
        )
    }

    /** A SIM card's line, as the phone lists it for calls. */
    private fun line(id: String, operator: String): PhoneAccountHandle {
        val handle = PhoneAccountHandle(ComponentName("phone", "phone.Lines"), id)
        val account = PhoneAccount.builder(handle, id).setCapabilities(PhoneAccount.CAPABILITY_CALL_PROVIDER).build()
        // Android itself turns a SIM card's line on; an app can't.
        ReflectionHelpers.callInstanceMethod<Unit>(account, "setIsEnabled", ClassParameter.from(Boolean::class.javaPrimitiveType, true))
        context.getSystemService(TelecomManager::class.java).registerPhoneAccount(account)
        val manager = Shadow.newInstanceOf(TelephonyManager::class.java)
        Shadow.extract<ShadowTelephonyManager>(manager).setSimOperator(operator)
        phone.setTelephonyManagerForHandle(handle, manager)
        return handle
    }

    @Test
    fun `copies what MTN's menu asks for, and keeps an account out of what Android shows`() {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        opener.copy("0780000001", hidden = false)
        assertEquals("0780000001", clipboard.primaryClip!!.getItemAt(0).text)
        assertNull(clipboard.primaryClip!!.description.extras)

        opener.copy("20000000123", hidden = true)
        assertEquals("20000000123", clipboard.primaryClip!!.getItemAt(0).text)
        // Android shows nothing of it before 13.
        val hidden = clipboard.primaryClip!!.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE")
        assertEquals(true.takeIf { Build.VERSION.SDK_INT >= 33 }, hidden)
    }

    @Test
    fun `dials by itself once you allow calls`() {
        assertEquals(listOf(CALL_PHONE), opener.missingPermissions)
        shadowOf(context).grantPermissions(CALL_PHONE)
        assertEquals(emptyList<String>(), opener.missingPermissions)

        assertEquals(Opened.DIALLED, opener.open(code))
        val call = telecom.onlyOutgoingCall
        assertEquals("the # is part of the code", Uri.fromParts("tel", code, null), call.address)
        assertEquals(code, call.address.schemeSpecificPart)
        assertNull("nothing went to the dialer", shadowOf(context).nextStartedActivity)
    }

    @Test
    fun `puts the code in the dialer without that permission`() {
        withDialer()
        assertEquals(Opened.IN_DIALER, opener.open(code))
        val shown = shadowOf(context).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, shown.action)
        assertEquals(code, shown.data!!.schemeSpecificPart)
        assertEquals("no one was called", emptyList<Any>(), telecom.allOutgoingCalls)
    }

    @Test
    fun `says so when nothing can dial`() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_TELEPHONY, false)
        shadowOf(context).grantPermissions(CALL_PHONE)
        assertEquals(Opened.NOWHERE, opener.open(code))
        assertEquals(Sim.MISSING, opener.sim)
        assertEquals("nothing to ask for", emptyList<String>(), opener.missingPermissions)
    }

    @Test
    fun `knows whose SIM card is in the phone`() {
        assertEquals(Sim.FINE, opener.sim)
        sims(AIRTEL)
        assertEquals(Sim.OTHER, opener.sim)
        sims("")
        assertEquals("a card that doesn't say", Sim.FINE, opener.sim)
        sims()
        assertEquals(Sim.MISSING, opener.sim)
        sims(AIRTEL, MTN)
        assertEquals("one of the two may well be MTN's", Sim.FINE, opener.sim)
    }

    @Test
    fun `dials on MTN's line of two`() {
        sims(AIRTEL, MTN)
        assertEquals(listOf(CALL_PHONE, READ_PHONE_STATE), opener.missingPermissions)
        shadowOf(context).grantPermissions(CALL_PHONE, READ_PHONE_STATE)
        line("first", AIRTEL)
        val mtn = line("second", MTN)

        assertEquals(Opened.DIALLED, opener.open(code))
        assertEquals(mtn, telecom.onlyOutgoingCall.extras.getParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE))
    }

    @Test
    fun `leaves the line to Android when you only allowed calls`() {
        sims(AIRTEL, MTN)
        shadowOf(context).grantPermissions(CALL_PHONE)
        line("first", AIRTEL)
        line("second", MTN)

        assertEquals(Opened.DIALLED, opener.open(code))
        assertNull(telecom.onlyOutgoingCall.extras.getParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE))
    }

    private companion object {
        const val MTN = "63510"
        const val AIRTEL = "63514"
    }
}

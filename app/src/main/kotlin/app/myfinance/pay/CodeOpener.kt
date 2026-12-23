package app.myfinance.pay

import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.READ_PHONE_STATE
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** What became of a code the app opened. */
enum class Opened {
    /** Dialled: MTN's own window comes up by itself. */
    DIALLED,

    /** In the phone's dialer, waiting for a tap on its call button. */
    IN_DIALER,

    /** Not at all: there is nothing on this device to dial with. */
    NOWHERE,
}

/** Whether the SIM card in the phone can open MTN's codes. */
enum class Sim {
    /** MTN Rwanda's, one of two, or one the app can't tell anything about. */
    FINE,

    /** None that is ready: no card, a locked one, or flight mode. */
    MISSING,

    /** Another operator's, where the same code opens another menu or none. */
    OTHER,
}

/** Opens MTN's codes. All that the screens know about the phone, so that they can be tried without one. */
interface CodeOpener {
    /** What you haven't allowed yet that a code needs to open by itself. Empty when it does already, or never could. */
    val missingPermissions: List<String>
    val sim: Sim

    /** Opens [code]. MTN then shows who gets how much and asks for the PIN, in a window this app can't see into. */
    fun open(code: String): Opened

    /** Copies [digits], to paste where MTN's menu asks for them. Android shows what was copied, unless [hidden]. */
    fun copy(digits: String, hidden: Boolean)
}

@Singleton
class PhoneCodeOpener @Inject constructor(@ApplicationContext private val context: Context) : CodeOpener {
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val telecom = context.getSystemService(TelecomManager::class.java)

    override val missingPermissions: List<String>
        get() = when (readySims()) {
            0 -> emptyList()
            1 -> listOf(CALL_PHONE)
            // To dial on the MTN one of two cards. Android asks for both in one question.
            else -> listOf(CALL_PHONE, READ_PHONE_STATE)
        }.filterNot(::granted)

    override val sim: Sim
        get() = when (readySims()) {
            0 -> Sim.MISSING
            1 -> if (telephony.simOperator.let { it.isNullOrEmpty() || it == MTN_RWANDA }) Sim.FINE else Sim.OTHER
            else -> Sim.FINE
        }

    override fun open(code: String): Opened {
        // As one part, so that the "#" isn't taken for what follows an address.
        val address = Uri.fromParts("tel", code, null)
        return when {
            canCall && granted(CALL_PHONE) && dial(address) -> Opened.DIALLED
            show(address) -> Opened.IN_DIALER
            else -> Opened.NOWHERE
        }
    }

    override fun copy(digits: String, hidden: Boolean) {
        val clip = ClipData.newPlainText("MoMo", digits)
        if (hidden && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    @SuppressLint("MissingPermission") // Checked in open(); a phone that doesn't let apps call throws, and the dialer is next.
    private fun dial(address: Uri): Boolean = try {
        val extras = Bundle()
        mtnLine()?.let { extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it) }
        telecom.placeCall(address, extras)
        true
    } catch (e: SecurityException) {
        Log.w(TAG, "The phone doesn't let the app dial", e)
        false
    }

    private fun show(address: Uri): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_DIAL, address).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    /** MTN's line on a phone with two cards. Null leaves it to Android, which asks when you haven't chosen one for calls. */
    @SuppressLint("MissingPermission")
    private fun mtnLine(): PhoneAccountHandle? {
        if (readySims() < 2 || !granted(READ_PHONE_STATE)) return null
        return telecom.callCapablePhoneAccounts.firstOrNull { telephony.createForPhoneAccountHandle(it)?.simOperator == MTN_RWANDA }
    }

    private val canCall: Boolean get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    private fun readySims(): Int =
        if (canCall) (0 until slots()).count { telephony.getSimState(it) == TelephonyManager.SIM_STATE_READY } else 0

    @Suppress("DEPRECATION") // phoneCount is what there was before Android 11.
    private fun slots(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) telephony.activeModemCount else telephony.phoneCount

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val TAG = "CodeOpener"

        /** The country and network that MTN Rwanda's SIM cards carry. */
        const val MTN_RWANDA = "63510"
    }
}

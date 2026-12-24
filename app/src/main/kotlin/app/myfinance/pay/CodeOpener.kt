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
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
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

/** Whether the phone can open MTN's codes. */
enum class Sim {
    /** One of its SIM cards is MTN Rwanda's, or may be, as far as the app can tell. */
    FINE,

    /** No SIM card is ready: there is none, it is locked, or the phone is in flight mode. */
    MISSING,

    /** Only another operator's, where the same code opens another menu or none. */
    OTHER,
}

/** Opens MTN's codes. All that the screens know about the phone, so that they can be tried without one. */
interface CodeOpener {
    /** What you haven't allowed yet that a code needs to open by itself. Empty when it does already, or never could. */
    val missingPermissions: List<String>
    val sim: Sim

    /** More than one SIM card is ready, whether or not you let the app look at them. */
    val severalSims: Boolean

    /** The SIM cards a code can go out on, when there is more than one and you let the app look at them. */
    val cards: List<SimCard>

    /**
     * Opens [code] on [card], or on the only one that can be MTN's. MTN then shows who gets how much and asks for the
     * PIN, in a window this app can't see into.
     */
    fun open(code: String, card: SimCard?): Opened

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
            1 -> if (isMtn(telephony) == false) Sim.OTHER else Sim.FINE
            else -> cards.let { cards -> if (cards.isNotEmpty() && cards.all { it.mtn == false }) Sim.OTHER else Sim.FINE }
        }

    override val severalSims: Boolean get() = readySims() > 1

    override val cards: List<SimCard>
        get() {
            val lines = lines()
            if (lines.isEmpty()) return emptyList()
            return subscriptions().sortedBy { it.simSlotIndex }.filter { card -> lines.any { isOn(it, card) } }.map {
                SimCard(
                    id = it.subscriptionId,
                    slot = it.simSlotIndex + 1,
                    name = (it.displayName ?: it.carrierName)?.toString().orEmpty(),
                    mtn = isMtn(telephony.createForSubscriptionId(it.subscriptionId)),
                )
            }
        }

    override fun open(code: String, card: SimCard?): Opened {
        // As one part, so that the "#" isn't taken for what follows an address.
        val address = Uri.fromParts("tel", code, null)
        return when {
            canCall && granted(CALL_PHONE) && dial(address, lineOf(card)) -> Opened.DIALLED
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
    private fun dial(address: Uri, line: PhoneAccountHandle?): Boolean = try {
        val extras = Bundle()
        line?.let { extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it) }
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

    /**
     * The line of [card], for a phone with two. Without a card to go by, the one line that is MTN's. Null leaves it to
     * Android, which takes the card you make calls with or asks. Two lines of MTN's are never guessed between: one of
     * them may be without MoMo.
     */
    private fun lineOf(card: SimCard?): PhoneAccountHandle? {
        val lines = lines()
        val subscription = if (card == null || lines.isEmpty()) null else subscriptions().firstOrNull { it.subscriptionId == card.id }
        return subscription?.let { lines.firstOrNull { line -> isOn(line, it) } }
            ?: lines.filter { line -> telephony.createForPhoneAccountHandle(line)?.let(::isMtn) == true }.singleOrNull()
    }

    /** What calls can go out on, on a phone with two cards; empty as long as the app may not look. */
    @SuppressLint("MissingPermission")
    private fun lines(): List<PhoneAccountHandle> =
        if (severalSims && granted(READ_PHONE_STATE)) telecom.callCapablePhoneAccounts.orEmpty() else emptyList()

    @SuppressLint("MissingPermission") // Only asked for along with [lines].
    private fun subscriptions(): List<SubscriptionInfo> =
        context.getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList.orEmpty()

    /**
     * Whether calls on [line] go out on [card]. Until Android 9 a line is named after its card's own number, which
     * Android 10 keeps to itself. There, only the line and the card that calls go out on by default are known to belong
     * together, and so the other two do as well. Without a default, Android asks which card to use.
     */
    @SuppressLint("MissingPermission", "HardwareIds")
    private fun isOn(line: PhoneAccountHandle, card: SubscriptionInfo): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> telephony.getSubscriptionId(line) == card.subscriptionId
        Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ->
            telecom.userSelectedOutgoingPhoneAccount.let { it != null && (line == it) == (card.subscriptionId == SubscriptionManager.getDefaultVoiceSubscriptionId()) }
        else -> line.id == card.iccId || line.id == card.subscriptionId.toString()
    }

    /** Null when the card doesn't say whose it is. */
    private fun isMtn(card: TelephonyManager): Boolean? = card.simOperator.takeUnless { it.isNullOrEmpty() }?.let { it == MTN_RWANDA }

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

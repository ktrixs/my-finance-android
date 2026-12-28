package app.myfinance.ui.system

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import app.myfinance.ingest.MomoNotificationListener

/** Shortcuts into Android's own settings screens. */
object SystemSettings {
    fun notificationAccessGranted(context: Context): Boolean =
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** Opens Notification access, on this app's own switch where Android supports it. */
    fun openNotificationAccess(context: Context) {
        val component = ComponentName(context, MomoNotificationListener::class.java)
        val detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString())
        } else {
            null
        }
        if (detail == null || !start(context, detail)) start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    /** Whether Android may hold notification access back at first. Since Android 13 it does for apps that didn't come from a store. */
    fun accessMayBeRestricted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val from = try {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } catch (e: PackageManager.NameNotFoundException) {
            null
        }
        return from != PLAY_STORE
    }

    /** App info, where "Allow restricted settings" lives on Android 13 and later. */
    fun openAppInfo(context: Context) {
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
    }

    /** Android's page with the switch for the app's notifications. False where there is none. */
    fun openNotifications(context: Context): Boolean =
        start(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))

    fun openUrl(context: Context, url: String) {
        start(context, Intent(Intent.ACTION_VIEW, url.toUri()))
    }

    fun biometricAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    private const val PLAY_STORE = "com.android.vending"

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

/** The activity behind a Compose context, needed by the fingerprint prompt. */
tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

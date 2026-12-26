package app.myfinance.ui.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent

/** Takes a piece of text out of the app: to paste it somewhere, or to send it to someone. */
object Sharing {
    /** Android 13 and later show by themselves that something was copied. */
    fun copy(context: Context, what: String, text: String) =
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(what, text))

    /** Android's own list of apps to send it with. */
    fun send(context: Context, text: String) =
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}

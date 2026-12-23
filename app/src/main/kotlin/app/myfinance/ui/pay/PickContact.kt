package app.myfinance.ui.pay

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.result.contract.ActivityResultContract

/** A number picked from your contacts, as it is written there. */
data class PickedContact(val name: String?, val number: String)

/**
 * Opens your contacts app to pick one number. Android hands over that one number and nothing else, so the app never
 * asks to read your contacts.
 */
class PickContact : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit): Intent = Intent(Intent.ACTION_PICK).setType(Phone.CONTENT_TYPE)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data?.takeIf { resultCode == Activity.RESULT_OK }

    companion object {
        /** Reads the number behind [picked]; null when the contacts app gave none. */
        fun read(context: Context, picked: Uri): PickedContact? = try {
            context.contentResolver.query(picked, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use { row ->
                if (!row.moveToFirst()) return@use null
                val number = row.getString(1)?.takeIf { it.isNotBlank() } ?: return@use null
                PickedContact(row.getString(0)?.trim()?.ifEmpty { null }, number)
            }
        } catch (e: SecurityException) {
            // A contacts app that doesn't share the number it was asked for.
            null
        }
    }
}

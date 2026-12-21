package app.myfinance.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType

/** Digits only, at most 8. */
private val PinInput = InputTransformation {
    if (!asCharSequence().all(Char::isDigit)) revertAllChanges()
}.maxLengthReject(8)

@Composable
fun PinField(state: TextFieldState, label: String, modifier: Modifier = Modifier, error: String? = null) {
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        inputTransformation = PinInput,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        modifier = modifier,
    )
}

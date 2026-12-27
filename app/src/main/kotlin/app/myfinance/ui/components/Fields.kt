package app.myfinance.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.typed

private val FieldShape = RoundedCornerShape(18.dp)
private val FieldPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp)

/** Something to type in: a soft box, with a line in ink around it for as long as the keyboard writes there, or in red where it can't be right. */
@Composable
private fun FieldBox(presses: InteractionSource, isError: Boolean, shape: Shape) {
    val focused by presses.collectIsFocusedAsState()
    val colors = AppTheme.colors
    val line by animateColorAsState(if (isError) colors.bad else if (focused) colors.ink else Color.Transparent, tween(140), label = "line")
    Box(Modifier.background(softColor(), shape).border(2.dp, line, shape))
}

@Composable
private fun fieldColors() = with(AppTheme.colors) {
    TextFieldDefaults.colors(
        focusedTextColor = ink,
        unfocusedTextColor = ink,
        cursorColor = ink,
        focusedLabelColor = muted,
        unfocusedLabelColor = muted,
        focusedPlaceholderColor = muted,
        unfocusedPlaceholderColor = muted,
        focusedLeadingIconColor = ink,
        unfocusedLeadingIconColor = muted,
        focusedTrailingIconColor = ink,
        unfocusedTrailingIconColor = ink,
        focusedSuffixColor = muted,
        unfocusedSuffixColor = muted,
        focusedSupportingTextColor = muted,
        unfocusedSupportingTextColor = muted,
    )
}

/** What a field is called by a screen reader where no label says so. What was typed is read out before it. */
private fun Modifier.called(name: String?) = if (name != null) semantics { contentDescription = name } else this

/** What tells a screen reader that this can't be right; what is wrong stands under the field. */
private fun Modifier.tellsError(isError: Boolean) = if (isError) semantics { error("Not right yet") } else this

/**
 * A field with its [label] in it, which gets smaller and moves up once something is typed. The [hint] is there until
 * then: an example, or what a field without a label is for.
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    hint: String? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    singleLine: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    shape: Shape = FieldShape,
) {
    val presses = remember { MutableInteractionSource() }
    BasicTextField(
        value,
        onValueChange,
        modifier
            .called(hint.takeIf { label == null })
            .tellsError(isError)
            .defaultMinSize(minWidth = TextFieldDefaults.MinWidth, minHeight = MIN_HEIGHT),
        textStyle = MaterialTheme.typography.bodyLarge.typed.copy(color = AppTheme.colors.ink),
        cursorBrush = SolidColor(AppTheme.colors.ink),
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = presses,
        singleLine = singleLine,
        decorationBox = { typed ->
            TextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = typed,
                enabled = true,
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                interactionSource = presses,
                isError = isError,
                label = label,
                placeholder = hint?.let { { Shrinking(it, LocalTextStyle.current) } },
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                suffix = suffix,
                supportingText = supportingText,
                shape = shape,
                colors = fieldColors(),
                contentPadding = FieldPadding,
                container = { FieldBox(presses, isError, shape) },
            )
        },
    )
}

/** The same around what is typed in [state]. */
@Composable
private fun around(
    state: TextFieldState,
    presses: MutableInteractionSource,
    lineLimits: TextFieldLineLimits,
    label: @Composable () -> Unit,
    trailingIcon: @Composable (() -> Unit)?,
    supportingText: @Composable (() -> Unit)?,
    isError: Boolean,
): TextFieldDecorator = TextFieldDefaults.decorator(
    state = state,
    enabled = true,
    lineLimits = lineLimits,
    outputTransformation = null,
    interactionSource = presses,
    label = { label() },
    trailingIcon = trailingIcon,
    supportingText = supportingText,
    isError = isError,
    colors = fieldColors(),
    contentPadding = FieldPadding,
    container = { FieldBox(presses, isError, FieldShape) },
)

/** A field for something long that is pasted in, such as a key. */
@Composable
fun AppTextField(
    state: TextFieldState,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.Default,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val presses = remember { MutableInteractionSource() }
    BasicTextField(
        state,
        modifier.defaultMinSize(minWidth = TextFieldDefaults.MinWidth, minHeight = MIN_HEIGHT),
        textStyle = MaterialTheme.typography.bodyLarge.typed.copy(color = AppTheme.colors.ink),
        cursorBrush = SolidColor(AppTheme.colors.ink),
        keyboardOptions = keyboardOptions,
        lineLimits = lineLimits,
        interactionSource = presses,
        decorator = around(state, presses, lineLimits, label, trailingIcon = null, supportingText = null, isError = false),
    )
}

/** A field for a password, which shows dots. */
@Composable
fun AppSecretField(
    state: TextFieldState,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    inputTransformation: InputTransformation? = null,
    textObfuscationMode: TextObfuscationMode = TextObfuscationMode.RevealLastTyped,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val presses = remember { MutableInteractionSource() }
    BasicSecureTextField(
        state,
        modifier.tellsError(isError).defaultMinSize(minWidth = TextFieldDefaults.MinWidth, minHeight = MIN_HEIGHT),
        inputTransformation = inputTransformation,
        textStyle = MaterialTheme.typography.bodyLarge.typed.copy(color = AppTheme.colors.ink),
        cursorBrush = SolidColor(AppTheme.colors.ink),
        keyboardOptions = keyboardOptions,
        interactionSource = presses,
        textObfuscationMode = textObfuscationMode,
        decorator = around(state, presses, TextFieldLineLimits.SingleLine, label, trailingIcon, supportingText, isError),
    )
}

private val MIN_HEIGHT = 58.dp

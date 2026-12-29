package app.myfinance.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusProperties
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.myfinance.ui.motion.Sinks
import app.myfinance.ui.motion.opensNext
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.typed

private val FieldShape = RoundedCornerShape(18.dp)
private val PADDING = 9.dp
private val FieldPadding = PaddingValues(horizontal = 18.dp, vertical = PADDING)

/**
 * For a page with something to type in. It ends where the keyboard begins, so the field that is written in is scrolled up to
 * where it can be seen. Sheets and dialogs see to that themselves.
 */
@Composable
fun Modifier.aboveKeyboard(): Modifier = background(AppTheme.colors.page).imePadding()

/** A field with a state of its own would only keep the line that is written in above the keyboard, not the whole box around it. */
private fun Modifier.wholeInSight() = focusProperties { focusRect = FocusProperties.UnsetFocusRect }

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
 * What a field is for, until something is typed in it. Large text takes two lines where it would be too small to read on
 * one. They are no higher than the field is anyway, so what is under it stays where it is at the first letter.
 */
@Composable
private fun Hint(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified, twoLines: Boolean = largeText()) =
    if (twoLines) {
        Shrinking(text, style.copy(lineHeight = 1.15.em), modifier.heightIn(max = MIN_HEIGHT - PADDING * 2), color, lines = 2)
    } else {
        Shrinking(text, style, modifier, color)
    }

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
                placeholder = hint?.let { { Hint(it, LocalTextStyle.current, twoLines = label == null && largeText()) } },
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

/**
 * Looks like a field with a [hint] in it, and opens the page where that is typed: there is no room here for what it finds.
 * At its end can be a button of its own.
 */
@Composable
fun FieldButton(hint: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit = {}) {
    val press = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .indication(press, Sinks)
            .opensNext(MIN_HEIGHT / 2)
            .clip(CircleShape)
            .background(softColor())
            .clickable(press, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = MIN_HEIGHT)
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = AppTheme.colors.muted, modifier = Modifier.size(24.dp))
        Hint(hint, MaterialTheme.typography.bodyLarge, Modifier.weight(1f).padding(start = 18.dp), AppTheme.colors.muted)
        end()
    }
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
        modifier.wholeInSight().defaultMinSize(minWidth = TextFieldDefaults.MinWidth, minHeight = MIN_HEIGHT),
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
        modifier.tellsError(isError).wholeInSight().defaultMinSize(minWidth = TextFieldDefaults.MinWidth, minHeight = MIN_HEIGHT),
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

package app.myfinance.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.myfinance.data.settings.Appearance
import app.myfinance.insights.Hue

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** A colour to print on, and the ink that is read on it. */
@Immutable
data class HueColors(val field: Color, val ink: Color)

/** An account's note: its paper, the pattern printed on that one shade away, and the ink on both. */
@Immutable
data class NoteColors(val paper: Color, val pattern: Color, val ink: Color)

/**
 * The colours of the app. Light is a white page with bright notes on it, dark is a black one with the same notes at
 * night: each was drawn for itself, neither is the other turned around. Words are ink, and so is what can be pressed;
 * green is only money that came in, and red only trouble. Every ink reads at 4.5:1 or more on what it is printed on.
 */
@Immutable
data class AppColors(
    val dark: Boolean,
    val page: Color,
    /** What stands out from the page a little: something to press, a field, a small round button. */
    val box: Color,
    /** The same on a box, and the part of a bar that isn't filled yet. */
    val boxDeep: Color,
    val line: Color,
    /** The pattern on the page itself, behind the PIN: hardly there. */
    val print: Color,
    val ink: Color,
    val onInk: Color,
    val muted: Color,
    /** For what isn't words: a ring, an empty dot. */
    val faint: Color,
    val moneyIn: Color,
    val warning: Color,
    val bad: Color,
    /** The bar with the tabs, dark in both. */
    val bar: Color,
    val barChosen: Color,
    val barInk: Color,
    val barMuted: Color,
    val momo: NoteColors,
    val bank: NoteColors,
    val mokash: NoteColors,
    val binance: NoteColors,
    /** What a payment that went through is written on. */
    val paid: NoteColors,
    /** The app's own note: ink, with the print one shade lighter. */
    val app: NoteColors,
    /** What a figure is measured against: last month, the days to come. */
    val chartMuted: Color,
    val chartIncome: Color,
    private val hues: Map<Hue, HueColors>,
) {
    fun hue(hue: Hue): HueColors = hues.getValue(hue)
}

private val LightAppColors = AppColors(
    dark = false,
    page = Color.White,
    box = Color(0xFFF3F4F1),
    boxDeep = Color(0xFFE8EAE6),
    line = Color(0xFFE4E6E2),
    print = Color(0xFFF1F2EF),
    ink = Color(0xFF0F1211),
    onInk = Color.White,
    muted = Color(0xFF5D6461),
    faint = Color(0xFF8A918D),
    moneyIn = Color(0xFF00804C),
    warning = Color(0xFF8F5600),
    bad = Color(0xFFC8281E),
    bar = Color(0xFF121514),
    barChosen = Color(0xFF2C3130),
    barInk = Color.White,
    barMuted = Color(0xFFA5ABA8),
    momo = NoteColors(Color(0xFFFFD233), Color(0xFFFFC61A), Color(0xFF1A1400)),
    bank = NoteColors(Color(0xFFAFD6FF), Color(0xFF9ACBFF), Color(0xFF06182E)),
    mokash = NoteColors(Color(0xFFFFB8DA), Color(0xFFFFA6D0), Color(0xFF32061F)),
    binance = NoteColors(Color(0xFF141414), Color(0xFF211F17), Color(0xFFF6C644)),
    paid = NoteColors(Color(0xFFA9E9AE), Color(0xFF9BE2A1), Color(0xFF03230A)),
    app = NoteColors(Color(0xFF121514), Color(0xFF1E2221), Color.White),
    chartMuted = Color(0xFFC6CBC5),
    chartIncome = Color(0xFF00A05F),
    hues = mapOf(
        Hue.YELLOW to HueColors(Color(0xFFFFD84D), Color(0xFF1A1400)),
        Hue.ORANGE to HueColors(Color(0xFFFFB982), Color(0xFF2B1000)),
        Hue.RED to HueColors(Color(0xFFFFA69A), Color(0xFF330500)),
        Hue.MAGENTA to HueColors(Color(0xFFFFB8DA), Color(0xFF32061F)),
        Hue.VIOLET to HueColors(Color(0xFFD0C1FF), Color(0xFF170740)),
        Hue.BLUE to HueColors(Color(0xFFAFD6FF), Color(0xFF06182E)),
        Hue.AQUA to HueColors(Color(0xFF95E5DC), Color(0xFF002422)),
        Hue.GREEN to HueColors(Color(0xFFA9E9AE), Color(0xFF03230A)),
        Hue.GRAY to HueColors(Color(0xFFE2E5E0), Color(0xFF0F1211)),
    ),
)

private val DarkAppColors = AppColors(
    dark = true,
    page = Color(0xFF0A0B0B),
    box = Color(0xFF16181A),
    boxDeep = Color(0xFF232628),
    line = Color(0xFF25282A),
    print = Color(0xFF17191A),
    ink = Color(0xFFF3F5F2),
    onInk = Color(0xFF0F1211),
    muted = Color(0xFF9BA19E),
    faint = Color(0xFF6F7673),
    moneyIn = Color(0xFF5BE09B),
    warning = Color(0xFFFFC56B),
    bad = Color(0xFFFF7A6B),
    bar = Color(0xFF1D2022),
    barChosen = Color(0xFF33383A),
    barInk = Color.White,
    barMuted = Color(0xFF9BA19E),
    momo = NoteColors(Color(0xFF2E2500), Color(0xFF3B3000), Color(0xFFFFDC5E)),
    bank = NoteColors(Color(0xFF0D2442), Color(0xFF133156), Color(0xFFB7DAFF)),
    mokash = NoteColors(Color(0xFF3B0F2A), Color(0xFF4C1637), Color(0xFFFFC0DE)),
    binance = NoteColors(Color(0xFF191918), Color(0xFF25231B), Color(0xFFF6C644)),
    paid = NoteColors(Color(0xFF12371D), Color(0xFF184527), Color(0xFFA6ECAE)),
    app = NoteColors(Color(0xFF1A1D1F), Color(0xFF25292B), Color(0xFFF3F5F2)),
    chartMuted = Color(0xFF3F4547),
    chartIncome = Color(0xFF2FBF78),
    hues = mapOf(
        Hue.YELLOW to HueColors(Color(0xFF352C00), Color(0xFFFFDC5E)),
        Hue.ORANGE to HueColors(Color(0xFF40240F), Color(0xFFFFBE91)),
        Hue.RED to HueColors(Color(0xFF43191A), Color(0xFFFFADA4)),
        Hue.MAGENTA to HueColors(Color(0xFF42142F), Color(0xFFFFC0DE)),
        Hue.VIOLET to HueColors(Color(0xFF2A1F52), Color(0xFFCFC0FF)),
        Hue.BLUE to HueColors(Color(0xFF10294A), Color(0xFFB7DAFF)),
        Hue.AQUA to HueColors(Color(0xFF06363A), Color(0xFF8FE8E0)),
        Hue.GREEN to HueColors(Color(0xFF12371D), Color(0xFFA6ECAE)),
        Hue.GRAY to HueColors(Color(0xFF232628), Color(0xFFC9CEC9)),
    ),
)

/** What Material's own parts (dialogs, sheets, switches, the date picker) take their colours from: the same few. */
private fun AppColors.scheme(sheet: Color, dialog: Color, menu: Color, errorField: HueColors, onSnackbar: Color): ColorScheme =
    (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = ink,
        onPrimary = onInk,
        primaryContainer = boxDeep,
        onPrimaryContainer = ink,
        inversePrimary = onSnackbar,
        secondary = muted,
        onSecondary = onInk,
        secondaryContainer = boxDeep,
        onSecondaryContainer = ink,
        tertiary = warning,
        onTertiary = onInk,
        tertiaryContainer = hue(Hue.YELLOW).field,
        onTertiaryContainer = hue(Hue.YELLOW).ink,
        error = bad,
        onError = onInk,
        errorContainer = errorField.field,
        onErrorContainer = errorField.ink,
        background = page,
        onBackground = ink,
        surface = page,
        onSurface = ink,
        surfaceVariant = box,
        onSurfaceVariant = muted,
        surfaceTint = ink,
        surfaceBright = page,
        surfaceDim = boxDeep,
        surfaceContainerLowest = page,
        surfaceContainerLow = sheet,
        surfaceContainer = menu,
        surfaceContainerHigh = dialog,
        surfaceContainerHighest = boxDeep,
        outline = faint,
        outlineVariant = line,
        inverseSurface = if (dark) ink else bar,
        inverseOnSurface = if (dark) onInk else barInk,
        scrim = Color.Black,
    )

private val LightScheme = LightAppColors.scheme(
    sheet = Color.White,
    dialog = Color.White,
    menu = Color.White,
    errorField = LightAppColors.hue(Hue.RED),
    onSnackbar = Color(0xFFFFD84D),
)

private val DarkScheme = DarkAppColors.scheme(
    sheet = Color(0xFF131516),
    dialog = Color(0xFF1A1D1F),
    menu = Color(0xFF1D2022),
    errorField = DarkAppColors.hue(Hue.RED),
    onSnackbar = Color(0xFF0F1211),
)

private val LocalAppColors = staticCompositionLocalOf { LightAppColors }

object AppTheme {
    val colors: AppColors
        @Composable @ReadOnlyComposable
        get() = LocalAppColors.current
}

/** The colours of light or dark, for a small picture of the one that isn't on now. */
fun colorsOf(dark: Boolean): AppColors = if (dark) DarkAppColors else LightAppColors

/** Whether the app is dark now: because that was chosen in Settings, or because the phone is. */
@Composable
@ReadOnlyComposable
fun Appearance.isDark(): Boolean = when (this) {
    Appearance.LIGHT -> false
    Appearance.DARK -> true
    Appearance.PHONE -> isSystemInDarkTheme()
}

@Composable
fun MyFinanceTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppColors provides colorsOf(dark)) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

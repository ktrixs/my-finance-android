package app.myfinance.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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

/**
 * A colour to print on, which is only a breath of it, the ink that is read on it, and what is [printed] on a whole note of
 * it, one shade away. The full colour is for what is small: a [mark] that stands for it by itself on the page, a bar or a
 * dot, and an [icon] on its field.
 */
@Immutable
data class HueColors(val field: Color, val ink: Color, val printed: Color = field, val mark: Color = field, val icon: Color = ink)

/** A note: its paper, the pattern printed on that one shade away, and the ink on both. */
@Immutable
data class NoteColors(val paper: Color, val pattern: Color, val ink: Color) {
    /** What says less on it is in its ink too, a little thinner. */
    fun quietInk(): Color = ink.copy(alpha = 0.78f)
}

/** Two rows of hills, those far away and those closer by, each with the zigzags printed on it. What is closest is the page itself. */
@Immutable
data class HillColors(val far: Color, val farPrint: Color, val near: Color, val nearPrint: Color)

/**
 * The land that the app opens on and that every tab begins with: its sky, its sun and its hills. Light is that land by day,
 * dark is it at night. What is written on the sky is always ink: neither green nor red reads well on it.
 */
@Immutable
data class LandColors(
    val sky: Color,
    /** The rays of the sun across the sky, one shade away. */
    val ray: Color,
    /** Something to press or to fill in on the sky, and the same while it is chosen or pressed. */
    val box: Color,
    val boxDeep: Color,
    val ink: Color,
    val muted: Color,
    val sun: Color,
    val hills: HillColors,
    /** The hills where the app's logo stands. Under the sky they are the rest of the flag of Rwanda: yellow, then green. */
    val flag: HillColors,
    /** Two months next to each other: this one is near, the one before it is far. */
    val months: HillColors,
    val cloud: Color,
    /** What hangs in the sky hangs on this. */
    val thread: Color,
)

/**
 * The colours of the app. Nearly all of a page is quiet, white by day and black at night, and so are the sky, the notes and
 * the tiles on it: a breath of their colour, to be told apart by. Bright colour is kept for what is small and says something:
 * the sun stands over today, this month's hill is yellow, a bar or a dot is what it counts, green is only money that came in
 * and red only trouble. Words are ink, and so is what can be pressed. Every ink reads at 4.5:1 or more on what it is
 * printed on.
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
    /** The bands printed on the page's own hill: hardly there. */
    val print: Color,
    val ink: Color,
    val onInk: Color,
    val muted: Color,
    /** For what isn't words: a ring, an empty dot. */
    val faint: Color,
    val moneyIn: Color,
    val warning: Color,
    val bad: Color,
    /** The ground that the tabs stand on along the bottom. */
    val bar: Color,
    /** What has just come in stands on this for a moment, with its words in [ink]. */
    val news: Color,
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
    val land: LandColors,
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
    bar = Color.White,
    news = Color(0xFFCDEFD0),
    momo = NoteColors(Color(0xFFFFF1BD), Color(0xFFFFE99C), Color(0xFF1A1400)),
    bank = NoteColors(Color(0xFFE0EEFF), Color(0xFFCFE5FF), Color(0xFF06182E)),
    mokash = NoteColors(Color(0xFFFFE6F1), Color(0xFFFFD9EA), Color(0xFF32061F)),
    binance = NoteColors(Color(0xFFF1F0EB), Color(0xFFE6E4DB), Color(0xFF1A1400)),
    paid = NoteColors(Color(0xFFDDF5DF), Color(0xFFCDEFD0), Color(0xFF03230A)),
    app = NoteColors(Color(0xFF121514), Color(0xFF1E2221), Color.White),
    chartMuted = Color(0xFFC6CBC5),
    chartIncome = Color(0xFF00A05F),
    land = LandColors(
        sky = Color(0xFFD1E7FF),
        ray = Color(0xFFDFEFFF),
        box = Color.White,
        boxDeep = Color(0xFFEFF7FF),
        ink = Color(0xFF0F1211),
        muted = Color(0xFF344A61),
        sun = Color(0xFFFFD233),
        hills = HillColors(Color(0xFFB7D8FA), Color(0xFFC3DFFB), Color(0xFFE4F1FF), Color(0xFFEFF7FF)),
        months = HillColors(Color(0xFFA9D0F8), Color(0xFFB7D8FA), Color(0xFFFFD233), Color(0xFFFFC61A)),
        flag = HillColors(Color(0xFFFFD61F), Color(0xFFFFC814), Color(0xFF23754A), Color(0xFF2D8457)),
        cloud = Color.White,
        thread = Color(0xFF0F1211),
    ),
    hues = mapOf(
        Hue.YELLOW to HueColors(Color(0xFFFFF2C6), Color(0xFF1A1400), Color(0xFFFFEBA9), Color(0xFFF0BC1E), Color(0xFF8A6300)),
        Hue.ORANGE to HueColors(Color(0xFFFFE8D7), Color(0xFF2B1000), Color(0xFFFFDDC4), Color(0xFFF39A58), Color(0xFFB04C00)),
        Hue.RED to HueColors(Color(0xFFFFE4E0), Color(0xFF330500), Color(0xFFFFD6D0), Color(0xFFEE8478), Color(0xFFB3261E)),
        Hue.MAGENTA to HueColors(Color(0xFFFFE6F2), Color(0xFF32061F), Color(0xFFFFD9EA), Color(0xFFEB87B8), Color(0xFFA8246C)),
        Hue.VIOLET to HueColors(Color(0xFFECE7FF), Color(0xFF170740), Color(0xFFE0D8FF), Color(0xFFA48BEF), Color(0xFF5B3FC4)),
        Hue.BLUE to HueColors(Color(0xFFE2F0FF), Color(0xFF06182E), Color(0xFFD2E7FF), Color(0xFF6DB0F2), Color(0xFF1B60AC)),
        Hue.AQUA to HueColors(Color(0xFFDAF6F2), Color(0xFF002422), Color(0xFFC7F0EB), Color(0xFF4AC2B8), Color(0xFF0A756D)),
        Hue.GREEN to HueColors(Color(0xFFDFF6E1), Color(0xFF03230A), Color(0xFFCFF0D3), Color(0xFF64C578), Color(0xFF1B7436)),
        Hue.GRAY to HueColors(Color(0xFFE9ECE7), Color(0xFF0F1211), Color(0xFFDFE3DC), Color(0xFFBCC2BC), Color(0xFF4A504D)),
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
    bar = Color(0xFF16181A),
    news = Color(0xFF12371D),
    momo = NoteColors(Color(0xFF242114), Color(0xFF37300F), Color(0xFFF3F5F2)),
    bank = NoteColors(Color(0xFF17212C), Color(0xFF1D3044), Color(0xFFF3F5F2)),
    mokash = NoteColors(Color(0xFF261A21), Color(0xFF3A2230), Color(0xFFF3F5F2)),
    binance = NoteColors(Color(0xFF201F1D), Color(0xFF2D2B26), Color(0xFFF3F5F2)),
    paid = NoteColors(Color(0xFF12211A), Color(0xFF173024), Color(0xFFF3F5F2)),
    app = NoteColors(Color(0xFF272B2E), Color(0xFF33383B), Color(0xFFF3F5F2)),
    chartMuted = Color(0xFF3F4547),
    chartIncome = Color(0xFF2FBF78),
    land = LandColors(
        sky = Color(0xFF0D1F3E),
        ray = Color(0xFF132A50),
        box = Color(0xFF1E3A68),
        boxDeep = Color(0xFF2B4C82),
        ink = Color.White,
        muted = Color(0xFFC6D9F2),
        sun = Color(0xFFFFD233),
        hills = HillColors(Color(0xFF1D3A67), Color(0xFF234373), Color(0xFF142743), Color(0xFF19304F)),
        months = HillColors(Color(0xFF2B4C82), Color(0xFF335792), Color(0xFFF4C726), Color(0xFFECBA04)),
        flag = HillColors(Color(0xFFDEA00E), Color(0xFFEAAD20), Color(0xFF1C6640), Color(0xFF25764C)),
        cloud = Color(0xFF223F72),
        thread = Color(0xFF7090C0),
    ),
    hues = mapOf(
        Hue.YELLOW to HueColors(Color(0xFF312B18), Color(0xFFF3F5F2), Color(0xFF3F371C), Color(0xFFEAC233), Color(0xFFEDCA58)),
        Hue.ORANGE to HueColors(Color(0xFF32251B), Color(0xFFF3F5F2), Color(0xFF402E20), Color(0xFFEE9B58), Color(0xFFF1A76E)),
        Hue.RED to HueColors(Color(0xFF34221F), Color(0xFFF3F5F2), Color(0xFF432A27), Color(0xFFF6857A), Color(0xFFF9948A)),
        Hue.MAGENTA to HueColors(Color(0xFF31232B), Color(0xFFF3F5F2), Color(0xFF402C36), Color(0xFFEB8FBF), Color(0xFFEF9DC7)),
        Hue.VIOLET to HueColors(Color(0xFF272533), Color(0xFFF3F5F2), Color(0xFF322E42), Color(0xFFB19AF1), Color(0xFFBAA6F3)),
        Hue.BLUE to HueColors(Color(0xFF1E2934), Color(0xFFF3F5F2), Color(0xFF253443), Color(0xFF75B5F6), Color(0xFF86BEF8)),
        Hue.AQUA to HueColors(Color(0xFF1B2C2B), Color(0xFFF3F5F2), Color(0xFF203937), Color(0xFF56CAC2), Color(0xFF70D1C9)),
        Hue.GREEN to HueColors(Color(0xFF1E2C21), Color(0xFFF3F5F2), Color(0xFF253829), Color(0xFF71C883), Color(0xFF84CF92)),
        Hue.GRAY to HueColors(Color(0xFF282C2F), Color(0xFFF3F5F2), Color(0xFF303538), Color(0xFF8F9693), Color(0xFFC2C7C4)),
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
        inverseSurface = if (dark) ink else app.paper,
        inverseOnSurface = if (dark) onInk else app.ink,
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

/** For what stands on the sky instead of the page. What is green or red elsewhere is ink there. */
private fun AppColors.onSky() = copy(
    page = land.sky,
    box = land.box,
    boxDeep = land.boxDeep,
    line = land.ray,
    print = land.ray,
    ink = land.ink,
    muted = land.muted,
    faint = land.muted,
    moneyIn = land.ink,
    warning = land.ink,
    bad = land.ink,
    chartMuted = land.boxDeep,
)

private fun AppColors.skyScheme() = scheme(sheet = land.sky, dialog = land.sky, menu = land.box, errorField = hue(Hue.RED), onSnackbar = land.sun)

private val LightSkyColors = LightAppColors.onSky()
private val DarkSkyColors = DarkAppColors.onSky()
private val LightSkyScheme = LightSkyColors.skyScheme()
private val DarkSkyScheme = DarkSkyColors.skyScheme()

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

/** Everything in it takes the colours that read on the sky: the same buttons, fields and words as on a page. */
@Composable
fun OnSky(content: @Composable () -> Unit) {
    val dark = AppTheme.colors.dark
    CompositionLocalProvider(LocalAppColors provides if (dark) DarkSkyColors else LightSkyColors) {
        MaterialTheme(colorScheme = if (dark) DarkSkyScheme else LightSkyScheme) {
            CompositionLocalProvider(LocalContentColor provides AppTheme.colors.ink, content = content)
        }
    }
}

/** For what stands on a note instead of the page. What is green or red elsewhere is its ink there. */
private fun AppColors.onNote(note: NoteColors) = copy(
    page = note.paper,
    box = lerp(note.paper, note.ink, 0.1f),
    boxDeep = lerp(note.paper, note.ink, 0.2f),
    line = lerp(note.paper, note.ink, 0.2f),
    print = note.pattern,
    ink = note.ink,
    onInk = note.paper,
    muted = note.quietInk(),
    faint = note.quietInk(),
    moneyIn = note.ink,
    warning = note.ink,
    bad = note.ink,
    chartMuted = lerp(note.paper, note.ink, 0.24f),
)

/** Everything in it takes the colours that read on this [note]: the same buttons, figures and words as on a page. */
@Composable
fun OnNote(note: NoteColors, content: @Composable () -> Unit) {
    val page = AppTheme.colors
    val here = remember(page, note) { page.onNote(note) }
    val scheme = remember(here) { here.scheme(sheet = here.page, dialog = here.page, menu = here.box, errorField = page.hue(Hue.RED), onSnackbar = here.page) }
    CompositionLocalProvider(LocalAppColors provides here) {
        MaterialTheme(colorScheme = scheme) { CompositionLocalProvider(LocalContentColor provides here.ink, content = content) }
    }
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

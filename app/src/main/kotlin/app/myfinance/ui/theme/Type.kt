package app.myfinance.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.myfinance.R

// Google Sans Flex (SIL Open Font License, see assets/licenses) can be drawn at any weight and width. These are the
// nine cuts of it the app uses, with the letters it needs: how they were made is in the README, "The typeface".

/** What is read: names, sentences, buttons. */
val Sans = FontFamily(
    Font(R.font.sans_regular, FontWeight.Normal),
    Font(R.font.sans_medium, FontWeight.Medium),
    Font(R.font.sans_semibold, FontWeight.SemiBold),
    Font(R.font.sans_bold, FontWeight.Bold),
)

/** What a page is called: a little narrower, and heavier. */
private val SansTitle = FontFamily(Font(R.font.sans_title, FontWeight.Bold))

/** The figure a page is about: narrow and heavy, so that seven digits stay large on a phone. Its currency is lighter. */
private val SansFigures = FontFamily(
    Font(R.font.sans_figures_semibold, FontWeight.SemiBold),
    Font(R.font.sans_figures, FontWeight.Bold),
)

/** Amounts in a list. */
private val SansAmounts = FontFamily(Font(R.font.sans_amounts, FontWeight.SemiBold))

/** The app's name, as large as it is written when the app opens. It has no other letters. */
val SansName = FontFamily(Font(R.font.sans_name, FontWeight.Black))

/** Digits of equal width, for amounts that line up in lists and on chart axes, and that turn in place. */
private const val EVEN_DIGITS = "tnum"
val TabularNumbers = TextStyle(fontFeatureSettings = EVEN_DIGITS)

/** The lines of a sentence come out alike, so that no word is left alone on the last one. */
private fun words(weight: FontWeight, size: Double, line: Int, family: FontFamily = Sans, tracking: Double = 0.0) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.em,
    lineBreak = LineBreak.Heading,
)

private fun figure(size: Double, line: Int, family: FontFamily = SansFigures, weight: FontWeight = FontWeight.Bold, tracking: Double = -0.02) =
    words(weight, size, line, family, tracking).copy(fontFeatureSettings = EVEN_DIGITS)

/** The display sizes are for figures, the headlines for what a page and its parts are called. */
val AppTypography = Typography(
    displayLarge = figure(60.0, 64),
    displayMedium = figure(46.0, 50),
    displaySmall = figure(34.0, 38),
    headlineLarge = words(FontWeight.Bold, 34.0, 40, SansTitle, tracking = -0.02),
    headlineMedium = words(FontWeight.Bold, 27.0, 33, SansTitle, tracking = -0.015),
    headlineSmall = words(FontWeight.Bold, 21.0, 26, tracking = -0.005),
    titleLarge = words(FontWeight.Bold, 18.0, 24),
    titleMedium = words(FontWeight.SemiBold, 16.0, 22),
    titleSmall = words(FontWeight.SemiBold, 15.0, 20),
    bodyLarge = words(FontWeight.Normal, 16.0, 23),
    bodyMedium = words(FontWeight.Normal, 15.0, 21),
    bodySmall = words(FontWeight.Normal, 13.5, 18),
    labelLarge = words(FontWeight.SemiBold, 14.5, 20),
    labelMedium = words(FontWeight.Medium, 13.5, 18),
    labelSmall = words(FontWeight.Medium, 12.0, 15),
)

/** For what you type: a line is filled before the next one starts, and stays as it was. */
val TextStyle.typed: TextStyle get() = copy(lineBreak = LineBreak.Simple)

/** Figures that no size of Material's stands for. */
object Figures {
    /** Everything you have, on Home. */
    val total = figure(68.0, 72)

    /** What an account holds, on its note. */
    val note = figure(27.0, 30, tracking = -0.015)

    /** An amount at the end of a row. */
    val row = figure(18.0, 22, SansAmounts, FontWeight.SemiBold, tracking = -0.005)

    /** One that says less: a day's total, a figure under a bar. */
    val small = figure(15.0, 20, SansAmounts, FontWeight.SemiBold, tracking = 0.0)
}

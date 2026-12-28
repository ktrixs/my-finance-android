package app.myfinance.ui.system

import android.app.UiModeManager
import android.content.Context
import android.graphics.Color as AndroidColor
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import app.myfinance.data.settings.Appearance

/**
 * Gives the clock at the top of the screen and the buttons at the bottom the app's colours. Behind those buttons there
 * is a bar, for what is scrolled under them. While the app [opens] there is none: the land goes down to the end.
 */
fun ComponentActivity.paintBars(dark: Boolean, opens: Boolean) = enableEdgeToEdge(
    statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { dark },
    navigationBarStyle = when {
        !opens -> SystemBarStyle.auto(LIGHT_BAR, DARK_BAR) { dark }
        dark -> SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        else -> SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
    },
)

/** [paintBars], and the same for what shows behind the app for the moment in which the window changes its size. */
fun ComponentActivity.paintAround(dark: Boolean, background: Color, opens: Boolean = false) {
    paintBars(dark, opens)
    window.setBackgroundDrawable(background.toArgb().toDrawable())
}

/**
 * Has Android open the app in these colours: the screen it shows while the app starts comes before anything the app can
 * draw. Android 12 and later remember this for the app. Before that, this screen goes by the phone.
 */
fun Appearance.tellAndroid(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val mode = when (this) {
        Appearance.LIGHT -> UiModeManager.MODE_NIGHT_NO
        Appearance.DARK -> UiModeManager.MODE_NIGHT_YES
        // For a single app, this means whatever the phone is in.
        Appearance.PHONE -> UiModeManager.MODE_NIGHT_AUTO
    }
    try {
        context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode)
    } catch (e: RuntimeException) {
        Log.w("LightOrDark", "Android didn't take the app's colours", e)
    }
}

// Behind the buttons at the bottom before Android 10, which can't do this by itself. The same as Android's own.
private val LIGHT_BAR = AndroidColor.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_BAR = AndroidColor.argb(0x80, 0x1b, 0x1b, 0x1b)

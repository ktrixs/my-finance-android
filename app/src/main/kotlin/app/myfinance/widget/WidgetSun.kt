package app.myfinance.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import app.myfinance.R
import app.myfinance.ui.land.SUN_POINTS
import app.myfinance.ui.land.SunShape

/**
 * The points around the widget's sun, [lit] of them bright, as [app.myfinance.ui.land.SunGauge] has them in the app. They
 * are only a mask, and the layout gives them their colour: so they change over from light to dark with the phone, without
 * the app.
 */
internal fun widgetPoints(context: Context, lit: Int): Bitmap {
    val size = context.resources.getDimensionPixelSize(R.dimen.widget_sun)
    val point = Path().apply {
        moveTo(SunShape.FOOT, -SunShape.HALF_WIDE)
        lineTo(1f, 0f)
        lineTo(SunShape.FOOT, SunShape.HALF_WIDE)
        close()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    return createBitmap(size, size, Bitmap.Config.ALPHA_8).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.translate(size / 2f, size / 2f)
        canvas.scale(size / 2f, size / 2f)
        repeat(SUN_POINTS) { i ->
            paint.alpha = if (i < SUN_POINTS - lit) (SunShape.GONE_OUT * 255).toInt() else 255
            canvas.withRotation(SunShape.turned(i)) { drawPath(point, paint) }
        }
    }
}

package app.myfinance.ui.land

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.myfinance.ui.theme.AppColors
import app.myfinance.ui.theme.AppTheme
import app.myfinance.ui.theme.MyFinanceTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The hills as Android gets them. It paints shapes with many corners on the processor, and keeps what it painted only while
 * they are moved by whole dots and most of them is to be seen: otherwise every frame of the opening costs a new painting.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-mdpi", application = Application::class)
class HillsTest {
    @get:Rule
    val compose = createComposeRule()

    /** What a phone was asked to paint: which shape, how far from its place, and how high. */
    private data class Painted(val shape: Path, val x: Float, val y: Float, val steep: Float)

    /** Writes down every shape on its way to the screen, and where it goes. */
    private class Watched(private val canvas: Canvas) : Canvas by canvas {
        private data class Place(val x: Float = 0f, val y: Float = 0f, val steep: Float = 1f)

        private val places = ArrayDeque(listOf(Place()))
        val painted = mutableListOf<Painted>()

        override fun save() {
            places += places.last()
            canvas.save()
        }

        override fun restore() {
            places.removeLast()
            canvas.restore()
        }

        override fun translate(dx: Float, dy: Float) {
            places += places.removeLast().run { copy(x = x + dx, y = y + dy * steep) }
            canvas.translate(dx, dy)
        }

        override fun scale(sx: Float, sy: Float) {
            assertEquals("hills are never made wider", 1f, sx)
            places += places.removeLast().run { copy(steep = steep * sy) }
            canvas.scale(sx, sy)
        }

        override fun drawPath(path: Path, paint: Paint) {
            places.last().let { painted += Painted(path, it.x, it.y, it.steep) }
            canvas.drawPath(path, paint)
        }
    }

    private val phone = Density(2.625f)
    private val screen = Size(1080f, 2400f)

    private fun painted(draws: DrawScope.() -> Unit): List<Painted> {
        val canvas = Watched(Canvas(ImageBitmap(screen.width.toInt(), screen.height.toInt())))
        CanvasDrawScope().draw(phone, LayoutDirection.Ltr, canvas, screen, draws)
        return canvas.painted
    }

    @Test
    fun `hills that only move are the same few paintings all the way`() {
        lateinit var colors: AppColors
        compose.setContent { MyFinanceTheme(false) { colors = AppTheme.colors } }
        val hills = compose.runOnIdle { LandHills(phone, screen, colors.land.flag, colors.page, colors.print) }
        val stand = Stand(Offset(540f, 700f), 280f, 0f, hills = 1610.3f, apart = 214.6f, steep = 0.83f)
        val all = (0..90).flatMap { frame ->
            painted { hills.run { draw(stand, time = 16.6f * frame, aslant = 0.4f - 0.0071f * frame) } }
        }
        assertTrue("they do move: ${all.map { it.y }.distinct().size}", all.map { it.y }.distinct().size > 100 && all.map { it.x }.distinct().size > 5)
        all.forEach { assertTrue("$it", it.x % 1f == 0f && it.y % 1f == 0f) }
        assertEquals("the ground and the bands of three rows", 6, all.map { it.shape to it.steep }.distinct().size)
        // Once they have come up. Before that they are under the end of the screen.
        painted { hills.run { draw(stand, time = null) } }.filter { it.y < screen.height * 0.8f }.forEach {
            val high = it.shape.getBounds().run { top * it.steep + it.y to bottom * it.steep + it.y }
            assertTrue("no more than half of it out of sight: $high", high.second - minOf(high.second, screen.height) < (high.second - high.first) / 2)
        }
    }

    @Test
    fun `the plain ground under the hills goes on from them without a gap`() {
        val hills = Hills(zigzags(screen.width, wave = 400f, rise = 130.4f, shift = 60f), step = 34f)
        val picture = ImageBitmap(screen.width.toInt(), screen.height.toInt())
        for (down in listOf(500f, 500.4f, 500.5f, 731.9f)) for (steep in listOf(0.46f, 0.83f, 1f)) {
            CanvasDrawScope().draw(phone, LayoutDirection.Ltr, Canvas(picture), screen) {
                drawRect(Color.Blue)
                hills.run { draw(aside = 0f, down, steep, paper = Color.White, ink = Color.White, bands = 0) }
            }
            val dots = picture.asAndroidBitmap()
            for (x in listOf(5, 60, 160, 260, 700, 1075)) {
                val column = List(screen.height.toInt()) { dots.getPixel(x, it) }
                val edge = column.indexOfFirst { it == Color.White.toArgb() }
                assertTrue("at $x, $down and $steep high: from $edge on", column.drop(edge).all { it == Color.White.toArgb() } && edge in 400..1000)
            }
        }
    }

    @Test
    fun `where a land that turns ends there is nothing to see of it in the page`() {
        val from = Standing(SunAt(Offset(200f, 100f), 20f), zigzags(360f, wave = 90f, rise = 60f, shift = 10f, top = 140.3f))
        val to = Standing(SunAt(Offset(80f, 80f), 20f), Ridge(floatArrayOf(0f, 360f), floatArrayOf(120.6f, 260.7f)))
        val between = LandBetween(from, to)
        var way by mutableFloatStateOf(0f)
        var page = Color.Unspecified
        compose.setContent {
            MyFinanceTheme(false) {
                page = AppTheme.colors.page
                Box(Modifier.fillMaxSize().background(Color.Black)) { LandOnTheWay({ between }, { way }) }
            }
        }
        val seen = (0..20).map { step ->
            compose.runOnIdle { way = step / 20f }
            compose.waitForIdle()
            val picture: Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            // The last dots of the hills' layer, and the first of the plain ground after it. No hill's edge is that low here.
            val across = (between.foot.toInt() - 1..between.foot.toInt()).map { y -> List(100) { x -> picture.getPixel(x, y) }.toSet() }
            assertEquals("at $way", across[0], across[1])
            across[0].single()
        }
        assertEquals("all paper at first", page.toArgb(), seen.first())
        assertEquals("all page in the end", Color.Black.toArgb(), seen.last())
    }
}

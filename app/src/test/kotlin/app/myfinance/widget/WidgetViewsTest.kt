package app.myfinance.widget

import android.app.Application
import android.util.SizeF
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.graphics.get
import app.myfinance.R
import app.myfinance.widget.WidgetViews.Layout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h880dp-xhdpi", application = Application::class)
class WidgetViewsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val content = WidgetContent(
        time = "21:49",
        today = "17,800",
        todaySays = "RWF left today",
        sunLit = 16,
        total = "2,883,883 RWF",
        totalNote = "On 4 accounts",
        spentLabel = "Spent in December",
        spentValue = "1,091,870 RWF",
        spentNote = "118% more than Nov",
    )

    private fun views(layout: Layout) = WidgetViews.views(context, content, layout)

    private val density get() = context.resources.displayMetrics.density

    /** The widget as a phone draws it. */
    private fun drawn(views: RemoteViews, room: SizeF): ViewGroup = (views.apply(context, FrameLayout(context)) as ViewGroup).apply {
        measure(
            MeasureSpec.makeMeasureSpec((room.width * density).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((room.height * density).toInt(), MeasureSpec.EXACTLY),
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    /** Where [view] is on this widget, in dp: its top and its bottom. */
    private fun ViewGroup.place(view: View): ClosedFloatingPointRange<Float> {
        val place = android.graphics.Rect(0, 0, view.width, view.height)
        offsetDescendantRectToMyCoords(view, place)
        return place.top / density..place.bottom / density
    }

    /** What is wrong with each layout in the least room it is chosen for, with small and with large text. */
    private fun problems(find: (Layout, widget: ViewGroup) -> String?): List<String> = listOf(0.85f, 1f, 1.3f, 2f).flatMap { fontScale ->
        RuntimeEnvironment.setFontScale(fontScale)
        Layout.entries.mapNotNull { layout -> find(layout, drawn(views(layout), layout.size(context)))?.let { "$layout at $fontScale: $it" } }
    }

    private val texts = listOf(
        R.id.widget_today, R.id.widget_today_says, R.id.widget_time,
        R.id.widget_total_value, R.id.widget_total_note, R.id.widget_spent_label, R.id.widget_spent_value, R.id.widget_spent_note,
    )

    @Test
    fun `all of a layout fits in the least room it is chosen for`() {
        val cut = problems { _, widget ->
            val inside = widget.paddingTop / density..(widget.height - widget.paddingBottom) / density
            (texts + R.id.widget_gauge).mapNotNull { widget.findViewById<View>(it) }.filter { it.visibility == View.VISIBLE && it.height > 0 }.mapNotNull { view ->
                val place = widget.place(view)
                "${context.resources.getResourceEntryName(view.id)} is at $place of $inside".takeIf { place.start < inside.start - 0.5f || place.endInclusive > inside.endInclusive + 0.5f }
            }.joinToString().ifEmpty { null }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test
    fun `nothing is cut short, and today's figure stays large`() {
        val cut = problems { _, widget ->
            val today = widget.findViewById<TextView>(R.id.widget_today)
            texts.mapNotNull { widget.findViewById<TextView>(it) }
                .filter { it.visibility == View.VISIBLE && it.layout != null }
                .filter { it.layout.getLineWidth(0) > it.width || it.layout.lineCount > 1 || it.layout.getEllipsisCount(0) > 0 || (it === today && it.textSize < FIGURE_DP * density) }
                .joinToString { "${it.text} at ${it.textSize / density} dp" }
                .ifEmpty { null }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test
    fun `words that take two lines are all there too`() {
        for (words in listOf("RWF short before payday", "Needs a MoMo or I&M balance")) for (layout in Layout.entries) {
            val widget = drawn(WidgetViews.views(context, content.copy(today = "1,335,000", todaySays = words), layout), layout.size(context))
            val says = widget.findViewById<TextView>(R.id.widget_today_says)
            assertTrue("$layout: $words", says.layout.getEllipsisCount(says.lineCount - 1) == 0 && widget.place(says).endInclusive <= widget.height / density)
        }
    }

    @Test
    fun `a higher widget keeps the boxes at the bottom and today's figure in the middle of what is left`() {
        val widget = drawn(views(Layout.FULL), SizeF(330f, 240f))
        assertEquals(widget.height - widget.paddingBottom, widget.getChildAt(widget.childCount - 1).bottom)
        val gauge = widget.place(widget.findViewById(R.id.widget_gauge))
        val boxes = widget.getChildAt(widget.childCount - 1).top / density
        assertEquals("the same room over the sun as under it", gauge.start - widget.paddingTop / density, boxes - 8 - gauge.endInclusive, 1f)
    }

    @Test
    fun `a widget made higher gets its notes back, and one made wider its sun`() {
        val higher = drawn(views(Layout.MEDIUM), Layout.FULL.size(context))
        assertEquals(View.GONE, higher.findViewById<View>(R.id.widget_total_note).visibility)
        // What a launcher does with the views it already has.
        views(Layout.FULL).reapply(context, higher)
        assertEquals(View.VISIBLE, higher.findViewById<View>(R.id.widget_total_note).visibility)
        assertEquals(View.VISIBLE, higher.findViewById<View>(R.id.widget_spent_note).visibility)

        val wider = drawn(views(Layout.WORDS), Layout.WIDE.size(context))
        assertEquals(View.GONE, wider.findViewById<View>(R.id.widget_gauge).visibility)
        views(Layout.WIDE).reapply(context, wider)
        assertEquals(View.VISIBLE, wider.findViewById<View>(R.id.widget_gauge).visibility)
    }

    @Test
    fun `the points of the sun go out from the top, round to the right`() {
        fun lit(points: Int): List<Boolean> = widgetPoints(context, points).let { sun ->
            val middle = sun.width / 2f
            // Halfway along each point.
            List(24) { i ->
                val at = Math.toRadians(-90 + 15 * (i + 0.5))
                val reach = middle * 0.75f
                (sun[(middle + reach * Math.cos(at)).toInt(), (middle + reach * Math.sin(at)).toInt()] ushr 24) > 200
            }
        }
        assertEquals(List(24) { true }, lit(24))
        assertEquals(List(24) { it >= 8 }, lit(16))
        assertEquals(List(24) { false }, lit(0))
    }

    @Test
    fun `the largest layout that fits is chosen`() {
        assertEquals(Layout.FULL, Layout.fitting(context, widthDp = 330, heightDp = 190))
        assertEquals(Layout.MEDIUM, Layout.fitting(context, widthDp = 330, heightDp = 150))
        assertEquals(Layout.WIDE, Layout.fitting(context, widthDp = 330, heightDp = 100))
        assertEquals(Layout.SQUARE, Layout.fitting(context, widthDp = 160, heightDp = 180))
        assertEquals(Layout.WORDS, Layout.fitting(context, widthDp = 160, heightDp = 90))
    }

    @Test
    fun `a widget too small for any layout shows the words alone, and one of unknown size the full one`() {
        assertEquals(Layout.WORDS, Layout.fitting(context, widthDp = 60, heightDp = 40))
        assertEquals(Layout.FULL, Layout.fitting(context, widthDp = 0, heightDp = 0))
    }

    /** Before Android 12 nothing keeps the rays inside the round corners, so there are none. */
    @Test
    fun `the rays are there from Android 12 on`() {
        assertEquals(View.VISIBLE, drawn(views(Layout.FULL), SizeF(330f, 190f)).findViewById<View>(R.id.widget_rays).visibility)
    }

    @Test
    @Config(sdk = [29])
    fun `an older phone gets the same widget without rays`() {
        val widget = drawn(views(Layout.FULL), SizeF(330f, 190f))
        assertEquals(View.GONE, widget.findViewById<View>(R.id.widget_rays).visibility)
        assertEquals("17,800", widget.findViewById<TextView>(R.id.widget_today).text.toString())
        assertTrue(widget.findViewById<View>(R.id.widget_gauge).height > 0)
    }

    private companion object {
        /** Smaller than this, today's figure would no longer be what is seen first. */
        const val FIGURE_DP = 28f
    }
}

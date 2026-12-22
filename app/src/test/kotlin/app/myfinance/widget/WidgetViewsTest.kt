package app.myfinance.widget

import android.app.Application
import android.util.SizeF
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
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
        total = "2,883,883 RWF",
        safeLabel = "Safe to spend",
        safeValue = "54,200 RWF",
        safeNote = "a day to 20 Jan",
        spentLabel = "Spent in December",
        spentValue = "1,091,870 RWF",
        spentNote = "118% more than Nov",
    )

    private fun views(layout: Layout) = when (layout) {
        Layout.SMALL -> WidgetViews.small(context, content)
        Layout.MEDIUM -> WidgetViews.medium(context, content)
        Layout.FULL -> WidgetViews.full(context, content)
    }

    private val density get() = context.resources.displayMetrics.density

    /** The widget as a phone draws it. */
    private fun drawn(views: RemoteViews, room: SizeF): ViewGroup = (views.apply(context, FrameLayout(context)) as ViewGroup).apply {
        measure(
            MeasureSpec.makeMeasureSpec((room.width * density).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec((room.height * density).toInt(), MeasureSpec.EXACTLY),
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    /** What is wrong with each layout in the least room it is chosen for, with small and with large text. */
    private fun problems(find: (Layout, room: SizeF) -> String?): List<String> = listOf(0.85f, 1f, 1.3f, 2f).flatMap { fontScale ->
        RuntimeEnvironment.setFontScale(fontScale)
        Layout.entries.mapNotNull { layout -> find(layout, layout.size(context))?.let { "$layout at $fontScale: $it" } }
    }

    @Test
    fun `all of a layout fits in the least room it is chosen for, with a readable total`() {
        val cut = problems { layout, room ->
            val widget = drawn(views(layout), room)
            val total = widget.findViewById<View>(R.id.widget_total).height / density
            val sticksOut = (widget.getChildAt(widget.childCount - 1).bottom - (widget.height - widget.paddingBottom)) / density
            "$sticksOut dp stick out, the total is $total dp high".takeIf { sticksOut > 0 || total < TOTAL_DP }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test
    fun `a higher widget gives its room to the total and keeps the boxes at the bottom`() {
        val least = Layout.FULL.size(context)
        val widget = drawn(views(Layout.FULL), SizeF(330f, 210f))
        assertTrue(widget.findViewById<View>(R.id.widget_total).height > drawn(views(Layout.FULL), least).findViewById<View>(R.id.widget_total).height)
        assertEquals(widget.height - widget.paddingBottom, widget.getChildAt(widget.childCount - 1).bottom)
    }

    @Test
    fun `no figure is cut short`() {
        val cut = problems { layout, room ->
            val widget = drawn(views(layout), room)
            listOf(R.id.widget_total, R.id.widget_safe_value, R.id.widget_spent_value)
                .mapNotNull { widget.findViewById<TextView>(it) }
                .filter { it.layout.getLineWidth(0) > it.width || it.layout.lineCount > 1 || it.layout.getEllipsisCount(0) > 0 }
                .joinToString { "${it.text}" }
                .ifEmpty { null }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test
    fun `a widget made higher gets its notes and its edges back`() {
        val room = Layout.FULL.size(context)
        val new = drawn(views(Layout.FULL), room)
        val resized = drawn(views(Layout.MEDIUM), room)
        assertEquals(View.GONE, resized.findViewById<View>(R.id.widget_safe_note).visibility)
        // What a launcher does with the views it already has.
        views(Layout.FULL).reapply(context, resized)
        assertEquals(View.VISIBLE, resized.findViewById<View>(R.id.widget_safe_note).visibility)
        assertEquals(View.VISIBLE, resized.findViewById<View>(R.id.widget_spent_note).visibility)
        assertEquals("Safe to spend", resized.findViewById<TextView>(R.id.widget_safe_label).text.toString())
        assertEquals(new.paddingTop, resized.paddingTop)
        assertEquals(new.paddingStart, resized.paddingStart)
    }

    @Test
    fun `the largest layout that fits is chosen`() {
        assertEquals(Layout.FULL, Layout.fitting(context, widthDp = 330, heightDp = 180))
        assertEquals(Layout.MEDIUM, Layout.fitting(context, widthDp = 330, heightDp = 145))
        assertEquals(Layout.SMALL, Layout.fitting(context, widthDp = 330, heightDp = 110))
        assertEquals(Layout.SMALL, Layout.fitting(context, widthDp = 160, heightDp = 180))
    }

    @Test
    fun `a widget too small for any layout shows the small one, and one of unknown size the full one`() {
        assertEquals(Layout.SMALL, Layout.fitting(context, widthDp = 60, heightDp = 40))
        assertEquals(Layout.FULL, Layout.fitting(context, widthDp = 0, heightDp = 0))
    }

    private companion object {
        /** Lower than this, the total would shrink to fit. */
        const val TOTAL_DP = 30f
    }
}

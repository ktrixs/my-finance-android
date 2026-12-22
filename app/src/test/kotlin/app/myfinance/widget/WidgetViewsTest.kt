package app.myfinance.widget

import android.app.Application
import android.util.SizeF
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import app.myfinance.R
import app.myfinance.widget.WidgetViews.Layout
import org.junit.Assert.assertEquals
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

    /** The widget as a phone draws it, [heightDp] high or, without one, as high as it wants to be. */
    private fun drawn(views: RemoteViews, widthDp: Float, heightDp: Float? = null): View {
        val density = context.resources.displayMetrics.density
        val height = heightDp?.let { MeasureSpec.makeMeasureSpec((it * density).toInt(), MeasureSpec.EXACTLY) }
            ?: MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        return views.apply(context, FrameLayout(context)).apply {
            measure(MeasureSpec.makeMeasureSpec((widthDp * density).toInt(), MeasureSpec.EXACTLY), height)
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    /** What is wrong with each layout in the least room it is chosen for, with small and with large text. */
    private fun problems(find: (Layout, room: SizeF) -> String?): List<String> = listOf(0.85f, 1f, 1.3f, 2f).flatMap { fontScale ->
        RuntimeEnvironment.setFontScale(fontScale)
        Layout.entries.mapNotNull { layout -> find(layout, layout.size(context))?.let { "$layout at $fontScale: $it" } }
    }

    @Test
    fun `all of a layout fits in the least room it is chosen for`() {
        val cut = problems { layout, room ->
            val needed = drawn(views(layout), room.width).height / context.resources.displayMetrics.density
            "needs $needed dp and gets ${room.height} dp".takeIf { needed > room.height }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test
    fun `no figure is cut short`() {
        val cut = problems { layout, room ->
            val widget = drawn(views(layout), room.width, room.height)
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
        val new = drawn(views(Layout.FULL), room.width, room.height)
        val resized = drawn(views(Layout.MEDIUM), room.width, room.height)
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
}

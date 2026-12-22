package app.myfinance.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The smooth line of the charts. It may round corners, but not the figures. */
class CurveTest {
    @Test
    fun `it goes through every point and never past the two it is between`() {
        val random = Random(4)
        repeat(500) {
            val count = random.nextInt(2, 40)
            var x = 0f
            val xs = FloatArray(count) { i -> if (i == 0) 0f else { x += random.nextFloat() * 30 + 1; x } }
            // Whole steps now and then, so there are flat stretches and equal neighbours too.
            val ys = FloatArray(count) { if (random.nextBoolean()) random.nextInt(0, 4) * 50f else random.nextFloat() * 300 }
            val curve = Curve(xs, ys)
            for (i in 0 until count) assertEquals(ys[i], curve.at(xs[i]), 0.01f)
            for (i in 0 until count - 1) {
                val low = minOf(ys[i], ys[i + 1]) - 0.05f
                val high = maxOf(ys[i], ys[i + 1]) + 0.05f
                for (step in 1..19) {
                    val y = curve.at(xs[i] + (xs[i + 1] - xs[i]) * step / 20)
                    assertTrue("$y between ${ys[i]} and ${ys[i + 1]}", y in low..high)
                }
            }
        }
    }

    @Test
    fun `money added up day by day never seems to go back`() {
        val days = FloatArray(31) { it * 10f }
        var sum = 0f
        val random = Random(9)
        val spent = FloatArray(31) { sum += if (random.nextInt(3) == 0) random.nextFloat() * 80 else 0f; sum }
        val curve = Curve(days, spent)
        var before = curve.at(0f)
        for (step in 1..3_000) {
            val now = curve.at(step / 10f)
            assertTrue(now >= before - 0.01f)
            before = now
        }
    }

    @Test
    fun `before the first point and after the last it stays level`() {
        val curve = Curve(floatArrayOf(10f, 20f), floatArrayOf(5f, 9f))
        assertEquals(5f, curve.at(0f), 0f)
        assertEquals(9f, curve.at(50f), 0f)
        assertEquals("two points make a straight line", 7f, curve.at(15f), 0.001f)
        assertEquals(3f, Curve(floatArrayOf(4f), floatArrayOf(3f)).at(9f), 0f)
    }
}

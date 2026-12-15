package com.example.pjm_match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

class PjmSlidingWindowTest {

    private fun frame(id: Int) = arrayOf(floatArrayOf(id.toFloat(), 0f, 0f))

    private fun id(frame: Array<FloatArray>) = frame[0][0].toInt()

    private fun feed(window: PjmSlidingWindow, timestampsMs: List<Long>, firstId: Int = 0): Map<Int, List<Array<FloatArray>>> =
        timestampsMs.withIndex()
            .mapNotNull { (index, timestamp) -> window.add(timestamp, frame(firstId + index))?.let { index to it } }
            .toMap()

    private fun timestampsAtFps(fps: Int, count: Int, startMs: Long = 1000L) =
        List(count) { startMs + (it * 1000.0 / fps).roundToLong() }

    @Test
    fun emitsFirstWindowWhenFullAndThenEveryStride() {
        val windows = feed(PjmSlidingWindow(), timestampsAtFps(30, 40))

        assertEquals(listOf(33, 38), windows.keys.toList())
        windows.forEach { (index, window) ->
            assertEquals(PjmSlidingWindow.WINDOW_LENGTH, window.size)
            assertEquals(index, id(window.last()))
        }
    }

    @Test
    fun slowInputIsUpsampledToTrainingFps() {
        val windows = feed(PjmSlidingWindow(), timestampsAtFps(10, 12))

        val window = windows.getValue(11)
        assertEquals(PjmSlidingWindow.WINDOW_LENGTH, window.size)
        assertEquals((1..11).toList(), window.map(::id).distinct())
        assertTrue(window.groupingBy(::id).eachCount().values.all { it <= 3 })
    }

    @Test
    fun ignoresNonIncreasingTimestamps() {
        val window = PjmSlidingWindow()
        window.add(1000L, frame(0))

        assertNull(window.add(1000L, frame(1)))
        assertNull(window.add(900L, frame(2)))
    }

    @Test
    fun longGapRestartsWindow() {
        val window = PjmSlidingWindow()
        val before = timestampsAtFps(30, 34)
        assertTrue(feed(window, before).isNotEmpty())

        val afterGap = timestampsAtFps(30, 34, startMs = before.last() + PjmSlidingWindow.MAX_GAP_MS + 1)
        val windows = feed(window, afterGap, firstId = 100)

        assertEquals(listOf(33), windows.keys.toList())
        assertTrue(windows.getValue(33).all { id(it) >= 100 })
    }
}

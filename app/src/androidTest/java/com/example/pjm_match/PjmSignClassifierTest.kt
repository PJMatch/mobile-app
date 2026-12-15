package com.example.pjm_match

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PjmSignClassifierTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun modelReturnsTopPredictionsForLiveWindow() {
        val labels = context.assets.open("pjm_islr_labels.json").bufferedReader().use { it.readText() }
            .let { JSONArray(it) }
            .let { array -> List(array.length()) { array.getString(it) } }
        val window = List(PjmSlidingWindow.WINDOW_LENGTH) { Array(PjmLandmarks.TOTAL_V) { FloatArray(3) } }

        PjmSignClassifier(context).use { classifier ->
            val predictions = classifier.topPredictions(window, LiveSignTranslator.CANDIDATES_PER_WINDOW)
            assertEquals(LiveSignTranslator.CANDIDATES_PER_WINDOW, predictions.size)
            assertTrue(predictions.all { it.gloss in labels && it.confidence in 0f..1f })
            assertTrue(predictions.zipWithNext().all { (a, b) -> a.confidence >= b.confidence })
        }
    }
}

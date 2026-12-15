package com.example.pjm_match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlossTrackerTest {

    private fun batch(vararg predictions: Pair<String, Float>) = predictions.map { SignPrediction(it.first, it.second) }

    @Test
    fun votesOnlyAfterCumulativeConfidenceReachesThreshold() {
        val tracker = GlossTracker()

        assertNull(tracker.vote(batch("JA" to 1.0f, "TY" to 0.0f)))
        assertNull(tracker.vote(batch("JA" to 0.8f, "TY" to 0.1f)))
        val vote = tracker.vote(batch("JA" to 0.8f, "TY" to 0.1f))
        assertEquals("JA", vote?.gloss)
        assertEquals(2.6f / 3, vote!!.confidence, 1e-5f)
    }

    @Test
    fun picksGlossWithHighestCumulativeScoreFromLatestWindow() {
        val tracker = GlossTracker()
        tracker.vote(batch("JA" to 1.0f, "TY" to 0.9f))
        tracker.vote(batch("JA" to 1.0f, "TY" to 0.9f))

        assertEquals("TY", tracker.vote(batch("TY" to 0.9f, "MY" to 0.1f))?.gloss)
    }

    @Test
    fun forgetsWindowsOlderThanHistory() {
        val tracker = GlossTracker(maxHistory = 2)
        tracker.vote(batch("JA" to 1.0f))
        tracker.vote(batch("JA" to 1.0f))

        assertNull(tracker.vote(batch("TY" to 1.0f, "JA" to 0.5f)))
    }

    @Test
    fun ignoresEmptyBatches() {
        val tracker = GlossTracker()
        tracker.vote(batch("JA" to 1.0f))

        assertNull(tracker.vote(emptyList()))
        assertEquals("JA", tracker.vote(batch("JA" to 1.0f))?.gloss)
    }

    @Test
    fun resetClearsHistory() {
        val tracker = GlossTracker()
        tracker.vote(batch("JA" to 1.0f))
        tracker.reset()

        assertNull(tracker.vote(batch("JA" to 1.0f)))
    }
}

class GlossConfirmationTest {

    private val ja = SignPrediction("JA", 0.9f)
    private val ty = SignPrediction("TY", 0.9f)
    private val blank = SignPrediction(PjmSignClassifier.BLANK_GLOSS, 0.9f)

    @Test
    fun emitsAfterTwoConsecutiveVotes() {
        val confirmation = GlossConfirmation()

        assertNull(confirmation.accept(ja))
        assertEquals(ja, confirmation.accept(ja))
    }

    @Test
    fun doesNotRepeatLastEmittedGloss() {
        val confirmation = GlossConfirmation()
        confirmation.accept(ja)
        confirmation.accept(ja)

        assertNull(confirmation.accept(ja))
        assertNull(confirmation.accept(ja))
    }

    @Test
    fun changingCandidateRestartsCount() {
        val confirmation = GlossConfirmation()

        assertNull(confirmation.accept(ja))
        assertNull(confirmation.accept(ty))
        assertNull(confirmation.accept(ja))
        assertEquals(ja, confirmation.accept(ja))
    }

    @Test
    fun blankBetweenSignsAllowsRepeatingSameGloss() {
        val confirmation = GlossConfirmation()
        confirmation.accept(ja)
        confirmation.accept(ja)
        confirmation.accept(blank)
        confirmation.accept(blank)

        assertNull(confirmation.accept(ja))
        assertEquals(ja, confirmation.accept(ja))
    }

    @Test
    fun missingVoteResetsState() {
        val confirmation = GlossConfirmation()
        confirmation.accept(ja)
        confirmation.accept(ja)

        assertNull(confirmation.accept(null))
        assertNull(confirmation.accept(ja))
        assertEquals(ja, confirmation.accept(ja))
    }
}

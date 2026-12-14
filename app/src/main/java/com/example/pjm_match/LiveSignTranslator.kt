package com.example.pjm_match

class LiveSignTranslator(private val classifier: PjmSignClassifier) {

    companion object {
        const val CANDIDATES_PER_WINDOW = 3
    }

    private val tracker = GlossTracker()
    private val confirmation = GlossConfirmation()

    fun process(window: List<Array<FloatArray>>): SignPrediction? {
        val candidates = classifier.topPredictions(window, CANDIDATES_PER_WINDOW)
        return confirmation.accept(tracker.vote(candidates))
    }

    fun reset() {
        tracker.reset()
        confirmation.reset()
    }
}

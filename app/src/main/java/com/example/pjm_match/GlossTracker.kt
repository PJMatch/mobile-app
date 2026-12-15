package com.example.pjm_match

class GlossTracker(
    private val maxHistory: Int = MAX_HISTORY,
    private val cumulativeThreshold: Float = CUMULATIVE_THRESHOLD,
) {

    companion object {
        const val MAX_HISTORY = 15
        const val CUMULATIVE_THRESHOLD = 1.9f
    }

    private val history = ArrayDeque<List<SignPrediction>>()

    fun vote(batch: List<SignPrediction>): SignPrediction? {
        if (batch.isEmpty()) return null
        history.addLast(batch)
        while (history.size > maxHistory) history.removeFirst()

        var winner: SignPrediction? = null
        var winnerScore = 0f
        for (candidate in batch) {
            val matches = history.mapNotNull { window -> window.firstOrNull { it.gloss == candidate.gloss } }
            val score = matches.sumOf { it.confidence.toDouble() }.toFloat()
            if (score >= cumulativeThreshold && score > winnerScore) {
                winnerScore = score
                winner = SignPrediction(candidate.gloss, score / matches.size)
            }
        }
        return winner
    }

    fun reset() {
        history.clear()
    }
}

class GlossConfirmation(private val requiredConfirmations: Int = REQUIRED_CONFIRMATIONS) {

    companion object {
        const val REQUIRED_CONFIRMATIONS = 2
    }

    private var lastEmitted: String? = null
    private var candidate: String? = null
    private var candidateCount = 0

    fun accept(vote: SignPrediction?): SignPrediction? {
        if (vote == null) {
            reset()
            return null
        }
        if (vote.gloss == lastEmitted) return null

        if (vote.gloss == candidate) {
            candidateCount++
        } else {
            candidate = vote.gloss
            candidateCount = 1
        }
        if (candidateCount < requiredConfirmations) return null

        lastEmitted = vote.gloss
        candidate = null
        candidateCount = 0
        return vote
    }

    fun reset() {
        lastEmitted = null
        candidate = null
        candidateCount = 0
    }
}

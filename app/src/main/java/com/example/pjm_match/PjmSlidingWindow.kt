package com.example.pjm_match

class PjmSlidingWindow(
    private val length: Int = WINDOW_LENGTH,
    private val stride: Int = STRIDE,
) {

    companion object {
        const val TRAINING_FPS = 30
        const val WINDOW_LENGTH = 30
        const val STRIDE = 5
        const val MAX_GAP_MS = 500L
    }

    private val frames = ArrayDeque<Array<FloatArray>>()
    private var lastTimestampMs = 0L
    private var lastFrame: Array<FloatArray>? = null
    private var startMs = 0L
    private var targetIndex = 0L
    private var framesSinceLastWindow = 0

    @Synchronized
    fun add(timestampMs: Long, modelFrame: Array<FloatArray>): List<Array<FloatArray>>? {
        val previousFrame = lastFrame
        if (previousFrame == null || timestampMs - lastTimestampMs > MAX_GAP_MS) {
            restart(timestampMs, modelFrame)
            return push(modelFrame)
        }
        if (timestampMs <= lastTimestampMs) return null

        var window: List<Array<FloatArray>>? = null
        while (targetMs(targetIndex) <= timestampMs) {
            val target = targetMs(targetIndex)
            val nearest = if (target - lastTimestampMs < timestampMs - target) previousFrame else modelFrame
            push(nearest)?.let { window = it }
            targetIndex++
        }
        lastTimestampMs = timestampMs
        lastFrame = modelFrame
        return window
    }

    private fun restart(timestampMs: Long, modelFrame: Array<FloatArray>) {
        frames.clear()
        framesSinceLastWindow = 0
        lastTimestampMs = timestampMs
        lastFrame = modelFrame
        startMs = timestampMs
        targetIndex = 1
    }

    private fun targetMs(index: Long): Double = startMs + index * 1000.0 / TRAINING_FPS

    private fun push(frame: Array<FloatArray>): List<Array<FloatArray>>? {
        frames.addLast(frame)
        if (frames.size > length) frames.removeFirst()
        if (frames.size < length) return null
        framesSinceLastWindow++
        if (framesSinceLastWindow < stride) return null
        framesSinceLastWindow = 0
        return frames.toList()
    }
}

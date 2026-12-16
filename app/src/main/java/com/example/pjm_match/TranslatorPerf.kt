package com.example.pjm_match

import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Pomiar wydajności tłumacza na żywo. Raz na sekundę wypisuje do logcat (tag PjmPerf)
 * ile klatek przechodzi przez każdy etap i ile to trwa:
 *
 *   adb logcat -s PjmPerf
 *
 * Wywołania są bezpieczne z dowolnego wątku. Działa tylko w buildzie debug.
 */
object TranslatorPerf {
    private const val TAG = "PjmPerf"
    private const val REPORT_EVERY_MS = 1000L

    private class Timing {
        val count = AtomicInteger()
        val totalMs = AtomicLong()
        val maxMs = AtomicLong()

        fun add(ms: Long) {
            count.incrementAndGet()
            totalMs.addAndGet(ms)
            maxMs.accumulateAndGet(ms, ::maxOf)
        }

        /** "śr/max ms" i zeruje licznik */
        fun takeSummary(): String {
            val n = count.getAndSet(0)
            val total = totalMs.getAndSet(0)
            val max = maxMs.getAndSet(0)
            return if (n == 0) "-" else "${total / n}/${max}ms"
        }
    }

    private val cameraFrames = AtomicInteger()
    private val conversion = Timing()          // toBitmap + obrót na wątku kamery
    private val pose = Timing()                // czas jednego modelu na jednej klatce
    private val hands = Timing()
    private val face = Timing()
    private val skeletonLatency = Timing()     // od wysłania klatki do MediaPipe do gotowego szkieletu
    private val overlayDraws = AtomicInteger()
    private val windows = AtomicInteger()      // okna 30 klatek gotowe do rozpoznania
    private val windowsSkipped = AtomicInteger() // pominięte, bo ONNX jeszcze liczył poprzednie
    private val inference = Timing()           // czas jednego rozpoznania (ONNX + głosowanie)

    private val lastReportMs = AtomicLong(SystemClock.uptimeMillis())

    fun cameraFrame() = event { cameraFrames.incrementAndGet() }
    fun conversion(ms: Long) = event { conversion.add(ms) }
    fun pose(ms: Long) = event { pose.add(ms) }
    fun hands(ms: Long) = event { hands.add(ms) }
    fun face(ms: Long) = event { face.add(ms) }
    fun skeleton(latencyMs: Long) = event { skeletonLatency.add(latencyMs) }
    fun overlayDraw() = event { overlayDraws.incrementAndGet() }
    fun window(skipped: Boolean) = event { (if (skipped) windowsSkipped else windows).incrementAndGet() }
    fun inference(ms: Long) = event { inference.add(ms) }

    private inline fun event(record: () -> Unit) {
        if (!BuildConfig.DEBUG) return
        record()
        maybeReport()
    }

    private fun maybeReport() {
        val now = SystemClock.uptimeMillis()
        val last = lastReportMs.get()
        val elapsed = now - last
        if (elapsed < REPORT_EVERY_MS || !lastReportMs.compareAndSet(last, now)) return

        fun perSecond(counter: AtomicInteger) = "%.0f".format(counter.getAndSet(0) * 1000.0 / elapsed)
        val skeletons = skeletonLatency.count.get()
        Log.d(TAG, "kamera ${perSecond(cameraFrames)}/s (konwersja ${conversion.takeSummary()})" +
            " | pose ${pose.takeSummary()}, dłonie ${hands.takeSummary()}, twarz ${face.takeSummary()}" +
            " | szkielety ${"%.0f".format(skeletons * 1000.0 / elapsed)}/s (opóźnienie ${skeletonLatency.takeSummary()})" +
            " | rysowanie ${perSecond(overlayDraws)}/s" +
            " | okna ${perSecond(windows)}/s, pominięte ${perSecond(windowsSkipped)}/s, rozpoznanie ${inference.takeSummary()}")
    }
}

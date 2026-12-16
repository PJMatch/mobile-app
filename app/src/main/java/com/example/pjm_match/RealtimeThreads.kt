package com.example.pjm_match

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import android.util.Log
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private const val TAG = "PjmPerf"

/**
 * Wątki przetwarzania obrazu na żywo (kamera, modele MediaPipe). Domyślnie Android traktuje
 * zwykłe wątki jak pracę w tle i chętnie przenosi je na wolne, energooszczędne rdzenie.
 */
object RealtimeThreads {
    /** Jednowątkowy executor z podwyższonym priorytetem (jak wątki rysujące UI). */
    fun singleThreadExecutor(name: String): ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread({
            raisePriority(name)
            task.run()
        }, name)
    }

    private fun raisePriority(name: String) {
        for (priority in intArrayOf(Process.THREAD_PRIORITY_URGENT_DISPLAY, Process.THREAD_PRIORITY_DISPLAY)) {
            try {
                Process.setThreadPriority(priority)
                Log.i(TAG, "wątek $name: priorytet $priority")
                return
            } catch (e: SecurityException) {
                // ten priorytet jest niedostępny dla aplikacji, próbujemy niższego
            }
        }
        Log.w(TAG, "wątek $name: nie udało się podnieść priorytetu")
    }
}

/**
 * Podpowiedź dla systemu (PerformanceHintManager, Android 12+): podane wątki mają robić klatkę
 * w [targetMs]. Po każdej klatce raportujemy, ile trwała, a system dobiera taktowanie i rdzenie.
 * Na starszych Androidach nic nie robi.
 */
class FramePerformanceHint(private val context: Context, private val targetMs: Long) : AutoCloseable {
    private var session: Any? = null  // PerformanceHintManager.Session; Any, żeby klasa ładowała się na Androidzie < 12

    /** Wołać raz, gdy znane są wszystkie wątki pracujące nad klatką. */
    fun start(threadIds: IntArray) {
        if (session != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val manager = context.getSystemService(PerformanceHintManager::class.java)
        session = manager?.createHintSession(threadIds, targetMs * 1_000_000)
        Log.i(TAG, if (session != null) "PerformanceHint: sesja dla ${threadIds.size} wątków, cel ${targetMs} ms"
                   else "PerformanceHint: niedostępny na tym telefonie")
    }

    fun reportFrame(durationMs: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || durationMs <= 0) return
        (session as? PerformanceHintManager.Session)?.reportActualWorkDuration(durationMs * 1_000_000)
    }

    override fun close() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        (session as? PerformanceHintManager.Session)?.close()
        session = null
    }
}

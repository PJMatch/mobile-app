package com.example.pjm_match

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

class PjmSkeleton(
    val timestampMs: Long,
    val pose: List<NormalizedLandmark>,
    val face: List<NormalizedLandmark>,
    val leftHand: List<NormalizedLandmark>,
    val rightHand: List<NormalizedLandmark>,
) {
    fun toModelFrame(): Array<FloatArray> = PjmLandmarks.buildFrame(pose, face, leftHand, rightHand)
}

/**
 * Wyciąga szkielet (pose, twarz, dłonie) z klatek kamery.
 *
 * Tak jak przy ekstrakcji datasetu (PJM-to-text/data_extraction_scripts/pjm_extraction.py):
 * tryb VIDEO, trzy modele liczone równolegle na puli 3 wątków dla tej samej klatki,
 * a wynik dopiero po komplecie wszystkich trzech. Każda przetworzona klatka daje pełny szkielet.
 *
 * Każdy model liczy na GPU albo CPU według BuildConfig.MEDIAPIPE_DELEGATES (domyślnie GPU).
 * Jeśli telefon nie obsługuje GPU, dany model wraca na CPU.
 *
 * [detect] blokuje wątek, który ją wywołał (wątek analizy kamery). CameraX z
 * STRATEGY_KEEP_ONLY_LATEST w tym czasie odrzuca stare klatki, więc nic się nie kolejkuje.
 */
class PjmLandmarkExtractor(context: Context) : AutoCloseable {

    // Każdy model ma własny, stały wątek: liczą się równolegle, a model na GPU
    // jest zawsze wywoływany z tego samego wątku (kontekst OpenGL)
    private val poseExecutor = RealtimeThreads.singleThreadExecutor("mediapipe-pose")
    private val handExecutor = RealtimeThreads.singleThreadExecutor("mediapipe-hands")
    private val faceExecutor = RealtimeThreads.singleThreadExecutor("mediapipe-face")
    private var lastTimestampMs = 0L

    private val poseLandmarker = onThread(poseExecutor) {
        withDelegate("pose") { delegate ->
            PoseLandmarker.createFromOptions(
                context,
                PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(modelAsset("pose_landmarker_lite.task", delegate))
                    .setRunningMode(RunningMode.VIDEO)
                    .build()
            )
        }
    }

    private val handLandmarker = onThread(handExecutor) {
        withDelegate("hands") { delegate ->
            HandLandmarker.createFromOptions(
                context,
                HandLandmarker.HandLandmarkerOptions.builder()
                    .setBaseOptions(modelAsset("hand_landmarker.task", delegate))
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumHands(2)
                    .build()
            )
        }
    }

    private val faceLandmarker = onThread(faceExecutor) {
        withDelegate("face") { delegate ->
            FaceLandmarker.createFromOptions(
                context,
                FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(modelAsset("face_landmarker.task", delegate))
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumFaces(1)
                    .build()
            )
        }
    }

    /** Identyfikatory wątków modeli (dla PerformanceHintManager). */
    val threadIds: IntArray = listOf(poseExecutor, handExecutor, faceExecutor)
        .map { executor -> onThread(executor) { android.os.Process.myTid() } }
        .toIntArray()

    /** Szkielet dla klatki albo null, gdy MediaPipe zgłosi błąd. */
    fun detect(uprightUnmirroredFrame: Bitmap, timestampMs: Long): PjmSkeleton? {
        // Tryb VIDEO wymaga rosnących znaczników czasu
        val monotonicTimestampMs = maxOf(timestampMs, lastTimestampMs + 1)
        lastTimestampMs = monotonicTimestampMs
        val image = BitmapImageBuilder(uprightUnmirroredFrame).build()

        val pose = poseExecutor.submit<PoseLandmarkerResult> {
            timed(TranslatorPerf::pose) { poseLandmarker.detectForVideo(image, monotonicTimestampMs) }
        }
        val hands = handExecutor.submit<HandLandmarkerResult> {
            timed(TranslatorPerf::hands) { handLandmarker.detectForVideo(image, monotonicTimestampMs) }
        }
        val face = faceExecutor.submit<FaceLandmarkerResult> {
            timed(TranslatorPerf::face) { faceLandmarker.detectForVideo(image, monotonicTimestampMs) }
        }

        return try {
            val poseResult = pose.get()
            val handResult = hands.get()
            val faceResult = face.get()

            var left: List<NormalizedLandmark> = emptyList()
            var right: List<NormalizedLandmark> = emptyList()
            handResult.landmarks().forEachIndexed { index, hand ->
                when (handResult.handedness().getOrNull(index)?.firstOrNull()?.categoryName()) {
                    "Left" -> left = hand
                    "Right" -> right = hand
                }
            }

            TranslatorPerf.skeleton(SystemClock.uptimeMillis() - timestampMs)
            PjmSkeleton(
                monotonicTimestampMs,
                poseResult.landmarks().firstOrNull().orEmpty(),
                faceResult.faceLandmarks().firstOrNull().orEmpty(),
                left,
                right,
            )
        } catch (e: ExecutionException) {
            e.cause?.printStackTrace()
            null
        }
    }

    override fun close() {
        // Każdy model zamykany na swoim wątku, po dokończeniu bieżącej klatki
        poseExecutor.execute { poseLandmarker.close() }
        handExecutor.execute { handLandmarker.close() }
        faceExecutor.execute { faceLandmarker.close() }
        for (executor in listOf(poseExecutor, handExecutor, faceExecutor)) {
            executor.shutdown()
            executor.awaitTermination(1, TimeUnit.SECONDS)
        }
    }

    private inline fun <T> timed(record: (Long) -> Unit, block: () -> T): T {
        val started = SystemClock.uptimeMillis()
        return block().also { record(SystemClock.uptimeMillis() - started) }
    }

    private fun <T> onThread(executor: ExecutorService, create: () -> T): T =
        try {
            executor.submit<T> { create() }.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }

    private fun <T> withDelegate(name: String, create: (Delegate) -> T): T {
        if (!configuredForGpu(name)) {
            return create(Delegate.CPU).also { Log.i(TAG, "MediaPipe $name: CPU") }
        }
        return try {
            create(Delegate.GPU).also { Log.i(TAG, "MediaPipe $name: GPU") }
        } catch (e: Exception) {
            Log.w(TAG, "MediaPipe $name: GPU niedostępne, używam CPU", e)
            create(Delegate.CPU)
        }
    }

    /** "pose:cpu,hands:gpu,face:cpu" -> czy dany model ma liczyć na GPU (brak wpisu = GPU) */
    private fun configuredForGpu(name: String): Boolean =
        BuildConfig.MEDIAPIPE_DELEGATES.split(',')
            .map { it.trim().split(':') }
            .firstOrNull { it.size == 2 && it[0] == name }
            ?.get(1)?.lowercase() != "cpu"

    private fun modelAsset(path: String, delegate: Delegate) =
        BaseOptions.builder().setModelAssetPath(path).setDelegate(delegate).build()

    private companion object {
        const val TAG = "PjmPerf"
    }
}

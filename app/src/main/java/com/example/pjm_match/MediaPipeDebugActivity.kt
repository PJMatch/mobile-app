package com.example.pjm_match

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.CountDownTimer
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class Point3D(val x: Float, val y: Float, val z: Float)

data class FrameSkeleton(
    val timestampMs: Long,
    val poseLandmarks: List<Point3D>,     // 6 pkt górnej partii: barki(11,12), łokcie(13,14), nadgarstki(15,16)
    val leftHand: List<Point3D>? = null,  // 21 pkt dłoni przypisanej do lewego nadgarstka (pose[15])
    val rightHand: List<Point3D>? = null  // 21 pkt dłoni przypisanej do prawego nadgarstka (pose[16])
) {
    val handLandmarks: List<List<Point3D>>
        get() = listOfNotNull(leftHand, rightHand)
}

private data class HandActivityStats(
    val presenceRatio: Float,
    val motionSpan: Float,
    val highestY: Float, // Mniejsze Y = wyżej (0.0 = linia barków, ~1.3 = pas)
    val medianY: Float
) {
    val activityScore: Float
        get() = if (presenceRatio < 0.20f) 0f else motionSpan + max(0f, 1.15f - highestY) * 0.6f
}

private data class ReferenceHandUsage(
    val isTwoHanded: Boolean,
    val useLeft: Boolean,
    val useRight: Boolean
)

private data class DtwAlignmentResult(
    val distance: Float,
    val sampleStartIdx: Int,
    val sampleEndIdx: Int,
    val refStartIdx: Int,
    val refEndIdx: Int
)

class MediaPipeDebugActivity : AppCompatActivity() {

    private var activeSignName: String = "Dzień dobry"
    private lateinit var previewView: PreviewView
    private lateinit var skeletonOverlayView: SkeletonOverlayView
    private lateinit var fpsTextView: TextView
    private lateinit var poseStatsTextView: TextView
    private lateinit var handStatsTextView: TextView
    private lateinit var recordingStatsTextView: TextView
    private lateinit var statusTextView: TextView
    private lateinit var recordButton: Button
    private lateinit var permissionOverlayLayout: LinearLayout

    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
    private var imageAnalysis: ImageAnalysis? = null
    private val cameraExecutor = Executors.newSingleThreadExecutor()

    private val landmarkerLock = Any()
    private var poseLandmarker: PoseLandmarker? = null
    private var handLandmarker: HandLandmarker? = null
    private var lastFrameTime = 0L

    private var frameCount = 0
    private var lastFpsTimestamp = SystemClock.uptimeMillis()
    private var currentFps = 0

    private var isRecording = false
    private var isCountingDown = false
    private var countdownTimer: CountDownTimer? = null
    private var autoStopTimer: CountDownTimer? = null
    private lateinit var countdownOverlayTextView: TextView
    private val recordedFrames = mutableListOf<FrameSkeleton>()
    private var referenceSequence: List<FrameSkeleton>? = null

    companion object {
        private const val CAMERA_PERMISSION_REQUEST_CODE = 2002
        private const val START_SKIP_RATIO = 0.18f
        private const val END_SKIP_RATIO = 0.32f
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()

        activeSignName = intent.getStringExtra(SignActivity.EXTRA_SIGN) ?: "Dzień dobry"

        val mainLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        previewView = PreviewView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        mainLayout.addView(previewView)

        skeletonOverlayView = SkeletonOverlayView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        mainLayout.addView(skeletonOverlayView)

        val topBarLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 48, 32, 24)
            val topBarBg = GradientDrawable().apply {
                setColor(Color.parseColor("#CC12121E"))
            }
            background = topBarBg
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        }

        val backButton = Button(this).apply {
            text = "Powrót"
            textSize = 13f
            setTextColor(Color.WHITE)
            val btnBg = GradientDrawable().apply {
                setColor(Color.parseColor("#302B4D"))
                cornerRadius = 20f
            }
            background = btnBg
            setPadding(24, 12, 24, 12)
            setOnClickListener {
                finish()
            }
        }

        val headerTitle = TextView(this).apply {
            text = activeSignName
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val switchCamButton = Button(this).apply {
            text = "Obróć"
            textSize = 16f
            setTextColor(Color.WHITE)
            val btnBg = GradientDrawable().apply {
                setColor(Color.parseColor("#302B4D"))
                cornerRadius = 20f
            }
            background = btnBg
            setPadding(24, 12, 24, 12)
            setOnClickListener {
                toggleCamera()
            }
        }

        topBarLayout.addView(backButton)
        topBarLayout.addView(headerTitle)
        topBarLayout.addView(switchCamButton)
        mainLayout.addView(topBarLayout)

        val controlsLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(24, 16, 24, 16)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                setMargins(32, 0, 32, 280)
            }
        }

        recordButton = Button(this).apply {
            text = "Rozpocznij zbieranie punktów"
            textSize = 14f
            setTextColor(Color.WHITE)
            updateRecordButtonBg(false, this)
            setPadding(32, 22, 32, 22)
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener {
                toggleRecording()
            }
        }

        controlsLayout.addView(recordButton)
        mainLayout.addView(controlsLayout)

        val hudLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(28, 20, 28, 20)
            val hudBg = GradientDrawable().apply {
                setColor(Color.parseColor("#DD1A192B"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#5848BD"))
            }
            background = hudBg
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply {
                setMargins(32, 32, 32, 40)
            }
        }

        fpsTextView = TextView(this).apply {
            text = "FPS: -- | Tryb: VIDEO"
            textSize = 12f
            setTextColor(Color.parseColor("#FFB64D"))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        poseStatsTextView = TextView(this).apply {
            text = "Pose Landmarks: Brak detekcji"
            textSize = 12f
            setTextColor(Color.parseColor("#00E5FF"))
            setPadding(0, 2, 0, 0)
        }

        handStatsTextView = TextView(this).apply {
            text = "Hand Landmarks: Brak detekcji"
            textSize = 12f
            setTextColor(Color.parseColor("#FF4081"))
            setPadding(0, 2, 0, 0)
        }

        recordingStatsTextView = TextView(this).apply {
            text = "Zbieranie punktów: Oczekiwanie na Start"
            textSize = 12f
            setTextColor(Color.parseColor("#B8ACFF"))
            setPadding(0, 2, 0, 0)
        }

        statusTextView = TextView(this).apply {
            text = "Status: Inicjalizacja MediaPipe..."
            textSize = 11f
            setTextColor(Color.parseColor("#AAA8C2"))
            setPadding(0, 2, 0, 0)
        }

        hudLayout.addView(fpsTextView)
        hudLayout.addView(poseStatsTextView)
        hudLayout.addView(handStatsTextView)
        hudLayout.addView(recordingStatsTextView)
        hudLayout.addView(statusTextView)

        mainLayout.addView(hudLayout)

        permissionOverlayLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F512121E"))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )

            val msgText = TextView(this@MediaPipeDebugActivity).apply {
                text = "Wymagany jest dostęp do kamery do testów MediaPipe."
                textSize = 15f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(32, 32, 32, 32)
            }

            val grantBtn = Button(this@MediaPipeDebugActivity).apply {
                text = "Przyznaj dostęp do kamery"
                setTextColor(Color.WHITE)
                val bg = GradientDrawable().apply {
                    setColor(Color.parseColor("#5848BD"))
                    cornerRadius = 24f
                }
                background = bg
                setPadding(32, 16, 32, 16)
                setOnClickListener {
                    requestCameraPermission()
                }
            }

            addView(msgText)
            addView(grantBtn)
        }
        mainLayout.addView(permissionOverlayLayout)

        countdownOverlayTextView = TextView(this).apply {
            text = ""
            textSize = 96f
            setTextColor(Color.parseColor("#FFC107"))
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }
        mainLayout.addView(countdownOverlayTextView)

        setContentView(mainLayout)

        loadReferencePatternFromAssets()
        setupMediaPipe()
        checkAndStartCamera()
    }

    private fun loadReferencePatternFromAssets() {
        val candidateFiles = getReferenceFileCandidates(activeSignName)
        var loadedFrames: List<FrameSkeleton>? = null
        var matchedFile = ""

        for (fileName in candidateFiles) {
            try {
                val jsonString = assets.open(fileName).bufferedReader().use { it.readText() }
                val jsonObject = JSONObject(jsonString)
                val framesArray = jsonObject.optJSONArray("frames") ?: JSONArray()
                // Domyślnie 1.0f dla nagrań referencyjnych w proporcjach 1:1
                val refAspectRatio = jsonObject.optDouble("aspectRatio", 1.0).toFloat()

                val frames = parseSkeletonFrames(framesArray, refAspectRatio)
                if (frames.isNotEmpty()) {
                    loadedFrames = frames
                    matchedFile = fileName
                    break
                }
            } catch (_: Exception) {
                // Próba kolejnego kandydata
            }
        }

        if (loadedFrames != null) {
            referenceSequence = loadedFrames
            recordingStatsTextView.text = "Wczytano wzorzec: $activeSignName ($matchedFile, ${loadedFrames.size} klatek)"
        } else {
            referenceSequence = null
            recordingStatsTextView.text = "Brak pliku wzorca dla: $activeSignName"
        }
    }

    private fun getReferenceFileCandidates(signName: String): List<String> {
        val candidates = mutableListOf<String>()

        val raw = signName.trim()
        val uppercase = raw.uppercase(Locale.ROOT)
        val normalized = uppercase
            .replace('Ą', 'A')
            .replace('Ć', 'C')
            .replace('Ę', 'E')
            .replace('Ł', 'L')
            .replace('Ń', 'N')
            .replace('Ó', 'O')
            .replace('Ś', 'S')
            .replace('Ź', 'Z')
            .replace('Ż', 'Z')

        when (normalized) {
            "NIE-CHCIEĆ", "NIE-CHCIEC", "NIE CHCIEC", "NIE CHCE", "NIE-CHCE" -> candidates.add("NIE-CHCE_reference.json")
            "PIENIĄDZ", "PIENIADZ", "PIENIĄDZE", "PIENIADZE" -> candidates.add("PIENIADZE_reference.json")
            "DLA CIEBIE", "DLA-CIEBIE" -> candidates.add("DLA-CIEBIE_reference.json")
            "UCZYĆ-SIĘ", "UCZYC-SIE", "UCZYĆ SIĘ", "UCZYC SIE" -> candidates.add("UCZYC-SIE_reference.json")
            "GORĄCA", "GORACA", "GORĄCO", "GOROCO" -> candidates.add("GORACA_reference.json")
        }

        candidates.add("${normalized}_reference.json")
        candidates.add("${normalized.replace(" ", "-")}_reference.json")
        candidates.add("${normalized.replace("-", "")}_reference.json")
        candidates.add("${normalized.replace(" ", "")}_reference.json")
        candidates.add("gesture_reference.json")

        return candidates.distinct()
    }

    private fun parseSkeletonFrames(
        framesArray: JSONArray,
        referenceAspectRatio: Float = 1.0f
    ): List<FrameSkeleton> {
        val loadedFrames = mutableListOf<FrameSkeleton>()
        for (i in 0 until framesArray.length()) {
            val frameObj = framesArray.getJSONObject(i)
            val ts = frameObj.optLong("timestampMs", 0L)

            val posePoints = mutableListOf<Point3D>()
            val poseArray = frameObj.optJSONArray("poseLandmarks")
            if (poseArray != null) {
                for (j in 0 until poseArray.length()) {
                    val ptObj = poseArray.getJSONObject(j)
                    posePoints.add(
                        Point3D(
                            ptObj.getDouble("x").toFloat(),
                            ptObj.getDouble("y").toFloat(),
                            ptObj.getDouble("z").toFloat()
                        )
                    )
                }
            }

            val handsList = mutableListOf<List<Point3D>>()
            val handsArray = frameObj.optJSONArray("handLandmarks")
            if (handsArray != null) {
                for (h in 0 until handsArray.length()) {
                    val handPoints = mutableListOf<Point3D>()
                    val handArray = handsArray.getJSONArray(h)
                    for (j in 0 until handArray.length()) {
                        val ptObj = handArray.getJSONObject(j)
                        handPoints.add(
                            Point3D(
                                ptObj.getDouble("x").toFloat(),
                                ptObj.getDouble("y").toFloat(),
                                ptObj.getDouble("z").toFloat()
                            )
                        )
                    }
                    handsList.add(handPoints)
                }
            }

            val skeleton = buildNormalizedSkeleton(ts, posePoints, handsList, referenceAspectRatio)
            if (skeleton != null) {
                loadedFrames.add(skeleton)
            }
        }
        return loadedFrames
    }

    private fun buildNormalizedSkeleton(
        timestampMs: Long,
        pose: List<Point3D>,
        hands: List<List<Point3D>>,
        aspectRatio: Float
    ): FrameSkeleton? {
        if (pose.size < 17) return null

        val leftShoulder = pose[11]
        val rightShoulder = pose[12]

        val originX = (leftShoulder.x + rightShoulder.x) / 2f
        val originY = (leftShoulder.y + rightShoulder.y) / 2f
        val originZ = (leftShoulder.z + rightShoulder.z) / 2f

        val dx = leftShoulder.x - rightShoulder.x
        val dy = (leftShoulder.y - rightShoulder.y) * aspectRatio
        val shoulderWidth = sqrt(dx * dx + dy * dy)
        if (shoulderWidth < 0.02f) return null

        val scale = 1.0f / shoulderWidth

        val normalizedPose = pose.subList(11, 17).map {
            Point3D(
                x = (it.x - originX) * scale,
                y = (it.y - originY) * aspectRatio * scale,
                z = (it.z - originZ) * scale
            )
        }

        val normalizedHands = hands.filter { it.size >= 21 }.map { hand ->
            val wristZ = hand[0].z
            hand.map {
                Point3D(
                    x = (it.x - originX) * scale,
                    y = (it.y - originY) * aspectRatio * scale,
                    z = (it.z - wristZ) * scale
                )
            }
        }

        val leftWrist = normalizedPose[4]
        val rightWrist = normalizedPose[5]
        val (leftHand, rightHand) = assignHandsToSlots(normalizedHands, leftWrist, rightWrist)

        return FrameSkeleton(timestampMs, normalizedPose, leftHand, rightHand)
    }

    private fun assignHandsToSlots(
        hands: List<List<Point3D>>,
        leftWrist: Point3D,
        rightWrist: Point3D
    ): Pair<List<Point3D>?, List<Point3D>?> {
        fun dist2D(a: Point3D, b: Point3D): Float {
            val dx = a.x - b.x
            val dy = a.y - b.y
            return sqrt(dx * dx + dy * dy)
        }

        return when (hands.size) {
            0 -> Pair(null, null)
            1 -> {
                val h = hands[0]
                if (dist2D(h[0], leftWrist) <= dist2D(h[0], rightWrist)) {
                    Pair(h, null)
                } else {
                    Pair(null, h)
                }
            }
            else -> {
                val h0 = hands[0]
                val h1 = hands[1]
                val costDirect = dist2D(h0[0], leftWrist) + dist2D(h1[0], rightWrist)
                val costSwapped = dist2D(h0[0], rightWrist) + dist2D(h1[0], leftWrist)
                if (costDirect <= costSwapped) Pair(h0, h1) else Pair(h1, h0)
            }
        }
    }

    private fun percentile(sortedValues: List<Float>, p: Float): Float {
        if (sortedValues.isEmpty()) return 0f
        val idx = ((sortedValues.size - 1) * p).toInt().coerceIn(0, sortedValues.lastIndex)
        return sortedValues[idx]
    }

    private fun analyzeHandActivity(frames: List<FrameSkeleton>, isLeft: Boolean): HandActivityStats {
        if (frames.isEmpty()) return HandActivityStats(0f, 0f, 2f, 2f)

        val centers = frames.mapNotNull { frame ->
            val hand = if (isLeft) frame.leftHand else frame.rightHand
            hand?.let { calculateHandCenter2D(it) }
        }
        val presenceRatio = centers.size.toFloat() / frames.size
        if (centers.size < 2) {
            val y = centers.firstOrNull()?.y ?: 2f
            return HandActivityStats(presenceRatio, 0f, y, y)
        }

        val sortedX = centers.map { it.x }.sorted()
        val sortedY = centers.map { it.y }.sorted()

        val spanX = percentile(sortedX, 0.90f) - percentile(sortedX, 0.10f)
        val spanY = percentile(sortedY, 0.90f) - percentile(sortedY, 0.10f)
        val motionSpan = sqrt(spanX * spanX + spanY * spanY)
        val highestY = percentile(sortedY, 0.10f)
        val medianY = percentile(sortedY, 0.50f)

        return HandActivityStats(presenceRatio, motionSpan, highestY, medianY)
    }

    private fun determineReferenceHandUsage(reference: List<FrameSkeleton>): ReferenceHandUsage {
        val leftStats = analyzeHandActivity(reference, isLeft = true)
        val rightStats = analyzeHandActivity(reference, isLeft = false)

        if (isOneHandedSign(activeSignName)) {
            val useLeft = leftStats.activityScore > rightStats.activityScore
            return ReferenceHandUsage(isTwoHanded = false, useLeft = useLeft, useRight = !useLeft)
        }

        val leftActive = leftStats.presenceRatio >= 0.25f &&
                (leftStats.motionSpan >= 0.20f || leftStats.highestY <= 0.90f)
        val rightActive = rightStats.presenceRatio >= 0.25f &&
                (rightStats.motionSpan >= 0.20f || rightStats.highestY <= 0.90f)

        return if (leftActive && rightActive) {
            ReferenceHandUsage(isTwoHanded = true, useLeft = true, useRight = true)
        } else {
            val useLeft = leftStats.activityScore > rightStats.activityScore
            ReferenceHandUsage(isTwoHanded = false, useLeft = useLeft, useRight = !useLeft)
        }
    }

    private fun updateRecordButtonBg(
        recording: Boolean,
        targetButton: Button? = if (::recordButton.isInitialized) recordButton else null
    ) {
        val button = targetButton ?: recordButton
        val btnBg = GradientDrawable().apply {
            setColor(Color.parseColor(if (recording) "#D32F2F" else "#5848BD"))
            cornerRadius = 24f
        }
        button.background = btnBg
        button.text = if (recording) "Zatrzymaj zbieranie" else "Nagraj punkty"
    }

    private fun toggleRecording() {
        if (isCountingDown) {
            cancelCountdown()
            return
        }

        if (!isRecording) {
            startCountdown()
        } else {
            stopRecordingAndEvaluate()
        }
    }

    private fun startCountdown() {
        isCountingDown = true
        countdownOverlayTextView.visibility = View.VISIBLE
        countdownOverlayTextView.text = "5"

        val btnBg = GradientDrawable().apply {
            setColor(Color.parseColor("#E65100"))
            cornerRadius = 24f
        }
        recordButton.background = btnBg
        recordButton.text = "Anuluj odliczanie"

        recordingStatsTextView.text = "Przygotuj się! Start za 5 sek."

        countdownTimer?.cancel()
        countdownTimer = object : CountDownTimer(5000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsLeft = (millisUntilFinished / 1000 + 1).toInt()
                countdownOverlayTextView.text = "$secondsLeft"
                recordingStatsTextView.text = "Przygotuj się! Start za $secondsLeft sek."
            }

            override fun onFinish() {
                isCountingDown = false
                countdownOverlayTextView.visibility = View.GONE
                startActualRecording()
            }
        }.start()
    }

    private fun cancelCountdown() {
        countdownTimer?.cancel()
        isCountingDown = false
        countdownOverlayTextView.visibility = View.GONE
        updateRecordButtonBg(false)
        recordingStatsTextView.text = "Odliczanie anulowane"
        toast("Anulowano odliczanie")
    }

    private fun startActualRecording() {
        isRecording = true
        recordedFrames.clear()
        updateRecordButtonBg(true)

        val ref = referenceSequence
        if (ref != null && ref.size > 1) {
            val refDurationMs = max(1000L, ref.last().timestampMs - ref.first().timestampMs)
            val autoStopMs = refDurationMs + 1200L

            val autoStopSec = (autoStopMs / 1000f)
            recordingStatsTextView.text = "NAGRYWANIE... (Auto-Stop za ${String.format(Locale.US, "%.1f", autoStopSec)}s)"
            toast("NAGRYWANIE! Auto-Stop za ${String.format(Locale.US, "%.1f", autoStopSec)}s")

            autoStopTimer?.cancel()
            autoStopTimer = object : CountDownTimer(autoStopMs, 500) {
                override fun onTick(millisUntilFinished: Long) {
                    if (isRecording) {
                        val secLeft = String.format(Locale.US, "%.1f", millisUntilFinished / 1000f)
                        recordingStatsTextView.text = "ZBIERANIE: ${recordedFrames.size} klatek (Auto-Stop za ${secLeft}s)"
                    }
                }

                override fun onFinish() {
                    if (isRecording) {
                        stopRecordingAndEvaluate()
                    }
                }
            }.start()
        } else {
            recordingStatsTextView.text = "ZBIERANIE PUNKTÓW... (0 klatek)"
            toast("NAGRYWANIE ROZPOCZĘTE! Wykonaj gest.")
        }
    }

    private fun stopRecordingAndEvaluate() {
        autoStopTimer?.cancel()
        isRecording = false
        updateRecordButtonBg(false)

        val snapshot = recordedFrames.toList()
        val trimmedFrames = trimTrailingGarbageFrames(snapshot)
        val frameCountRecorded = trimmedFrames.size

        if (frameCountRecorded > 0) {
            if (referenceSequence == null) {
                recordingStatsTextView.text = "Brak wzorca dla: $activeSignName"
                toast("Brak pliku wzorca dla gestu $activeSignName", long = true)
            } else {
                recordingStatsTextView.text = "Zbieranie zakończone: Nagrano $frameCountRecorded klatek ($activeSignName)"
                evaluateComparison(trimmedFrames, referenceSequence!!)
            }
        } else {
            recordingStatsTextView.text = "Zbieranie anulowane: Brak zebranych punktów"
            toast("Nie wykryto punktów podczas zbierania")
        }
    }

    private fun trimTrailingGarbageFrames(rawFrames: List<FrameSkeleton>): List<FrameSkeleton> {
        if (rawFrames.size <= 5) return rawFrames

        val trimmed = rawFrames.toMutableList()
        while (trimmed.size > 5 && trimmed.last().handLandmarks.isEmpty()) {
            trimmed.removeAt(trimmed.size - 1)
        }
        while (trimmed.size > 5 && trimmed.first().handLandmarks.isEmpty()) {
            trimmed.removeAt(0)
        }

        return if (trimmed.isNotEmpty()) trimmed else rawFrames
    }

    private fun evaluateComparison(sample: List<FrameSkeleton>, reference: List<FrameSkeleton>) {
        if (sample.isEmpty() || reference.isEmpty()) return

        val activeSample = extractActiveMotionFrames(sample)
        val activeReference = extractActiveMotionFrames(reference)

        val refHands = determineReferenceHandUsage(activeReference)
        val sampleLeftStats = analyzeHandActivity(activeSample, isLeft = true)
        val sampleRightStats = analyzeHandActivity(activeSample, isLeft = false)

        // Kara za drugą rękę w znaku 1-ręcznym TYLKO gdy realnie miga (nie samo kołysanie tułowiem)
        val extraHandActive = !refHands.isTwoHanded && run {
            val otherStats = if (refHands.useRight) sampleLeftStats else sampleRightStats
            val domStats = if (refHands.useRight) sampleRightStats else sampleLeftStats
            val movesBeyondBodySway = otherStats.motionSpan >= maxOf(0.28f, domStats.motionSpan * 0.42f)
            val raisedInSigningSpace = otherStats.highestY <= 0.88f
            otherStats.presenceRatio >= 0.30f && (
                    (movesBeyondBodySway && raisedInSigningSpace) ||
                            otherStats.motionSpan >= 0.45f
                    )
        }

        // Kara za brak drugiej ręki w znaku 2-ręcznym
        val missingSecondHand = refHands.isTwoHanded && run {
            val leftActive = sampleLeftStats.presenceRatio >= 0.20f &&
                    (sampleLeftStats.motionSpan >= 0.16f || sampleLeftStats.highestY <= 1.05f)
            val rightActive = sampleRightStats.presenceRatio >= 0.20f &&
                    (sampleRightStats.motionSpan >= 0.16f || sampleRightStats.highestY <= 1.05f)
            !(leftActive && rightActive)
        }

        // Open-Begin-End DTW: automatycznie odcina rozbieżną fazę przygotowania i powrotu rąk
        val dtwResult = calculateDtwAlignment(
            activeSample,
            activeReference,
            evalLeft = refHands.useLeft,
            evalRight = refHands.useRight
        )

        val alignedSample = activeSample.subList(dtwResult.sampleStartIdx, dtwResult.sampleEndIdx + 1)
        val alignedReference = activeReference.subList(dtwResult.refStartIdx, dtwResult.refEndIdx + 1)

        val handednessPenalty = when {
            extraHandActive -> 0.42f
            missingSecondHand -> 0.48f
            else -> 0f
        }

        val finalDtw = dtwResult.distance + handednessPenalty

        if (finalDtw > 1.25f) {
            val handednessNote = when {
                extraHandActive -> "\nTen znak wykonuje się jedną ręką, a aktywnie użyto obu dłoni."
                missingSecondHand -> "\nTen znak wymaga użycia obu rąk."
                else -> ""
            }
            val rejectMessage = "Ten gest jest całkowicie niezgodny ze wzorcem.$handednessNote\n\n" +
                    "Zbyt duża różnica w ułożeniu dłoni lub trajektorii.\n" +
                    "(Odległość DTW: ${String.format(Locale.US, "%.3f", finalDtw)} > 1.25)\n\n" +
                    "Spróbuj ponownie!"

            AlertDialog.Builder(this)
                .setTitle("Zły gest (Odrzucono)")
                .setMessage(rejectMessage)
                .setPositiveButton("Zamknij", null)
                .show()
            return
        }

        val similarityPercent = when {
            finalDtw <= 0.22f -> 100f - (finalDtw / 0.22f) * 8f
            finalDtw <= 0.45f -> 92f - ((finalDtw - 0.22f) / 0.23f) * 17f
            finalDtw <= 0.75f -> 75f - ((finalDtw - 0.45f) / 0.30f) * 35f
            else -> maxOf(0f, 40f - ((finalDtw - 0.75f) / 0.45f) * 40f)
        }.coerceIn(0f, 100f)
        val scorePoints = similarityPercent.toInt()

        val stars = when {
            scorePoints >= 90 -> "(Doskonale!)"
            scorePoints >= 75 -> "(Bardzo dobrze!)"
            scorePoints >= 60 -> "(Dobry wynik)"
            else -> "(Wymaga ćwiczeń)"
        }

        // Tempo, trajektoria i orientacja liczone na dopasowanym rdzeniu znaku (bez rozbieżnej końcówki)
        val speedInfo = analyzeUserFriendlySpeed(alignedSample, alignedReference)
        val smoothnessInfo = analyzeUserFriendlySmoothness(alignedSample)
        val trajectoryInfo = analyzeUserFriendlyTrajectory(scorePoints, alignedSample, alignedReference, refHands)

        val frechetTrajectoryInfo = analyzeFrechetTrajectoryAndCompleteness(
            activeSample,
            activeReference,
            alignedSample,
            alignedReference,
            refHands,
            extraHandActive,
            missingSecondHand
        )
        val orientationInfo = analyzePalmOrientation(alignedSample, alignedReference, refHands)
        val asymmetryInfo = analyzeBimanualVelocityAsymmetry(
            alignedSample,
            alignedReference,
            refHands,
            extraHandActive,
            missingSecondHand
        )
        val jerkSmoothnessInfo = analyzeMovementJerkSmoothness(alignedSample)

        val resultsIntent = Intent(this, SignResultsActivity::class.java).apply {
            putExtra(SignResultsActivity.EXTRA_SIGN_NAME, activeSignName)
            putExtra(SignResultsActivity.EXTRA_SCORE, scorePoints)
            putExtra(SignResultsActivity.EXTRA_STARS, stars)
            putExtra(SignResultsActivity.EXTRA_TEMPO, "${speedInfo.first} (${speedInfo.second})")
            putExtra(SignResultsActivity.EXTRA_FLUENCY, "${smoothnessInfo.first} (${smoothnessInfo.second})")
            putExtra(SignResultsActivity.EXTRA_PRECISION, "${trajectoryInfo.first} (${trajectoryInfo.second})")
            putExtra(SignResultsActivity.EXTRA_TRAJECTORY, "${frechetTrajectoryInfo.first} (${frechetTrajectoryInfo.second})")
            putExtra(SignResultsActivity.EXTRA_ORIENTATION, "${orientationInfo.first} (${orientationInfo.second})")
            putExtra(SignResultsActivity.EXTRA_ASYMMETRY, "${asymmetryInfo.first} (${asymmetryInfo.second})")
            putExtra(SignResultsActivity.EXTRA_JERK, "${jerkSmoothnessInfo.first} (${jerkSmoothnessInfo.second})")
        }

        AlertDialog.Builder(this)
            .setTitle("Wyniki Nagrania: $scorePoints / 100 pkt")
            .setMessage("Nagranie znaku „$activeSignName” zakończone. Ocena: $stars\n\nPrzejdź do ekranu pełnych wyników, aby poznać szczegółowe wskaźniki.")
            .setPositiveButton("Zobacz Pełne Wyniki") { _, _ ->
                startActivity(resultsIntent)
                finish()
            }
            .setNegativeButton("Zamknij") { _, _ ->
                finish()
            }
            .show()
    }

    private fun extractActiveMotionFrames(rawFrames: List<FrameSkeleton>): List<FrameSkeleton> {
        if (rawFrames.size <= 5) return rawFrames

        val firstHandIdx = rawFrames.indexOfFirst { it.handLandmarks.isNotEmpty() }
        val lastHandIdx = rawFrames.indexOfLast { it.handLandmarks.isNotEmpty() }
        val baseFrames = if (firstHandIdx != -1 && lastHandIdx - firstHandIdx >= 4) {
            rawFrames.subList(firstHandIdx, lastHandIdx + 1)
        } else {
            rawFrames
        }

        val velocities = mutableListOf<Float>()
        for (i in 0 until baseFrames.size - 1) {
            val stepDist = calculateMotionStepDistance(baseFrames[i], baseFrames[i + 1])
            velocities.add(minOf(stepDist, 0.35f))
        }

        if (velocities.isEmpty()) return baseFrames

        val avgVel = velocities.average().toFloat()
        val motionThreshold = maxOf(0.018f, avgVel * 0.35f)

        var startIndex = 0
        for (i in velocities.indices) {
            if (velocities[i] > motionThreshold) {
                startIndex = maxOf(0, i - 1)
                break
            }
        }

        var endIndex = baseFrames.size - 1
        for (i in velocities.indices.reversed()) {
            if (velocities[i] > motionThreshold) {
                endIndex = minOf(baseFrames.size - 1, i + 2)
                break
            }
        }

        if (startIndex < endIndex && (endIndex - startIndex + 1) >= 4) {
            return baseFrames.subList(startIndex, endIndex + 1)
        }

        return baseFrames
    }

    private fun calculateMotionStepDistance(f1: FrameSkeleton, f2: FrameSkeleton): Float {
        var maxStep = 0f
        var found = false

        if (f1.leftHand != null && f2.leftHand != null) {
            val c1 = calculateHandCenter2D(f1.leftHand)
            val c2 = calculateHandCenter2D(f2.leftHand)
            val d = sqrt((c1.x - c2.x) * (c1.x - c2.x) + (c1.y - c2.y) * (c1.y - c2.y))
            maxStep = maxOf(maxStep, d)
            found = true
        }
        if (f1.rightHand != null && f2.rightHand != null) {
            val c1 = calculateHandCenter2D(f1.rightHand)
            val c2 = calculateHandCenter2D(f2.rightHand)
            val d = sqrt((c1.x - c2.x) * (c1.x - c2.x) + (c1.y - c2.y) * (c1.y - c2.y))
            maxStep = maxOf(maxStep, d)
            found = true
        }

        if (found) return maxStep

        if (f1.poseLandmarks.size >= 6 && f2.poseLandmarks.size >= 6) {
            var maxWristStep = 0f
            for (i in 4..5) {
                val p1 = f1.poseLandmarks[i]
                val p2 = f2.poseLandmarks[i]
                val d = sqrt((p1.x - p2.x) * (p1.x - p2.x) + (p1.y - p2.y) * (p1.y - p2.y))
                maxWristStep = maxOf(maxWristStep, d)
            }
            return maxWristStep
        }

        return 0f
    }

    private fun analyzeUserFriendlySpeed(sample: List<FrameSkeleton>, reference: List<FrameSkeleton>): Pair<String, String> {
        if (sample.size <= 1) return Pair("Analiza pojedynczego kadru", "Czas: B/D")
        if (reference.isEmpty()) return Pair("Brak wzorca", "Czas: B/D")

        val sampleDurationMs = max(100L, sample.last().timestampMs - sample.first().timestampMs)
        val refDurationMs = max(100L, reference.last().timestampMs - reference.first().timestampMs)

        val sampleSec = String.format(Locale.US, "%.1f sek.", sampleDurationMs / 1000f)
        val refSec = String.format(Locale.US, "%.1f sek.", refDurationMs / 1000f)

        val ratio = sampleDurationMs.toFloat() / refDurationMs.toFloat()
        val tempoScore = (100 - abs(1f - ratio) * 100 + 5f).toInt().coerceIn(0, 100)

        val mainText = when {
            ratio < 0.70f -> "Wykonano za szybko (tempo $tempoScore%)"
            ratio > 1.35f -> "Wykonano za wolno (tempo $tempoScore%)"
            else -> "Świetne tempo ($tempoScore% dopasowania)"
        }

        val advice = when {
            ratio < 0.70f -> "Aktywny ruch trwał $sampleSec (wzorzec: $refSec). Zwolnij ruch dla większej precyzji."
            ratio > 1.35f -> "Aktywny ruch trwał $sampleSec (wzorzec: $refSec). Wykonaj gest bardziej zdecydowanie."
            else -> "Aktywny ruch trwał $sampleSec (wzorzec: $refSec) – idealne tempo!"
        }

        return Pair(mainText, advice)
    }

    private fun analyzeUserFriendlySmoothness(sample: List<FrameSkeleton>): Pair<String, String> {
        if (sample.size <= 2) return Pair("Płynność: B/D", "Wymagane nagranie pełnego ruchu.")

        val velocities = mutableListOf<Float>()
        for (i in 0 until sample.size - 1) {
            velocities.add(calculateMotionStepDistance(sample[i], sample[i + 1]))
        }

        val meanVel = velocities.average().toFloat()
        var varianceSum = 0f
        for (v in velocities) {
            val diff = v - meanVel
            varianceSum += diff * diff
        }

        val stdDev = sqrt(varianceSum / velocities.size)
        val smoothnessScorePercent = (max(0f, (1f - stdDev * 3.5f) * 100f) + 10f).toInt().coerceIn(0, 100)

        val mainText = when {
            smoothnessScorePercent >= 80 -> "Płynność ruchu: $smoothnessScorePercent% (Wysoka)"
            smoothnessScorePercent >= 60 -> "Płynność ruchu: $smoothnessScorePercent% (Dobra)"
            else -> "Płynność ruchu: $smoothnessScorePercent% (Wymaga wygładzenia)"
        }

        val advice = when {
            smoothnessScorePercent >= 80 -> "Ruch był bardzo swobodny, gładki i naturalny."
            smoothnessScorePercent >= 60 -> "Ruch był dość płynny z akceptowalnymi wahaniami ręki."
            else -> "Ruch był niepewny lub przerywany. Spróbuj wykonać go jednym ciągłym ruchem."
        }

        return Pair(mainText, advice)
    }

    private fun getActiveReferenceHandCenters(
        frames: List<FrameSkeleton>,
        useLeft: Boolean,
        useRight: Boolean
    ): List<Point3D> {
        return frames.mapNotNull { frame ->
            val pts = mutableListOf<Point3D>()
            if (useLeft && frame.leftHand != null) pts.add(calculateHandCenter2D(frame.leftHand))
            if (useRight && frame.rightHand != null) pts.add(calculateHandCenter2D(frame.rightHand))
            when (pts.size) {
                0 -> null
                1 -> pts[0]
                else -> Point3D((pts[0].x + pts[1].x) / 2f, (pts[0].y + pts[1].y) / 2f, 0f)
            }
        }
    }

    private fun analyzeUserFriendlyTrajectory(
        shapeScorePercent: Int,
        alignedSample: List<FrameSkeleton>,
        alignedReference: List<FrameSkeleton>,
        refHands: ReferenceHandUsage
    ): Pair<String, String> {
        val adviceParts = mutableListOf<String>()

        val sCenters = getActiveReferenceHandCenters(alignedSample, refHands.useLeft, refHands.useRight)
        val rCenters = getActiveReferenceHandCenters(alignedReference, refHands.useLeft, refHands.useRight)

        if (sCenters.isNotEmpty() && rCenters.isNotEmpty()) {
            // Główna wysokość wykonywania znaku (odporna na rozbieżną pozycję startową/końcową)
            val sMeanY = sCenters.map { it.y }.average().toFloat()
            val rMeanY = rCenters.map { it.y }.average().toFloat()
            val heightDiff = sMeanY - rMeanY

            if (heightDiff > 0.42f) adviceParts.add("wykonujesz gest zbyt nisko")
            else if (heightDiff < -0.42f) adviceParts.add("wykonujesz gest zbyt wysoko")

            val sRange = sCenters.maxOf { it.y } - sCenters.minOf { it.y }
            val rRange = rCenters.maxOf { it.y } - rCenters.minOf { it.y }

            val minAcceptableRange = (rRange * 0.35f) - 0.05f
            val maxAcceptableRange = (rRange * 2.5f) + 0.15f

            if (sRange < minAcceptableRange && rRange > 0.10f) adviceParts.add("ruch jest zbyt mały/płytki")
            else if (sRange > maxAcceptableRange) adviceParts.add("ruch jest przesadnie obszerny")
        }

        val mainText = when {
            shapeScorePercent >= 80 -> "Trajektoria: $shapeScorePercent% (Wysoka)"
            shapeScorePercent >= 60 -> "Trajektoria: $shapeScorePercent% (Dobra)"
            else -> "Trajektoria: $shapeScorePercent% (Niska)"
        }

        val advice = if (shapeScorePercent >= 80 && adviceParts.isEmpty()) {
            "Dłoń bardzo dobrze odwzorowała tor ruchu, wysokość i kształt gestu!"
        } else {
            var feedback = if (shapeScorePercent >= 60) "Kształt był poprawny, ale " else "Zwróć uwagę na tor ruchu dłoni: "
            feedback += if (adviceParts.isNotEmpty()) adviceParts.joinToString(" oraz ") + "."
            else "spróbuj dokładniej odwzorować kierunek ze wzorca."
            feedback
        }

        return Pair(mainText, advice)
    }

    private fun analyzeFrechetTrajectoryAndCompleteness(
        activeSample: List<FrameSkeleton>,
        activeReference: List<FrameSkeleton>,
        alignedSample: List<FrameSkeleton>,
        alignedReference: List<FrameSkeleton>,
        refHands: ReferenceHandUsage,
        extraHandActive: Boolean,
        missingSecondHand: Boolean
    ): Pair<String, String> {
        val rawFrechetDist = calculateDiscreteFrechetDistance(activeSample, activeReference, refHands)
        val handednessPenalty = when {
            extraHandActive -> 0.42f
            missingSecondHand -> 0.48f
            else -> 0f
        }
        val frechetDist = rawFrechetDist + handednessPenalty

        val scorePercent = when {
            frechetDist <= 0.38f -> 100f - (frechetDist / 0.38f) * 14f
            frechetDist <= 0.65f -> 86f - ((frechetDist - 0.38f) / 0.27f) * 16f
            frechetDist <= 1.00f -> 70f - ((frechetDist - 0.65f) / 0.35f) * 28f
            else -> maxOf(0f, 42f - ((frechetDist - 1.00f) / 0.60f) * 42f)
        }.toInt().coerceIn(0, 100)

        val expertScale = when {
            scorePercent >= 85 -> 5
            scorePercent >= 70 -> 4
            scorePercent >= 55 -> 3
            scorePercent >= 40 -> 2
            scorePercent >= 20 -> 1
            else -> 0
        }

        val issues = mutableListOf<String>()
        if (extraHandActive) {
            issues.add("aktywnie użyto dwóch rąk dla znaku jednoręcznego")
        } else if (missingSecondHand) {
            issues.add("brak drugiej ręki dla znaku oburęcznego")
        }

        val sHandPoints = getActiveReferenceHandCenters(alignedSample, refHands.useLeft, refHands.useRight)
        val rHandPoints = getActiveReferenceHandCenters(alignedReference, refHands.useLeft, refHands.useRight)

        if (sHandPoints.isNotEmpty() && rHandPoints.isNotEmpty()) {
            val sMeanY = sHandPoints.map { it.y }.average().toFloat()
            val rMeanY = rHandPoints.map { it.y }.average().toFloat()
            if (sMeanY - rMeanY > 0.42f) issues.add("znak zamigany za nisko")
            else if (sMeanY - rMeanY < -0.42f) issues.add("znak zamigany za wysoko")

            val sMeanX = sHandPoints.map { it.x }.average().toFloat()
            val rMeanX = rHandPoints.map { it.x }.average().toFloat()
            if (abs(sMeanX - rMeanX) > 0.45f) issues.add("znak przesunięty w bok względem wzorca")

            val sSpanX = sHandPoints.maxOf { it.x } - sHandPoints.minOf { it.x }
            val sSpanY = sHandPoints.maxOf { it.y } - sHandPoints.minOf { it.y }
            val rSpanX = rHandPoints.maxOf { it.x } - rHandPoints.minOf { it.x }
            val rSpanY = rHandPoints.maxOf { it.y } - rHandPoints.minOf { it.y }

            val sTotalSpan = sqrt(sSpanX * sSpanX + sSpanY * sSpanY)
            val rTotalSpan = sqrt(rSpanX * rSpanX + rSpanY * rSpanY)

            if (rTotalSpan > 0.12f) {
                if (sTotalSpan < (rTotalSpan * 0.40f) - 0.05f) issues.add("niepełny ruch (zbyt krótki tor)")
                else if (sTotalSpan > (rTotalSpan * 2.5f) + 0.15f) issues.add("zbyt rozległy tor ruchu")
            }
        }

        val frechetStr = String.format(Locale.US, "%.2f", frechetDist)
        val mainText = "Ocena algorytmu: $expertScale/5 ($scorePercent%) | Fréchet: $frechetStr"

        val advice = if (issues.isEmpty()) {
            "Tor ruchu i położenie dłoni w trakcie znaku są zgodne ze wzorcem."
        } else {
            "Wykryte odchylenia: ${issues.joinToString(", ")}."
        }

        return Pair(mainText, advice)
    }

    private fun extractSmoothedHandTrajectory(
        frames: List<FrameSkeleton>,
        isLeft: Boolean
    ): List<Point3D> {
        val raw = frames.map { f ->
            val hand = if (isLeft) f.leftHand else f.rightHand
            hand?.let { calculateHandCenter2D(it) }
        }.toMutableList()

        for (i in raw.indices) {
            if (raw[i] == null) {
                val prevIdx = ((i - 1) downTo maxOf(0, i - 2)).firstOrNull { raw[it] != null }
                val nextIdx = ((i + 1)..minOf(raw.lastIndex, i + 2)).firstOrNull { raw[it] != null }
                if (prevIdx != null && nextIdx != null) {
                    val t = (i - prevIdx).toFloat() / (nextIdx - prevIdx).toFloat()
                    val p = raw[prevIdx]!!
                    val n = raw[nextIdx]!!
                    raw[i] = Point3D(p.x + (n.x - p.x) * t, p.y + (n.y - p.y) * t, 0f)
                }
            }
        }

        val valid = raw.filterNotNull()
        if (valid.size < 3) return valid

        return valid.indices.map { i ->
            val p0 = valid[maxOf(0, i - 1)]
            val p1 = valid[i]
            val p2 = valid[minOf(valid.lastIndex, i + 1)]
            Point3D((p0.x + p1.x + p2.x) / 3f, (p0.y + p1.y + p2.y) / 3f, 0f)
        }
    }

    private fun discreteFrechet2D(a: List<Point3D>, b: List<Point3D>): Float {
        val n = a.size
        val m = b.size
        if (n == 0 || m == 0) return 1.5f

        val maxStartSkipN = if (n >= 6) (n * START_SKIP_RATIO).toInt() else 0
        val maxStartSkipM = if (m >= 6) (m * START_SKIP_RATIO).toInt() else 0
        val minEndI = if (n >= 6) (n - 1 - (n * END_SKIP_RATIO).toInt()).coerceAtLeast(0) else n - 1
        val minEndJ = if (m >= 6) (m - 1 - (m * END_SKIP_RATIO).toInt()).coerceAtLeast(0) else m - 1

        val distMat = Array(n) { FloatArray(m) }
        val ca = Array(n) { FloatArray(m) { Float.MAX_VALUE } }
        val parent = Array(n) { IntArray(m) { 0 } } // 0=start, 1=diag, 2=up(i-1,j), 3=left(i,j-1)
        val sStart = Array(n) { IntArray(m) }
        val rStart = Array(n) { IntArray(m) }

        for (i in 0 until n) {
            for (j in 0 until m) {
                val dx = a[i].x - b[j].x
                val dy = a[i].y - b[j].y
                val d = sqrt(dx * dx + dy * dy)
                distMat[i][j] = d

                var bestVal = Float.MAX_VALUE
                var bestParent = 0
                var bestS = i
                var bestR = j

                if ((j == 0 && i <= maxStartSkipN) || (i == 0 && j <= maxStartSkipM)) {
                    bestVal = d
                    bestParent = 0
                    bestS = i
                    bestR = j
                }

                fun consider(pi: Int, pj: Int, code: Int) {
                    if (pi < 0 || pj < 0 || ca[pi][pj] == Float.MAX_VALUE) return
                    val candVal = maxOf(ca[pi][pj], d)
                    val candSpan = (i - sStart[pi][pj]) + (j - rStart[pi][pj])
                    val currSpan = (i - bestS) + (j - bestR)
                    if (candVal < bestVal - 1e-5f || (abs(candVal - bestVal) <= 1e-5f && candSpan > currSpan)) {
                        bestVal = candVal
                        bestParent = code
                        bestS = sStart[pi][pj]
                        bestR = rStart[pi][pj]
                    }
                }

                consider(i - 1, j - 1, 1)
                consider(i - 1, j, 2)
                consider(i, j - 1, 3)

                ca[i][j] = bestVal
                parent[i][j] = bestParent
                sStart[i][j] = bestS
                rStart[i][j] = bestR
            }
        }

        // Wybór najlepszego punktu końcowego (otwarte zakończenie do END_SKIP_RATIO na jednej ze stron)
        var bestObj = Float.MAX_VALUE
        var bestEndI = n - 1
        var bestEndJ = m - 1
        var bestSkippedRatio = 0f

        fun evaluateEndpoint(ei: Int, ej: Int) {
            if (ca[ei][ej] == Float.MAX_VALUE) return
            val matchedSample = (ei - sStart[ei][ej] + 1).toFloat() / n
            val matchedRef = (ej - rStart[ei][ej] + 1).toFloat() / m
            val skippedRatio = ((1f - matchedSample) + (1f - matchedRef)) / 2f
            val obj = ca[ei][ej] + 0.12f * skippedRatio
            if (obj < bestObj) {
                bestObj = obj
                bestEndI = ei
                bestEndJ = ej
                bestSkippedRatio = skippedRatio
            }
        }

        for (j in minEndJ until m) evaluateEndpoint(n - 1, j)
        for (i in minEndI until n) evaluateEndpoint(i, m - 1)

        // Odtworzenie optymalnej ścieżki i wzięcie 90. percentyla (odporność na pojedyncze drgnięcia MediaPipe)
        val pathDists = mutableListOf<Float>()
        var ci = bestEndI
        var cj = bestEndJ
        var guard = n + m + 5
        while (guard-- > 0 && ci >= 0 && cj >= 0) {
            pathDists.add(distMat[ci][cj])
            when (parent[ci][cj]) {
                1 -> { ci--; cj-- }
                2 -> { ci-- }
                3 -> { cj-- }
                else -> break
            }
        }

        if (pathDists.isEmpty()) return ca[bestEndI][bestEndJ]
        val sortedDists = pathDists.sorted()
        val robustFrechet = if (sortedDists.size >= 8) {
            percentile(sortedDists, 0.90f)
        } else {
            sortedDists.last()
        }

        return robustFrechet + 0.08f * bestSkippedRatio
    }

    private fun calculateDiscreteFrechetDistance(
        sample: List<FrameSkeleton>,
        reference: List<FrameSkeleton>,
        refHands: ReferenceHandUsage
    ): Float {
        val dists = mutableListOf<Float>()
        if (refHands.useLeft) {
            dists.add(
                discreteFrechet2D(
                    extractSmoothedHandTrajectory(sample, isLeft = true),
                    extractSmoothedHandTrajectory(reference, isLeft = true)
                )
            )
        }
        if (refHands.useRight) {
            dists.add(
                discreteFrechet2D(
                    extractSmoothedHandTrajectory(sample, isLeft = false),
                    extractSmoothedHandTrajectory(reference, isLeft = false)
                )
            )
        }

        return if (dists.isNotEmpty()) dists.average().toFloat() else 1.0f
    }

    private fun calculateSlotOrientationAngleDiff(
        sampleNormals: List<Point3D>,
        refNormals: List<Point3D>
    ): Float? {
        if (sampleNormals.isEmpty() || refNormals.isEmpty()) return null

        val steps = minOf(sampleNormals.size, refNormals.size)
        var angleSumDeg = 0f

        for (i in 0 until steps) {
            val sIdx = (i * (sampleNormals.size - 1)) / max(1, steps - 1)
            val rCenterIdx = (i * (refNormals.size - 1)) / max(1, steps - 1)
            val n1 = sampleNormals[sIdx]

            var bestAngleForFrame = 180f
            val windowStart = max(0, rCenterIdx - 3)
            val windowEnd = min(refNormals.size - 1, rCenterIdx + 3)

            for (rIdx in windowStart..windowEnd) {
                val n2 = refNormals[rIdx]
                val dot = (n1.x * n2.x + n1.y * n2.y + n1.z * n2.z).coerceIn(-1f, 1f)
                val angleDeg = Math.toDegrees(acos(dot.toDouble())).toFloat()
                if (angleDeg < bestAngleForFrame) {
                    bestAngleForFrame = angleDeg
                }
            }
            angleSumDeg += bestAngleForFrame
        }

        return angleSumDeg / steps
    }

    private fun analyzePalmOrientation(
        sample: List<FrameSkeleton>,
        reference: List<FrameSkeleton>,
        refHands: ReferenceHandUsage
    ): Pair<String, String> {
        val diffs = mutableListOf<Float>()
        if (refHands.useLeft) {
            val sLeft = sample.mapNotNull { it.leftHand?.let { h -> calculatePalmNormal(h) } }
            val rLeft = reference.mapNotNull { it.leftHand?.let { h -> calculatePalmNormal(h) } }
            calculateSlotOrientationAngleDiff(sLeft, rLeft)?.let { diffs.add(it) }
        }
        if (refHands.useRight) {
            val sRight = sample.mapNotNull { it.rightHand?.let { h -> calculatePalmNormal(h) } }
            val rRight = reference.mapNotNull { it.rightHand?.let { h -> calculatePalmNormal(h) } }
            calculateSlotOrientationAngleDiff(sRight, rRight)?.let { diffs.add(it) }
        }

        if (diffs.isEmpty()) {
            return Pair("Orientacja dłoni: B/D", "Brak wykrytych dłoni do obliczenia kąta (Palm Surface Angle).")
        }

        val rawAvgAngleDiff = diffs.average().toFloat()
        val effectiveAngleDiff = max(0f, rawAvgAngleDiff - 12f)
        val orientationScore = (100f - (effectiveAngleDiff / 115f) * 100f + 5f).toInt().coerceIn(0, 100)
        val angleStr = String.format(Locale.US, "%.1f°", rawAvgAngleDiff)

        val mainText = when {
            orientationScore >= 80 -> "Orientacja dłoni: $orientationScore% (Odchylenie: $angleStr)"
            orientationScore >= 60 -> "Orientacja dłoni: $orientationScore% (Odchylenie: $angleStr)"
            else -> "Orientacja dłoni: $orientationScore% (Błąd kąta: $angleStr)"
        }

        val advice = when {
            orientationScore >= 80 -> "Kąt nachylenia płaszczyzny dłoni (Palm Surface Angle) jest zgodny ze wzorcem."
            orientationScore >= 60 -> "Dłoń jest lekko obrócona względem wzorca (śr. o $angleStr). Skoryguj rotację nadgarstka."
            else -> "Zła orientacja dłoni (różnica $angleStr) – zwróć uwagę, w którą stronę skierowana jest dłoń."
        }

        return Pair(mainText, advice)
    }

    private fun calculatePalmNormal(hand: List<Point3D>): Point3D? {
        if (hand.size < 18) return null
        val wrist = hand[0]
        val indexMcp = hand[5]
        val pinkyMcp = hand[17]

        val zDamping = 0.5f

        val v1x = indexMcp.x - wrist.x
        val v1y = indexMcp.y - wrist.y
        val v1z = (indexMcp.z - wrist.z) * zDamping

        val v2x = pinkyMcp.x - wrist.x
        val v2y = pinkyMcp.y - wrist.y
        val v2z = (pinkyMcp.z - wrist.z) * zDamping

        val nx = v1y * v2z - v1z * v2y
        val ny = v1z * v2x - v1x * v2z
        val nz = v1x * v2y - v1y * v2x

        val len = sqrt(nx * nx + ny * ny + nz * nz)
        return if (len > 1e-5f) Point3D(nx / len, ny / len, nz / len) else null
    }

    private fun isOneHandedSign(signName: String): Boolean {
        val normalized = signName.trim().uppercase(Locale.ROOT)
            .replace('Ą', 'A')
            .replace('Ć', 'C')
            .replace('Ę', 'E')
            .replace('Ł', 'L')
            .replace('Ń', 'N')
            .replace('Ó', 'O')
            .replace('Ś', 'S')
            .replace('Ź', 'Z')
            .replace('Ż', 'Z')

        val oneHandedSet = setOf(
            "BARDZO", "CZEKAC", "DZIADEK", "GORACA", "HERBATA", "JUTRO", "KIEDY",
            "KTO", "MAMA", "MEZCZYZNA", "MIEC", "PIENIADZE", "PIENIADZ", "POMYSL",
            "PONIEDZIALEK", "RANO", "STARY", "SZKOLA", "TATA", "TELEFON",
            "UCZYC-SIE", "UCZYC SIE", "WCZORAJ", "WIEDZIEC", "ZAWSZE"
        )
        return oneHandedSet.contains(normalized)
    }

    private fun analyzeBimanualVelocityAsymmetry(
        sample: List<FrameSkeleton>,
        reference: List<FrameSkeleton>,
        refHands: ReferenceHandUsage,
        extraHandActive: Boolean,
        missingSecondHand: Boolean
    ): Pair<String, String> {
        if (!refHands.isTwoHanded) {
            return if (extraHandActive) {
                Pair("Błąd: użyto dwóch rąk (0%)", "Ten znak wykonuje się wyłącznie jedną ręką.")
            } else {
                Pair("Nie dotyczy", "Znak przeznaczony do wykonania jedną ręką.")
            }
        }

        if (missingSecondHand) {
            return Pair("Brak drugiej dłoni (0%)", "Ten znak jest oburęczny! Użyj obu rąk.")
        }

        val (sampleLeftVel, sampleRightVel) = calculateLeftRightVelocities(sample)
        val (refLeftVel, refRightVel) = calculateLeftRightVelocities(reference)

        val sampleTotal = sampleLeftVel + sampleRightVel + 1e-5f
        val refTotal = refLeftVel + refRightVel + 1e-5f

        val sampleRatio = sampleLeftVel / sampleTotal
        val refRatio = refLeftVel / refTotal

        val asymmetryDiff = abs(sampleRatio - refRatio)
        val symmetryScore = (100f - asymmetryDiff * 180f).toInt().coerceIn(0, 100)

        val sLeftStr = String.format(Locale.US, "%.2f", sampleLeftVel)
        val sRightStr = String.format(Locale.US, "%.2f", sampleRightVel)

        val mainText = when {
            symmetryScore >= 80 -> "Symetria prędkości: $symmetryScore% (v_L: $sLeftStr | v_P: $sRightStr)"
            symmetryScore >= 60 -> "Symetria prędkości: $symmetryScore% (v_L: $sLeftStr | v_P: $sRightStr)"
            else -> "Asymetria prędkości: $symmetryScore% (v_L: $sLeftStr | v_P: $sRightStr)"
        }

        val advice = when {
            symmetryScore >= 80 -> "Proporcja prędkości między lewą a prawą ręką jest zgodna ze wzorcem."
            sampleRatio > refRatio + 0.12f -> "Lewa ręka porusza się za szybko względem prawej w porównaniu do wzorca."
            sampleRatio < refRatio - 0.12f -> "Prawa ręka porusza się za szybko względem lewej w porównaniu do wzorca."
            else -> "Niewielka asymetria prędkości między dłońmi."
        }

        return Pair(mainText, advice)
    }

    private fun calculateLeftRightVelocities(frames: List<FrameSkeleton>): Pair<Float, Float> {
        var leftVelSum = 0f
        var rightVelSum = 0f
        var pairsCount = 0

        for (i in 0 until frames.size - 1) {
            val f1 = frames[i]
            val f2 = frames[i + 1]

            if (f1.leftHand != null && f2.leftHand != null && f1.rightHand != null && f2.rightHand != null) {
                val dt = max(1L, f2.timestampMs - f1.timestampMs) / 1000f
                val dLeft = calculateSingleHandDistance(f1.leftHand, f2.leftHand)
                val dRight = calculateSingleHandDistance(f1.rightHand, f2.rightHand)

                leftVelSum += dLeft / dt
                rightVelSum += dRight / dt
                pairsCount++
            }
        }

        return if (pairsCount > 0) Pair(leftVelSum / pairsCount, rightVelSum / pairsCount) else Pair(0f, 0f)
    }

    private fun calculateSingleHandDistance(h1: List<Point3D>, h2: List<Point3D>): Float {
        val minLen = minOf(h1.size, h2.size)
        if (minLen == 0) return 0f
        var sum = 0f
        for (i in 0 until minLen) {
            val dx = h1[i].x - h2[i].x
            val dy = h1[i].y - h2[i].y
            val dz = (h1[i].z - h2[i].z) * 0.5f
            sum += sqrt(dx * dx + dy * dy + dz * dz)
        }
        return sum / minLen
    }

    private fun analyzeMovementJerkSmoothness(sample: List<FrameSkeleton>): Pair<String, String> {
        if (sample.size <= 4) return Pair("Gładkość (Jerk): B/D", "Za mało klatek do obliczenia pochodnej przyspieszenia.")

        val rawVelocities = mutableListOf<Float>()
        for (i in 0 until sample.size - 1) {
            rawVelocities.add(calculateMotionStepDistance(sample[i], sample[i + 1]))
        }

        val velocities = mutableListOf<Float>()
        for (i in rawVelocities.indices) {
            val prev = rawVelocities[maxOf(0, i - 1)]
            val curr = rawVelocities[i]
            velocities.add(curr * 0.7f + prev * 0.3f)
        }

        val accelerations = mutableListOf<Float>()
        for (i in 0 until velocities.size - 1) {
            accelerations.add(velocities[i + 1] - velocities[i])
        }

        val jerks = mutableListOf<Float>()
        for (i in 0 until accelerations.size - 1) {
            jerks.add(abs(accelerations[i + 1] - accelerations[i]))
        }

        if (jerks.isEmpty()) return Pair("Gładkość (Jerk): B/D", "Brak danych o zmianie przyspieszenia.")

        val sortedJerks = jerks.sorted()
        val filteredJerks = if (sortedJerks.size > 4) sortedJerks.dropLast(1) else sortedJerks

        val meanJerk = filteredJerks.average().toFloat()
        val sensitivity = 3.4f
        val jerkScorePercent = (max(0f, (1f - meanJerk * sensitivity) * 100f)).toInt().coerceIn(0, 100)
        val jerkStr = String.format(Locale.US, "%.3f", meanJerk)

        val mainText = when {
            jerkScorePercent >= 80 -> "Gładkość (Jerk): $jerkScorePercent% (Płynny | Jerk: $jerkStr)"
            jerkScorePercent >= 60 -> "Gładkość (Jerk): $jerkScorePercent% (Lekkie wahania | Jerk: $jerkStr)"
            else -> "Gładkość (Jerk): $jerkScorePercent% (Szarpany | Jerk: $jerkStr)"
        }

        val advice = when {
            jerkScorePercent >= 80 -> "Niska pochodna przyspieszenia – ruch rąk jest gładki, bez nagłych zrywów."
            jerkScorePercent >= 60 -> "Wykryto niewielkie skoki przyspieszenia dłoni – prowadź dłoń bardziej jednostajnie."
            else -> "Wysoka wartość zrywu (Jerk) – ruch był szarpany lub robotyczny. Unikaj gwałtownych zatrzymań."
        }

        return Pair(mainText, advice)
    }

    private fun calculateHandCenter2D(hand: List<Point3D>): Point3D {
        val indices = intArrayOf(0, 5, 9, 13, 17)
        var sx = 0f
        var sy = 0f
        for (idx in indices) {
            sx += hand[idx].x
            sy += hand[idx].y
        }
        return Point3D(sx / indices.size, sy / indices.size, 0f)
    }

    private fun calculateLocalHandShapeError(h1: List<Point3D>, h2: List<Point3D>): Float {
        if (h1.size < 21 || h2.size < 21) return 1.0f

        fun palmScale(h: List<Point3D>): Float {
            val dx = h[9].x - h[0].x
            val dy = h[9].y - h[0].y
            val dz = (h[9].z - h[0].z) * 0.25f
            return max(0.05f, sqrt(dx * dx + dy * dy + dz * dz))
        }

        val s1 = palmScale(h1)
        val s2 = palmScale(h2)
        var sum = 0f
        for (i in 1 until 21) {
            val x1 = (h1[i].x - h1[0].x) / s1
            val y1 = (h1[i].y - h1[0].y) / s1
            val z1 = (h1[i].z - h1[0].z) / s1

            val x2 = (h2[i].x - h2[0].x) / s2
            val y2 = (h2[i].y - h2[0].y) / s2
            val z2 = (h2[i].z - h2[0].z) / s2

            val dx = x1 - x2
            val dy = y1 - y2
            val dz = (z1 - z2) * 0.25f
            sum += sqrt(dx * dx + dy * dy + dz * dz)
        }
        return sum / 20f
    }

    private fun compareHandSlot(h1: List<Point3D>?, h2: List<Point3D>?): Float? {
        return when {
            h1 == null && h2 == null -> null
            h1 == null || h2 == null -> 1.15f
            else -> {
                val c1 = calculateHandCenter2D(h1)
                val c2 = calculateHandCenter2D(h2)
                val posErr = sqrt((c1.x - c2.x) * (c1.x - c2.x) + (c1.y - c2.y) * (c1.y - c2.y))
                val shapeErr = calculateLocalHandShapeError(h1, h2)
                (0.60f * posErr) + (0.40f * shapeErr)
            }
        }
    }

    private fun calculateFrameDistance(
        f1: FrameSkeleton,
        f2: FrameSkeleton,
        evalLeft: Boolean,
        evalRight: Boolean
    ): Float {
        var weightedSum = 0f
        var totalWeight = 0f

        if (f1.poseLandmarks.size >= 6 && f2.poseLandmarks.size >= 6) {
            var poseErr = 0f
            var poseCount = 0
            if (evalLeft) {
                for (i in intArrayOf(2, 4)) {
                    val dx = f1.poseLandmarks[i].x - f2.poseLandmarks[i].x
                    val dy = f1.poseLandmarks[i].y - f2.poseLandmarks[i].y
                    poseErr += sqrt(dx * dx + dy * dy)
                    poseCount++
                }
            }
            if (evalRight) {
                for (i in intArrayOf(3, 5)) {
                    val dx = f1.poseLandmarks[i].x - f2.poseLandmarks[i].x
                    val dy = f1.poseLandmarks[i].y - f2.poseLandmarks[i].y
                    poseErr += sqrt(dx * dx + dy * dy)
                    poseCount++
                }
            }
            if (poseCount > 0) {
                val poseWeight = 0.20f
                weightedSum += (poseErr / poseCount) * poseWeight
                totalWeight += poseWeight
            }
        }

        val handSlotWeight = 0.40f
        if (evalLeft) {
            compareHandSlot(f1.leftHand, f2.leftHand)?.let { err ->
                weightedSum += err * handSlotWeight
                totalWeight += handSlotWeight
            }
        }
        if (evalRight) {
            compareHandSlot(f1.rightHand, f2.rightHand)?.let { err ->
                weightedSum += err * handSlotWeight
                totalWeight += handSlotWeight
            }
        }

        return if (totalWeight > 0f) weightedSum / totalWeight else 1.0f
    }

    private fun calculateDtwAlignment(
        sample: List<FrameSkeleton>,
        reference: List<FrameSkeleton>,
        evalLeft: Boolean,
        evalRight: Boolean
    ): DtwAlignmentResult {
        val n = sample.size
        val m = reference.size
        if (n == 0 || m == 0) return DtwAlignmentResult(1.5f, 0, 0, 0, 0)

        val maxStartSkipN = if (n >= 6) (n * START_SKIP_RATIO).toInt() else 0
        val maxStartSkipM = if (m >= 6) (m * START_SKIP_RATIO).toInt() else 0
        val minEndI = if (n >= 6) (n - 1 - (n * END_SKIP_RATIO).toInt()).coerceAtLeast(0) else n - 1
        val minEndJ = if (m >= 6) (m - 1 - (m * END_SKIP_RATIO).toInt()).coerceAtLeast(0) else m - 1

        val dp = Array(n) { FloatArray(m) { Float.MAX_VALUE } }
        val len = Array(n) { IntArray(m) { 0 } }
        val sStart = Array(n) { IntArray(m) }
        val rStart = Array(n) { IntArray(m) }

        for (i in 0 until n) {
            for (j in 0 until m) {
                val cost = calculateFrameDistance(sample[i], reference[j], evalLeft, evalRight)

                var bestAvg = Float.MAX_VALUE
                var bestSum = Float.MAX_VALUE
                var bestLen = 0
                var bestS = i
                var bestR = j

                if ((j == 0 && i <= maxStartSkipN) || (i == 0 && j <= maxStartSkipM)) {
                    bestAvg = cost
                    bestSum = cost
                    bestLen = 1
                    bestS = i
                    bestR = j
                }

                fun consider(pi: Int, pj: Int) {
                    if (pi < 0 || pj < 0 || len[pi][pj] == 0) return
                    val candLen = len[pi][pj] + 1
                    val candSum = dp[pi][pj] + cost
                    val candAvg = candSum / candLen
                    if (candAvg < bestAvg) {
                        bestAvg = candAvg
                        bestSum = candSum
                        bestLen = candLen
                        bestS = sStart[pi][pj]
                        bestR = rStart[pi][pj]
                    }
                }

                consider(i - 1, j - 1)
                consider(i - 1, j)
                consider(i, j - 1)

                dp[i][j] = bestSum
                len[i][j] = bestLen
                sStart[i][j] = bestS
                rStart[i][j] = bestR
            }
        }

        var bestScore = Float.MAX_VALUE
        var bestEndI = n - 1
        var bestEndJ = m - 1
        var bestStartI = 0
        var bestStartJ = 0

        fun evaluateEndpoint(ei: Int, ej: Int) {
            if (len[ei][ej] == 0) return
            val si = sStart[ei][ej]
            val sj = rStart[ei][ej]
            val matchedSample = (ei - si + 1).toFloat() / n
            val matchedRef = (ej - sj + 1).toFloat() / m
            val skippedRatio = ((1f - matchedSample) + (1f - matchedRef)) / 2f
            val score = (dp[ei][ej] / len[ei][ej]) + 0.06f * skippedRatio
            if (score < bestScore) {
                bestScore = score
                bestEndI = ei
                bestEndJ = ej
                bestStartI = si
                bestStartJ = sj
            }
        }

        for (j in minEndJ until m) evaluateEndpoint(n - 1, j)
        for (i in minEndI until n) evaluateEndpoint(i, m - 1)

        if (bestScore == Float.MAX_VALUE) {
            return DtwAlignmentResult(1.5f, 0, n - 1, 0, m - 1)
        }

        return DtwAlignmentResult(bestScore, bestStartI, bestEndI, bestStartJ, bestEndJ)
    }

    private fun setupMediaPipe() {
        try {
            val poseBaseOptions = BaseOptions.builder()
                .setModelAssetPath("pose_landmarker_lite.task")
                .setDelegate(Delegate.CPU)
                .build()

            val poseOptions = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(poseBaseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumPoses(1)
                .setMinPoseDetectionConfidence(0.5f)
                .setMinPosePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build()

            poseLandmarker = PoseLandmarker.createFromOptions(this, poseOptions)

            val handBaseOptions = BaseOptions.builder()
                .setModelAssetPath("hand_landmarker.task")
                .setDelegate(Delegate.CPU)
                .build()

            val handOptions = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(handBaseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.5f)
                .setMinHandPresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build()

            handLandmarker = HandLandmarker.createFromOptions(this, handOptions)
            statusTextView.text = "Status: MediaPipe Gotowy (VIDEO Sync)"
        } catch (e: Throwable) {
            e.printStackTrace()
            statusTextView.text = "Błąd MediaPipe: ${e.localizedMessage}"
            toast("Błąd ładowania MediaPipe JNI: ${e.localizedMessage}", long = true)
        }
    }

    private fun updateFpsCounter() {
        frameCount++
        val now = SystemClock.uptimeMillis()
        val elapsed = now - lastFpsTimestamp
        if (elapsed >= 1000) {
            currentFps = (frameCount * 1000 / elapsed).toInt()
            frameCount = 0
            lastFpsTimestamp = now
            fpsTextView.text = "FPS: $currentFps | Tryb: VIDEO"
        }
    }

    private fun checkAndStartCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            permissionOverlayLayout.visibility = View.GONE
            startCamera()
        } else {
            permissionOverlayLayout.visibility = View.VISIBLE
            requestCameraPermission()
        }
    }

    private fun requestCameraPermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.CAMERA),
            CAMERA_PERMISSION_REQUEST_CODE
        )
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                permissionOverlayLayout.visibility = View.GONE
                startCamera()
            } else {
                permissionOverlayLayout.visibility = View.VISIBLE
                toast("Kamera jest wymagana do debugera MediaPipe", long = true)
            }
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            cameraProvider = cameraProviderFuture.get()
            bindCameraUseCases()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCameraUseCases() {
        val provider = cameraProvider ?: return
        provider.unbindAll()

        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
            processImageProxy(imageProxy)
        }

        imageAnalysis = analysis

        try {
            provider.bindToLifecycle(this, cameraSelector, preview, analysis)
        } catch (e: Exception) {
            e.printStackTrace()
            statusTextView.text = "Błąd kamery: ${e.localizedMessage}"
        }
    }

    @OptIn(ExperimentalGetImage::class)
    private fun processImageProxy(imageProxy: ImageProxy) {
        try {
            var frameTime = SystemClock.uptimeMillis()
            if (frameTime <= lastFrameTime) {
                frameTime = lastFrameTime + 1
            }
            lastFrameTime = frameTime

            val bitmap = imageProxy.toBitmap()
            val isFront = (cameraSelector == CameraSelector.DEFAULT_FRONT_CAMERA)
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees

            val matrix = Matrix().apply {
                postRotate(rotationDegrees.toFloat())
            }
            val rotatedBitmap = Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true
            )

            val dynamicAspectRatio = rotatedBitmap.height.toFloat() / rotatedBitmap.width.toFloat()
            val mpImage = BitmapImageBuilder(rotatedBitmap).build()

            val poseResult = synchronized(landmarkerLock) {
                poseLandmarker?.detectForVideo(mpImage, frameTime)
            }
            val handResult = synchronized(landmarkerLock) {
                handLandmarker?.detectForVideo(mpImage, frameTime)
            }

            val poseLandmarks = poseResult?.landmarks() ?: emptyList()
            val handLandmarks = handResult?.landmarks() ?: emptyList()

            val pose3D = if (poseLandmarks.isNotEmpty()) {
                poseLandmarks[0].map { Point3D(it.x(), it.y(), it.z()) }
            } else emptyList()

            val hands3D = handLandmarks.map { hand ->
                hand.map { Point3D(it.x(), it.y(), it.z()) }
            }

            val frameSkeleton = buildNormalizedSkeleton(frameTime, pose3D, hands3D, dynamicAspectRatio)
            val poseCount = if (poseLandmarks.isNotEmpty()) poseLandmarks[0].size else 0
            val handsDetected = handLandmarks.size
            val totalHandPoints = handLandmarks.sumOf { it.size }

            runOnUiThread {
                if (isRecording && frameSkeleton != null) {
                    recordedFrames.add(frameSkeleton)
                    val totalPointsNow = recordedFrames.sumOf { f ->
                        f.poseLandmarks.size + f.handLandmarks.sumOf { h -> h.size }
                    }
                    recordingStatsTextView.text = "ZBIERANIE PUNKTÓW: ${recordedFrames.size} klatek ($totalPointsNow pkt)"
                }

                skeletonOverlayView.setIsFrontCamera(isFront)
                skeletonOverlayView.setPoseLandmarks(poseLandmarks)
                skeletonOverlayView.setHandLandmarks(handLandmarks)

                poseStatsTextView.text = if (poseCount > 0) {
                    "Pose Landmarks: Wykryto $poseCount punktów"
                } else {
                    "Pose Landmarks: Szukanie..."
                }
                handStatsTextView.text = if (handsDetected > 0) {
                    "Hand Landmarks: Wykryto $handsDetected dłonie ($totalHandPoints pkt)"
                } else {
                    "Hand Landmarks: Szukanie..."
                }
                updateFpsCounter()
            }
        } catch (e: Throwable) {
            e.printStackTrace()
        } finally {
            imageProxy.close()
        }
    }

    private fun toggleCamera() {
        cameraSelector = if (cameraSelector == CameraSelector.DEFAULT_FRONT_CAMERA) {
            CameraSelector.DEFAULT_BACK_CAMERA
        } else {
            CameraSelector.DEFAULT_FRONT_CAMERA
        }
        bindCameraUseCases()
    }

    override fun onDestroy() {
        super.onDestroy()
        countdownTimer?.cancel()
        autoStopTimer?.cancel()
        cameraExecutor.shutdown()
        try {
            cameraExecutor.awaitTermination(500, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            // Ignoruj
        }
        synchronized(landmarkerLock) {
            poseLandmarker?.close()
            handLandmarker?.close()
            poseLandmarker = null
            handLandmarker = null
        }
    }

    private fun dpToPx(context: Context, dp: Int): Int {
        return (dp * context.resources.displayMetrics.density).toInt()
    }

    private inner class SkeletonOverlayView(context: Context) : View(context) {

        private var poseLandmarksList: List<List<NormalizedLandmark>>? = null
        private var handLandmarksList: List<List<NormalizedLandmark>>? = null
        private var isFrontCamera: Boolean = true

        private val poseLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00E5FF")
            style = Paint.Style.STROKE
            strokeWidth = dpToPx(context, 3).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val poseJointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFD700")
            style = Paint.Style.FILL
        }

        private val handLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF4081")
            style = Paint.Style.STROKE
            strokeWidth = dpToPx(context, 2).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val handJointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        private val poseConnections = listOf(
            Pair(11, 12), Pair(11, 13), Pair(13, 15), Pair(12, 14), Pair(14, 16),
            Pair(11, 23), Pair(12, 24), Pair(23, 24)
        )

        private val handConnections = listOf(
            Pair(0, 1), Pair(1, 2), Pair(2, 3), Pair(3, 4),
            Pair(0, 5), Pair(5, 6), Pair(6, 7), Pair(7, 8),
            Pair(0, 9), Pair(9, 10), Pair(10, 11), Pair(11, 12),
            Pair(0, 13), Pair(13, 14), Pair(14, 15), Pair(15, 16),
            Pair(0, 17), Pair(17, 18), Pair(18, 19), Pair(19, 20),
            Pair(5, 9), Pair(9, 13), Pair(13, 17)
        )

        fun setIsFrontCamera(isFront: Boolean) {
            this.isFrontCamera = isFront
        }

        fun setPoseLandmarks(landmarks: List<List<NormalizedLandmark>>) {
            this.poseLandmarksList = landmarks
            invalidate()
        }

        fun setHandLandmarks(landmarks: List<List<NormalizedLandmark>>) {
            this.handLandmarksList = landmarks
            invalidate()
        }

        private fun mapX(normX: Float, width: Float): Float {
            return if (isFrontCamera) (1f - normX) * width else normX * width
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return

            poseLandmarksList?.forEach { landmarkList ->
                for ((start, end) in poseConnections) {
                    if (start < landmarkList.size && end < landmarkList.size) {
                        val p1 = landmarkList[start]
                        val p2 = landmarkList[end]
                        canvas.drawLine(
                            mapX(p1.x(), w), p1.y() * h,
                            mapX(p2.x(), w), p2.y() * h,
                            poseLinePaint
                        )
                    }
                }
                landmarkList.forEachIndexed { index, lm ->
                    if (index >= 11) {
                        canvas.drawCircle(
                            mapX(lm.x(), w), lm.y() * h,
                            dpToPx(context, 4).toFloat(), poseJointPaint
                        )
                    }
                }
            }

            handLandmarksList?.forEach { landmarkList ->
                for ((start, end) in handConnections) {
                    if (start < landmarkList.size && end < landmarkList.size) {
                        val p1 = landmarkList[start]
                        val p2 = landmarkList[end]
                        canvas.drawLine(
                            mapX(p1.x(), w), p1.y() * h,
                            mapX(p2.x(), w), p2.y() * h,
                            handLinePaint
                        )
                    }
                }
                landmarkList.forEach { lm ->
                    canvas.drawCircle(
                        mapX(lm.x(), w), lm.y() * h,
                        dpToPx(context, 3).toFloat(), handJointPaint
                    )
                }
            }
        }
    }
}

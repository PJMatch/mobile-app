package com.example.pjm_match

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.pjm_match.ui.MATCH
import com.example.pjm_match.ui.Palette
import com.example.pjm_match.ui.ProgressBarView
import com.example.pjm_match.ui.WRAP
import com.example.pjm_match.ui.horizontal
import com.example.pjm_match.ui.icon
import com.example.pjm_match.ui.label
import com.example.pjm_match.ui.onTap
import com.example.pjm_match.ui.oval
import com.example.pjm_match.ui.pad
import com.example.pjm_match.ui.place
import com.example.pjm_match.ui.roundedRect
import com.example.pjm_match.ui.vertical
import com.example.pjm_match.ui.withAlpha
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

class AiTranslatorActivity : BaseActivity() {

    override val tabRoot = Tab.TRANSLATOR

    private lateinit var previewView: PreviewView
    private lateinit var permissionOverlayLayout: LinearLayout
    private lateinit var skeletonOverlayView: SkeletonOverlayView

    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
    private var imageAnalysis: ImageAnalysis? = null
    private val cameraExecutor = RealtimeThreads.singleThreadExecutor("camera-analysis")
    // Cel: klatka w 33 ms (30 kl./s, tak jak dataset)
    private val performanceHint by lazy { FramePerformanceHint(this, targetMs = 33) }

    // Liczy szkielet poprzedniej klatki, podczas gdy wątek kamery konwertuje już następną
    private val detectionExecutor = RealtimeThreads.singleThreadExecutor("mediapipe-detect")
    private var pendingDetection: Future<*>? = null  // tylko z wątku kamery
    private val detectionThreadId by lazy { detectionExecutor.submit<Int> { android.os.Process.myTid() }.get() }

    private var landmarkExtractor: PjmLandmarkExtractor? = null
    private var signClassifier: PjmSignClassifier? = null
    private var liveTranslator: LiveSignTranslator? = null
    private val recognitionExecutor = Executors.newSingleThreadExecutor()
    private val recognitionBusy = AtomicBoolean(false)
    private val supportedGlosses = signs.toSet()

    private enum class TranslationState { IDLE, LIVE }

    private var translationState = TranslationState.IDLE

    @Volatile
    private var liveWindow: PjmSlidingWindow? = null

    private val transcript = ArrayList<String>()

    private lateinit var translateButton: ActionButton
    private lateinit var resultText: TextView
    private lateinit var clearButton: TextView
    private lateinit var confidenceText: TextView
    private lateinit var confidenceBar: ProgressBarView
    private lateinit var statusBadge: LinearLayout
    private lateinit var statusBadgeText: TextView

    companion object {
        private const val CAMERA_PERMISSION_REQUEST_CODE = 1001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scaffold(Tab.TRANSLATOR) {
            place(eyebrow("Zrozum więcej"))
            place(screenTitle("Tłumacz miganie", Palette.primary), top = 6)
            place(bodyText("Migaj do kamery, a AI na bieżąco zamieni znaki na tekst."), top = 10)
            place(cameraCard(), MATCH, 330, top = 22)
            translateButton = place(primaryButton("Rozpocznij tłumaczenie", Icons.trScan, iconFirst = true) {
                toggleLiveTranslation()
            }, MATCH, 56, top = 24)
            place(resultCard(), top = 24)
            place(horizontal {
                gravity = Gravity.TOP
                place(icon(Icons.trInfo, Palette.textSecondary), WRAP, WRAP, top = 1)
                place(
                    label("Model działa na telefonie i analizuje ruch dłoni, rąk i twarzy. Zadbaj o dobre oświetlenie. AI może się mylić.", 14f, Palette.textSecondary),
                    0, WRAP, 1f, start = 12,
                )
            }, top = 20)
        }

        setTranslationState(TranslationState.IDLE)
        setupSignRecognition()
        setupMediaPipe()
        checkAndStartCamera()
    }

    private fun cameraCard(): FrameLayout = FrameLayout(this).apply {
        background = roundedRect(Palette.hero, 28)
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true

        previewView = place(PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }, MATCH, MATCH)

        skeletonOverlayView = place(SkeletonOverlayView(context), MATCH, MATCH)

        permissionOverlayLayout = place(vertical {
            gravity = Gravity.CENTER
            setBackgroundColor(Palette.overlay)
            pad(28)
            visibility = View.GONE
            place(icon(Icons.permissionCamera, Color.WHITE), WRAP, WRAP)
            place(label("Wymagany jest dostęp do kamery, aby korzystać z tłumacza AI", 15f, Color.WHITE, 700) {
                gravity = Gravity.CENTER
            }, WRAP, WRAP, top = 14)
            place(ActionButton(context, Palette.heroButtonText).apply {
                background = roundedRect(Palette.accentStrong, 16)
                setContent("Zezwól na dostęp")
                onTap(16, Palette.ripple) { requestCameraPermission() }
            }, WRAP, 48, top = 18)
        }, MATCH, MATCH)

        place(horizontal {
            background = roundedRect(Palette.overlay, 100)
            pad(12, 7)
            place(icon(Icons.trCamera, Palette.accentStrong), WRAP, WRAP, end = 8)
            place(label("PODGLĄD NA ŻYWO", 12f, Color.WHITE, 700) { letterSpacing = 0.03f }, WRAP, WRAP)
        }, WRAP, WRAP, top = 16, start = 16)

        place(FrameLayout(context).apply {
            background = oval(Color.WHITE.withAlpha(0.9f))
            contentDescription = "Przełącz kamerę"
            place(icon(Icons.trSwitchCamera, Palette.primary), WRAP, WRAP, gravity = Gravity.CENTER)
            onTap(22, Palette.ripple) { toggleCamera() }
        }, 44, 44, top = 14, end = 14, gravity = Gravity.TOP or Gravity.END)

        place(horizontal {
            background = roundedRect(Palette.overlay, 100)
            pad(18, 9)
            place(icon(Icons.trScanFace, Palette.accentStrong), WRAP, WRAP, end = 8)
            place(label("Dłonie i twarz w kadrze", 14f, Color.WHITE, 500), WRAP, WRAP)
        }, WRAP, WRAP, bottom = 16, gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
    }

    private fun resultCard(): LinearLayout = card(padding = 22) {
        place(horizontal {
            place(icon(Icons.trSparkles, Palette.primary), WRAP, WRAP, end = 10)
            place(label("WYNIK AI", 13f, Palette.primary, 700) { letterSpacing = 0.04f }, 0, WRAP, 1f)
            statusBadge = place(pill("Gotowy", Palette.accent, Palette.accentTint, sizeSp = 13f), WRAP, WRAP)
            statusBadgeText = statusBadge.getChildAt(statusBadge.childCount - 1) as TextView
        })
        resultText = place(label("", 23f, Palette.primary, 700), top = 16)
        place(horizontal {
            place(label("Pewność ostatniego znaku", 14.5f, Palette.textSecondary), 0, WRAP, 1f)
            confidenceText = place(label("—", 16f, Palette.accent, 700), WRAP, WRAP)
        }, top = 16)
        confidenceBar = place(ProgressBarView(context, Palette.accentStrong, Palette.tint), MATCH, 8, top = 10)
        clearButton = place(label("Wyczyść tekst", 14.5f, Palette.accent, 700) {
            pad(8, 6)
            onTap(12, Palette.ripple) { clearTranscript() }
        }, WRAP, WRAP, top = 12, gravity = Gravity.END)
    }

    private fun setupSignRecognition() {
        try {
            val classifier = PjmSignClassifier(this)
            signClassifier = classifier
            liveTranslator = LiveSignTranslator(classifier)
        } catch (t: Throwable) {
            t.printStackTrace()
            toast("Nie udało się wczytać modelu PJM", long = true)
        }
    }

    private fun setupMediaPipe() {
        try {
            landmarkExtractor = PjmLandmarkExtractor(this)
        } catch (t: Throwable) {
            t.printStackTrace()
            toast("MediaPipe niedostępne na tym urządzeniu", long = true)
        }
    }

    private fun toggleLiveTranslation() {
        when (translationState) {
            TranslationState.IDLE -> startLiveTranslation()
            TranslationState.LIVE -> stopLiveTranslation()
        }
    }

    private fun startLiveTranslation() {
        if (liveTranslator == null || landmarkExtractor == null) {
            toast("Tłumacz jest niedostępny na tym urządzeniu")
            return
        }
        liveWindow = PjmSlidingWindow()
        setTranslationState(TranslationState.LIVE)
    }

    private fun stopLiveTranslation() {
        liveWindow = null
        val translator = liveTranslator
        if (translator != null && !recognitionExecutor.isShutdown) {
            recognitionExecutor.execute { translator.reset() }
        }
        setTranslationState(TranslationState.IDLE)
    }

    private fun recognize(window: List<Array<FloatArray>>) {
        val translator = liveTranslator ?: return
        if (!recognitionBusy.compareAndSet(false, true)) {
            TranslatorPerf.window(skipped = true)
            return
        }
        TranslatorPerf.window(skipped = false)
        try {
            recognitionExecutor.execute {
                val started = SystemClock.uptimeMillis()
                val result = runCatching { translator.process(window) }
                TranslatorPerf.inference(SystemClock.uptimeMillis() - started)
                recognitionBusy.set(false)
                result.exceptionOrNull()?.printStackTrace()
                val sign = result.getOrNull() ?: return@execute
                runOnUiThread {
                    if (!isDestroyed && translationState == TranslationState.LIVE) showRecognizedSign(sign)
                }
            }
        } catch (e: RejectedExecutionException) {
            recognitionBusy.set(false)
        }
    }

    private fun setTranslationState(state: TranslationState) {
        translationState = state
        when (state) {
            TranslationState.IDLE -> translateButton.setContent("Rozpocznij tłumaczenie", Icons.trScan, iconFirst = true)
            TranslationState.LIVE -> translateButton.setContent("Zatrzymaj tłumaczenie", Icons.trScan, iconFirst = true)
        }
        statusBadgeText.text = when (state) {
            TranslationState.IDLE -> "Gotowy"
            TranslationState.LIVE -> "Na żywo"
        }
        renderTranscript()
    }

    private fun showRecognizedSign(prediction: SignPrediction) {
        if (prediction.gloss == PjmSignClassifier.BLANK_GLOSS || prediction.gloss !in supportedGlosses) return
        transcript.add(prediction.gloss)
        confidenceText.text = "${(prediction.confidence * 100).roundToInt()}%"
        confidenceBar.fraction = prediction.confidence
        renderTranscript()
    }

    private fun clearTranscript() {
        transcript.clear()
        confidenceText.text = "—"
        confidenceBar.fraction = 0f
        renderTranscript()
    }

    private fun renderTranscript() {
        resultText.text = when {
            transcript.isNotEmpty() -> displayGloss(transcript.joinToString(" "))
            translationState == TranslationState.LIVE -> "Migaj, tekst pojawi się tutaj…"
            else -> "Rozpocznij tłumaczenie, aby zobaczyć wynik"
        }
        clearButton.visibility = if (transcript.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun displayGloss(gloss: String): String {
        val polish = Locale.forLanguageTag("pl")
        return gloss.replace('-', ' ').lowercase(polish).replaceFirstChar { it.titlecase(polish) }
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
                toast("Wymagany dostęp do kamery do działania tłumacza", long = true)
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
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()

        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
            processImageProxy(imageProxy)
        }

        imageAnalysis = analysis

        try {
            provider.bindToLifecycle(this, cameraSelector, preview, analysis)
        } catch (e: Throwable) {
            e.printStackTrace()
            toast("Błąd uruchamiania kamery: ${e.localizedMessage}")
        }
    }

    /**
     * Potok dwóch etapów: wątek kamery konwertuje klatkę N+1, a w tym czasie [detectionExecutor]
     * liczy szkielet klatki N. Przed oddaniem nowej klatki czekamy na koniec poprzedniej,
     * więc w MediaPipe jest zawsze najwyżej jedna klatka, a CameraX odrzuca nadmiarowe.
     */
    @OptIn(ExperimentalGetImage::class)
    private fun processImageProxy(imageProxy: ImageProxy) {
        TranslatorPerf.cameraFrame()
        val started = SystemClock.uptimeMillis()
        var imageClosed = false
        try {
            val extractor = landmarkExtractor ?: return
            performanceHint.start(intArrayOf(android.os.Process.myTid(), detectionThreadId) + extractor.threadIds)

            val bitmap = imageProxy.toBitmap()
            val matrix = Matrix().apply { postRotate(imageProxy.imageInfo.rotationDegrees.toFloat()) }
            val uprightBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            val frameTimestampMs = SystemClock.uptimeMillis()
            TranslatorPerf.conversion(frameTimestampMs - started)
            // Klatka jest już skopiowana do Bitmapy, więc CameraX może od razu przygotować następną
            imageProxy.close()
            imageClosed = true

            waitForPendingDetection()
            skeletonOverlayView.setImageInfo(
                uprightBitmap.width,
                uprightBitmap.height,
                mirror = cameraSelector == CameraSelector.DEFAULT_FRONT_CAMERA
            )
            pendingDetection = detectionExecutor.submit {
                val skeleton = extractor.detect(uprightBitmap, frameTimestampMs) ?: return@submit
                skeletonOverlayView.setSkeleton(skeleton)
                liveWindow?.add(skeleton.timestampMs, skeleton.toModelFrame())?.let(::recognize)
            }
        } catch (e: RejectedExecutionException) {
            // ekran jest zamykany
        } catch (e: Throwable) {
            e.printStackTrace()
        } finally {
            if (!imageClosed) imageProxy.close()
            performanceHint.reportFrame(SystemClock.uptimeMillis() - started)
        }
    }

    private fun waitForPendingDetection() {
        try {
            pendingDetection?.get()
        } catch (e: ExecutionException) {
            e.cause?.printStackTrace()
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

    override fun onStop() {
        super.onStop()
        if (translationState == TranslationState.LIVE) stopLiveTranslation()
    }

    override fun onDestroy() {
        super.onDestroy()
        liveWindow = null
        cameraProvider?.unbindAll()
        cameraExecutor.shutdown()
        cameraExecutor.awaitTermination(500, TimeUnit.MILLISECONDS)
        detectionExecutor.shutdown()
        detectionExecutor.awaitTermination(500, TimeUnit.MILLISECONDS)
        performanceHint.close()
        landmarkExtractor?.close()
        recognitionExecutor.shutdown()
        recognitionExecutor.awaitTermination(2, TimeUnit.SECONDS)
        signClassifier?.close()
    }

    private fun dpToPx(context: Context, dp: Int): Int {
        return (dp * context.resources.displayMetrics.density).toInt()
    }

    private inner class SkeletonOverlayView(context: Context) : View(context) {

        @Volatile private var pose: List<NormalizedLandmark> = emptyList()
        @Volatile private var face: List<NormalizedLandmark> = emptyList()
        @Volatile private var hands: List<List<NormalizedLandmark>> = emptyList()

        @Volatile private var imageWidth = 0
        @Volatile private var imageHeight = 0
        @Volatile private var mirror = false

        private var scale = 1f
        private var offsetX = 0f
        private var offsetY = 0f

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
            strokeWidth = dpToPx(context, 3).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val handJointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00E676")
            style = Paint.Style.FILL
        }

        private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Palette.accentStrong
            style = Paint.Style.STROKE
            strokeWidth = dpToPx(context, 4).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        fun setImageInfo(width: Int, height: Int, mirror: Boolean) {
            imageWidth = width
            imageHeight = height
            this.mirror = mirror
        }

        fun setSkeleton(skeleton: PjmSkeleton) {
            pose = skeleton.pose
            face = skeleton.face
            hands = listOf(skeleton.leftHand, skeleton.rightHand).filter { it.isNotEmpty() }
            postInvalidate()
        }

        private fun px(lm: NormalizedLandmark): Float {
            val x = if (mirror) 1f - lm.x() else lm.x()
            return x * imageWidth * scale + offsetX
        }

        private fun py(lm: NormalizedLandmark): Float = lm.y() * imageHeight * scale + offsetY

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            TranslatorPerf.overlayDraw()

            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return

            drawCornerBrackets(canvas, w, h)

            if (imageWidth <= 0 || imageHeight <= 0) return
            scale = maxOf(w / imageWidth, h / imageHeight)
            offsetX = (w - imageWidth * scale) / 2f
            offsetY = (h - imageHeight * scale) / 2f

            val pose = pose
            if (pose.size >= PjmLandmarks.POSE_LEN) drawPoseSkeleton(canvas, pose)

            val face = face
            if (face.size >= PjmLandmarks.FACE_LEN) drawFacePoints(canvas, face)

            hands.forEach { hand ->
                if (hand.size >= PjmLandmarks.LH_LEN) drawHandSkeleton(canvas, hand)
            }
        }

        private fun drawCornerBrackets(canvas: Canvas, w: Float, h: Float) {
            val inset = dpToPx(context, 28).toFloat()
            val cornerLen = dpToPx(context, 40).toFloat()
            val radius = dpToPx(context, 12).toFloat()

            val left = inset
            val top = inset
            val right = w - inset
            val bottom = h - inset

            val pathTL = Path().apply {
                moveTo(left, top + cornerLen)
                lineTo(left, top + radius)
                quadTo(left, top, left + radius, top)
                lineTo(left + cornerLen, top)
            }
            canvas.drawPath(pathTL, bracketPaint)

            val pathTR = Path().apply {
                moveTo(right - cornerLen, top)
                lineTo(right - radius, top)
                quadTo(right, top, right, top + radius)
                lineTo(right, top + cornerLen)
            }
            canvas.drawPath(pathTR, bracketPaint)

            val pathBL = Path().apply {
                moveTo(left, bottom - cornerLen)
                lineTo(left, bottom - radius)
                quadTo(left, bottom, left + radius, bottom)
                lineTo(left + cornerLen, bottom)
            }
            canvas.drawPath(pathBL, bracketPaint)

            val pathBR = Path().apply {
                moveTo(right, bottom - cornerLen)
                lineTo(right, bottom - radius)
                quadTo(right, bottom, right - radius, bottom)
                lineTo(right - cornerLen, bottom)
            }
            canvas.drawPath(pathBR, bracketPaint)
        }

        private fun drawPoseSkeleton(canvas: Canvas, landmarks: List<NormalizedLandmark>) {
            val poseConnections = listOf(
                Pair(11, 12), Pair(11, 23), Pair(12, 24), Pair(23, 24),
                Pair(11, 13), Pair(13, 15),
                Pair(12, 14), Pair(14, 16),
            )

            for ((startIdx, endIdx) in poseConnections) {
                val p1 = landmarks[startIdx]
                val p2 = landmarks[endIdx]
                canvas.drawLine(px(p1), py(p1), px(p2), py(p2), poseLinePaint)
            }

            val nodeRadius = dpToPx(context, 5).toFloat()
            for (idx in PjmLandmarks.BODY) {
                val landmark = landmarks[idx]
                canvas.drawCircle(px(landmark), py(landmark), nodeRadius, poseJointPaint)
            }
        }

        private fun drawFacePoints(canvas: Canvas, landmarks: List<NormalizedLandmark>) {
            val nodeRadius = dpToPx(context, 2).toFloat()
            for (idx in PjmLandmarks.FACE) {
                canvas.drawCircle(px(landmarks[idx]), py(landmarks[idx]), nodeRadius, poseJointPaint)
            }
            for (idx in PjmLandmarks.MOUTH) {
                canvas.drawCircle(px(landmarks[idx]), py(landmarks[idx]), nodeRadius, handJointPaint)
            }
        }

        private fun drawHandSkeleton(canvas: Canvas, landmarks: List<NormalizedLandmark>) {
            val handConnections = listOf(
                Pair(0, 1), Pair(1, 2), Pair(2, 3), Pair(3, 4),
                Pair(0, 5), Pair(5, 6), Pair(6, 7), Pair(7, 8),
                Pair(0, 9), Pair(9, 10), Pair(10, 11), Pair(11, 12),
                Pair(0, 13), Pair(13, 14), Pair(14, 15), Pair(15, 16),
                Pair(0, 17), Pair(17, 18), Pair(18, 19), Pair(19, 20),
                Pair(5, 9), Pair(9, 13), Pair(13, 17)
            )

            for ((startIdx, endIdx) in handConnections) {
                val p1 = landmarks[startIdx]
                val p2 = landmarks[endIdx]
                canvas.drawLine(px(p1), py(p1), px(p2), py(p2), handLinePaint)
            }

            val nodeRadius = dpToPx(context, 4).toFloat()
            for (idx in PjmLandmarks.HAND) {
                canvas.drawCircle(px(landmarks[idx]), py(landmarks[idx]), nodeRadius, handJointPaint)
            }
        }
    }
}

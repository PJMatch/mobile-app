package com.example.pjm_match

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.VideoView
import com.example.pjm_match.ui.Palette

class SignActivity : BaseActivity() {

    private var videoView: VideoView? = null
    private var videoReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        actionBar?.hide()

        val sign = intent.getStringExtra(EXTRA_SIGN) ?: "Dzień dobry"

        val openFullResults = {
            val intent = Intent(this@SignActivity, SignResultsActivity::class.java).apply {
                putExtra(SignResultsActivity.EXTRA_SIGN_NAME, sign)
                putExtra(SignResultsActivity.EXTRA_SCORE, 88)
                putExtra(SignResultsActivity.EXTRA_STARS, "Bardzo dobry gest!")
                putExtra(SignResultsActivity.EXTRA_TEMPO, "W normie (1.2s · Tempo zbliżone do wzorca)")
                putExtra(SignResultsActivity.EXTRA_FLUENCY, "Wysoka płynność (94% · Brak gwałtownych szarpnięć)")
                putExtra(SignResultsActivity.EXTRA_PRECISION, "Precyzyjne ułożenie dłoni (90% zgodności pozycji)")
            }
            startActivity(intent)
        }

        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Palette.background)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 40)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // 1. Top Bar Navigation
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 24)
        }
        
        val backBtn = TextView(this).apply {
            text = "Wróć"
            textSize = 16f
            setTextColor(Palette.primary)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 32, 0)
            setOnClickListener { finish() }
        }
        topBar.addView(backBtn)
        rootLayout.addView(topBar)

        // 2. Header Title
        val headerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 32)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val stepTextView = TextView(this).apply {
            text = "Krok 1 / 2: Naucz się znaku"
            textSize = 12f
            setTextColor(Palette.accent)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 6)
        }
        
        val signNameTextView = TextView(this).apply {
            text = sign
            textSize = 30f
            setTextColor(Palette.text)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        headerLayout.addView(stepTextView)
        headerLayout.addView(signNameTextView)
        rootLayout.addView(headerLayout)
        
        // 3. Video Instructions Card
        val videoContainer = FrameLayout(this).apply {
            val bgDrawable = GradientDrawable().apply {
                setColor(Palette.surface)
                setStroke(2, Palette.border)
                cornerRadius = 40f
            }
            background = bgDrawable
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                480
            ).apply { bottomMargin = 32 }
        }

        // Nagranie wzorcowe znaku z serwera; napis zakrywa wideo, dopóki się nie załaduje
        val video = VideoView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        }
        videoView = video

        val videoOverlay = TextView(this).apply {
            text = "Ładowanie nagrania…"
            textSize = 14f
            setTextColor(Palette.textSecondary)
            setBackgroundColor(Palette.surface)
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        videoContainer.outlineProvider = ViewOutlineProvider.BACKGROUND
        videoContainer.clipToOutline = true
        videoContainer.addView(video)
        videoContainer.addView(videoOverlay)
        // Dotknięcie nagrania odtwarza je od początku
        videoContainer.setOnClickListener {
            if (videoReady) {
                video.seekTo(0)
                video.start()
            }
        }

        val showUnavailable = { message: String ->
            video.stopPlayback()
            videoReady = false
            videoOverlay.text = message
            videoOverlay.visibility = View.VISIBLE
        }
        SignVideos.videoUrl(sign) { result ->
            if (isDestroyed) return@videoUrl
            val url = when (result) {
                is ApiResult.Failure -> return@videoUrl showUnavailable("Brak połączenia z serwerem")
                is ApiResult.Success -> result.value
                    ?: return@videoUrl showUnavailable("Nagranie tego znaku pojawi się wkrótce")
            }
            video.setOnPreparedListener { player ->
                player.isLooping = true
                videoReady = true
                videoOverlay.visibility = View.GONE
                video.start()
            }
            video.setOnErrorListener { _, _, _ ->
                showUnavailable("Nie udało się odtworzyć nagrania")
                true  // true: bez systemowego okna „Nie można odtworzyć filmu”
            }
            video.setVideoURI(Uri.parse(url))
        }
        rootLayout.addView(videoContainer)

        // 4. Quality Metrics Preview Section
        val metricsHeader = TextView(this).apply {
            text = "Twój Ostatni Wynik i Jakość Gestu:"
            textSize = 18f
            setTextColor(Palette.text)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, 16)
        }
        rootLayout.addView(metricsHeader)

        // Row of Metric Summary Cards
        val metricsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 28 }
        }

        val cardTempo = createClickableMetricCard("Tempo", "1.2s · W normie", Palette.accent, openFullResults)
        cardTempo.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 12 }

        val cardFluency = createClickableMetricCard("Płynność", "94% · Bardzo wysoka", Palette.primary, openFullResults)
        cardFluency.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

        metricsRow.addView(cardTempo)
        metricsRow.addView(cardFluency)
        rootLayout.addView(metricsRow)

        // 5. Main Action Buttons
        val startPracticeButton = Button(this).apply {
            text = "Nagraj znak (Rozpocznij ćwiczenie)"
            textSize = 15f
            setTextColor(Palette.onPrimary)
            isAllCaps = false
            val btnBg = GradientDrawable().apply {
                setColor(Palette.primary)
                cornerRadius = 100f
            }
            background = btnBg
            setPadding(32, 28, 32, 28)
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
            setOnClickListener {
                val intent = Intent(this@SignActivity, MediaPipeDebugActivity::class.java).apply {
                    putExtra(EXTRA_SIGN, sign)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(intent)
            }
        }
        rootLayout.addView(startPracticeButton)

        val fullResultsButton = Button(this).apply {
            text = "Zobacz pełne wyniki"
            textSize = 15f
            setTextColor(Palette.primary)
            isAllCaps = false
            val btnBg = GradientDrawable().apply {
                setColor(Palette.surface)
                setStroke(3, Palette.border)
                cornerRadius = 100f
            }
            background = btnBg
            setPadding(32, 28, 32, 28)
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
            setOnClickListener { openFullResults() }
        }
        rootLayout.addView(fullResultsButton)

        val lessonButton = Button(this).apply {
            text = "Przejdź do Lekcji z tym znakiem"
            textSize = 15f
            setTextColor(Palette.accent)
            isAllCaps = false
            val btnBg = GradientDrawable().apply {
                setColor(Palette.accentTint)
                cornerRadius = 100f
            }
            background = btnBg
            setPadding(32, 28, 32, 28)
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 24 }
            setOnClickListener {
                startActivity(Intent(this@SignActivity, LessonActivity::class.java))
            }
        }
        rootLayout.addView(lessonButton)

        scrollView.addView(rootLayout)
        setContentView(scrollView)
    }

    private fun createClickableMetricCard(
        title: String,
        value: String,
        titleColor: Int,
        onClick: () -> Unit
    ): LinearLayout {
        val cardBg = GradientDrawable().apply {
            setColor(Palette.surface)
            setStroke(2, Palette.border)
            cornerRadius = 32f
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(28, 24, 28, 24)
            setOnClickListener { onClick() }

            val titleView = TextView(this@SignActivity).apply {
                text = title
                textSize = 13f
                setTextColor(titleColor)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val valueView = TextView(this@SignActivity).apply {
                text = value
                textSize = 14f
                setTextColor(Palette.text)
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 4, 0, 0)
            }

            val linkHintView = TextView(this@SignActivity).apply {
                text = "Kliknij"
                textSize = 11f
                setTextColor(Palette.textSecondary)
                setPadding(0, 6, 0, 0)
            }

            addView(titleView)
            addView(valueView)
            addView(linkHintView)
        }
    }

    override fun onPause() {
        super.onPause()
        videoView?.pause()
    }

    companion object {
        const val EXTRA_SIGN = "sign"
    }
}

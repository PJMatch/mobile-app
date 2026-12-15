package com.example.pjm_match

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.example.pjm_match.ui.IconSpec
import com.example.pjm_match.ui.Palette
import com.example.pjm_match.ui.WRAP
import com.example.pjm_match.ui.dp
import com.example.pjm_match.ui.dpf
import com.example.pjm_match.ui.icon
import com.example.pjm_match.ui.withAlpha
import com.example.pjm_match.ui.iconTile
import com.example.pjm_match.ui.horizontal

class StatsActivity : BaseActivity() {

    override val tabRoot = Tab.STATS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        render()
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        scaffold(Tab.STATS) {
            val tagTextView = TextView(this@StatsActivity).apply {
                text = "TWÓJ ROZWÓJ"
                textSize = 11f
                setTextColor(Palette.accent)
                setTypeface(null, android.graphics.Typeface.BOLD)
                letterSpacing = 0.1f
                setPadding(0, 0, 0, 8)
            }

            val titleTextView = TextView(this@StatsActivity).apply {
                text = "Twoje statystyki"
                textSize = 28f
                setTextColor(Palette.text)
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 0, 0, 6)
            }

            val subtitleTextView = TextView(this@StatsActivity).apply {
                text = "Każdy gest ma znaczenie."
                textSize = 13f
                setTextColor(Palette.textSecondary)
                setPadding(0, 0, 0, 32)
            }

            addView(tagTextView)
            addView(titleTextView)
            addView(subtitleTextView)

            val bannerBg = GradientDrawable().apply {
                setColor(Palette.hero)
                cornerRadius = 48f
            }

            val bannerCard = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = bannerBg
                setPadding(48, 40, 48, 40)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 28 }
            }

            val bannerTextContainer = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val bannerSub1 = TextView(this@StatsActivity).apply {
                text = "Twoja aktualna seria"
                textSize = 12f
                setTextColor(Palette.heroSubtext)
            }

            val bannerTitle = TextView(this@StatsActivity).apply {
                text = "${LearningStatistics.streak()} dni z rzędu"
                textSize = 22f
                setTextColor(Palette.onPrimary)
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 4, 0, 4)
            }

            val bannerSub2 = TextView(this@StatsActivity).apply {
                text = "Dni z aktywnością z rzędu"
                textSize = 11f
                setTextColor(Palette.heroSubtext)
            }

            bannerTextContainer.addView(bannerSub1)
            bannerTextContainer.addView(bannerTitle)
            bannerTextContainer.addView(bannerSub2)

            val flameCircleBg = GradientDrawable().apply {
                setColor(Palette.heroIcon)
                cornerRadius = dpf(24)
            }

            val flameIconView = FrameLayout(this@StatsActivity).apply {
                background = flameCircleBg
                layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
                val flameIcon = icon(Icons.startFlame, Palette.accent)
                addView(flameIcon, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
            }

            bannerCard.addView(bannerTextContainer)
            bannerCard.addView(flameIconView)

            addView(bannerCard)

            val statsRow1 = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 16 }
            }

            val card1 = createMetricCard("${LearningStatistics.totalXp()} XP", Icons.startZap, "Łączne doświadczenie", Palette.accent)
            card1.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8 }

            val card2 = createMetricCard("${LearningStatistics.completedCount()}", Icons.profileBook, "Ukończone lekcje", Palette.primary)
            card2.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 8 }

            statsRow1.addView(card1)
            statsRow1.addView(card2)

            val statsRow2 = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 28 }
            }

            val card3 = createMetricCard("${LearningStatistics.minutes()} min", Icons.profileClock, "Czas nauki łącznie", Palette.primary)
            card3.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8 }

            val card4 = createMetricCard(LearningStatistics.accuracy()?.let { "$it%" } ?: "—", Icons.lessonFeedbackCheck, "Poprawne próby", Palette.accent)
            card4.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 8 }

            statsRow2.addView(card3)
            statsRow2.addView(card4)

            addView(statsRow1)
            addView(statsRow2)

            fun cardBg() = GradientDrawable().apply {
                setColor(Palette.surface)
                setStroke(2, Palette.border)
                cornerRadius = 48f
            }

            val chartCard = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = cardBg()
                setPadding(40, 36, 40, 36)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 32 }
            }

            val chartHeaderRow = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 24)
            }

            val chartTitleLayout = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val chartMainTitle = TextView(this@StatsActivity).apply {
                text = "Twój tydzień"
                textSize = 17f
                setTextColor(Palette.text)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val chartSubtitle = TextView(this@StatsActivity).apply {
                text = "Ostatnie 7 dni · kliknij, by powiększyć"
                textSize = 11f
                setTextColor(Palette.textSecondary)
                setPadding(0, 2, 0, 0)
            }

            chartTitleLayout.addView(chartMainTitle)
            chartTitleLayout.addView(chartSubtitle)

            val chartXpText = TextView(this@StatsActivity).apply {
                text = "${(0..6).sumOf { offset -> LearningStatistics.xpOn(java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -offset) }.time) }} XP"
                textSize = 15f
                setTextColor(Palette.accent)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            chartHeaderRow.addView(chartTitleLayout)
            chartHeaderRow.addView(chartXpText)
            chartCard.addView(chartHeaderRow)

            val barGraphLayout = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.BOTTOM
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    200
                )
            }

            val daysData = (6 downTo 0).map { offset ->
                val date = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -offset) }.time
                val label = java.text.SimpleDateFormat("EE", java.util.Locale.forLanguageTag("pl")).format(date)
                label to LearningStatistics.xpOn(date)
            }
            val maxXp = daysData.maxOf { it.second }.coerceAtLeast(1)

            for ((index, day) in daysData.withIndex()) {
                val (dayName, value) = day
                val valueStr = value.toString()
                val ratio = value.toFloat() / maxXp
                val isActive = index == daysData.lastIndex
                val barColumn = LinearLayout(this@StatsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                }

                val valView = TextView(this@StatsActivity).apply {
                    text = valueStr
                    textSize = 10f
                    setTextColor(if (isActive) Palette.text else Palette.textSecondary)
                    gravity = Gravity.CENTER
                    if (isActive) setTypeface(null, android.graphics.Typeface.BOLD)
                    setPadding(0, 0, 0, 8)
                }

                val barBg = GradientDrawable().apply {
                    setColor(if (isActive) Palette.accent else Palette.accentTint)
                    cornerRadius = 16f
                }

                val barView = View(this@StatsActivity).apply {
                    background = barBg
                    layoutParams = LinearLayout.LayoutParams(40, (110 * ratio).toInt())
                }

                val labelView = TextView(this@StatsActivity).apply {
                    text = dayName
                    textSize = 11f
                    setTextColor(if (isActive) Palette.text else Palette.textSecondary)
                    gravity = Gravity.CENTER
                    if (isActive) setTypeface(null, android.graphics.Typeface.BOLD)
                    setPadding(0, 8, 0, 0)
                }

                barColumn.addView(valView)
                barColumn.addView(barView)
                barColumn.addView(labelView)
                barGraphLayout.addView(barColumn)
            }

            chartCard.addView(barGraphLayout)
            addView(chartCard)

            val openBarChartFullScreen = {
                startActivity(Intent(this@StatsActivity, BarChartFullScreenActivity::class.java))
            }

            chartHeaderRow.setOnClickListener { openBarChartFullScreen() }
            chartCard.setOnClickListener { openBarChartFullScreen() }

            val radarHeaderLayout = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 16)
            }

            val radarTitleLayout = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val radarTitle = TextView(this@StatsActivity).apply {
                text = "Analiza techniki"
                textSize = 18f
                setTextColor(Palette.text)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            val radarDateRange = TextView(this@StatsActivity).apply {
                text = "Dzisiaj (kliknij, by powiększyć i zobaczyć szczegóły znaków)"
                textSize = 13f
                setTextColor(Palette.accent)
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 4, 0, 0)
            }

            radarTitleLayout.addView(radarTitle)
            radarTitleLayout.addView(radarDateRange)

            radarHeaderLayout.addView(radarTitleLayout)
            addView(radarHeaderLayout)

            val radarCard = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = cardBg()
                setPadding(20, 40, 20, 40)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 32 }
            }

            val radarChartView = RadarChartView(this@StatsActivity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (280 * resources.displayMetrics.density).toInt()
                )
            }

            radarChartView.dataPoints = LearningStatistics.technique(java.util.Date(), java.util.Date()) ?: FloatArray(5)
            if (LearningStatistics.technique(java.util.Date(), java.util.Date()) == null) {
                radarCard.addView(TextView(this@StatsActivity).apply { text = "Brak danych o technice"; gravity = Gravity.CENTER; setTextColor(Palette.textSecondary) })
            }
            radarCard.addView(radarChartView)
            addView(radarCard)

            val openRadarFullScreen = {
                startActivity(Intent(this@StatsActivity, RadarChartFullScreenActivity::class.java))
            }

            radarHeaderLayout.setOnClickListener { openRadarFullScreen() }
            radarCard.setOnClickListener { openRadarFullScreen() }

            val topicsHeaderLayout = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 16)
            }

            val topicsTitle = TextView(this@StatsActivity).apply {
                text = "Twoje tematy"
                textSize = 18f
                setTextColor(Palette.text)
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val topicsCount = TextView(this@StatsActivity).apply {
                text = "${LearningStatistics.completedCount()} / ${Curriculum.categories.size} lekcji"
                textSize = 13f
                setTextColor(Palette.accent)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            topicsHeaderLayout.addView(topicsTitle)
            topicsHeaderLayout.addView(topicsCount)
            addView(topicsHeaderLayout)

            val topicsCard = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = cardBg()
                setPadding(40, 32, 40, 32)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 32 }
            }

            val topics = Curriculum.nextTopics.map { topic ->
                val name = topic.title
                val total = topic.lessonCount
                val completed = LearningStatistics.completedIn(name).coerceAtMost(total)
                name to ("$completed / $total" to completed.toFloat() / total)
            }

            for ((index, topic) in topics.withIndex()) {
                val (name, progInfo) = topic
                val (countText, fillRatio) = progInfo

                val itemLayout = LinearLayout(this@StatsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, if (index == 0) 0 else 18, 0, 18)
                }

                val topRow = LinearLayout(this@StatsActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 0, 0, 8)
                }

                val nameView = TextView(this@StatsActivity).apply {
                    text = name
                    textSize = 13f
                    setTextColor(Palette.text)
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val countView = TextView(this@StatsActivity).apply {
                    text = countText
                    textSize = 12f
                    setTextColor(Palette.textSecondary)
                }

                topRow.addView(nameView)
                topRow.addView(countView)

                val trackBg = GradientDrawable().apply {
                    setColor(Palette.tint)
                    cornerRadius = 8f
                }

                val trackLayout = LinearLayout(this@StatsActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = trackBg
                    weightSum = 1f
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        12
                    )
                }

                if (fillRatio > 0f) {
                    val fillBg = GradientDrawable().apply {
                        setColor(Palette.primary)
                        cornerRadius = 8f
                    }
                    val fillView = View(this@StatsActivity).apply {
                        background = fillBg
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            fillRatio
                        )
                    }
                    trackLayout.addView(fillView)
                }

                itemLayout.addView(topRow)
                itemLayout.addView(trackLayout)
                topicsCard.addView(itemLayout)

                if (index < topics.size - 1) {
                    val divider = View(this@StatsActivity).apply {
                        setBackgroundColor(Palette.border)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            1
                        )
                    }
                    topicsCard.addView(divider)
                }
            }

            addView(topicsCard)

            val badgesHeaderLayout = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, 16)
            }

            val badgesTitle = TextView(this@StatsActivity).apply {
                text = "Małe powody do dumy"
                textSize = 18f
                setTextColor(Palette.text)
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val badgesCount = TextView(this@StatsActivity).apply {
                text = Achievements.countLabel
                textSize = 13f
                setTextColor(Palette.accent)
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            badgesHeaderLayout.addView(badgesTitle)
            badgesHeaderLayout.addView(horizontal {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (48 * resources.displayMetrics.density).toInt()
                val padding = (8 * resources.displayMetrics.density).toInt()
                setPadding(padding, 0, padding, 0)
                contentDescription = "Zobacz wszystkie osiągnięcia, zdobyte ${Achievements.countLabel}"
                addView(badgesCount)
                addView(icon(Icons.startArrowUpRight, Palette.accent).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        (20 * resources.displayMetrics.density).toInt(),
                        (20 * resources.displayMetrics.density).toInt(),
                    ).apply { marginStart = padding }
                })
                setOnClickListener {
                    startActivity(Intent(this@StatsActivity, AchievementsActivity::class.java))
                }
            })
            addView(badgesHeaderLayout)

            val badgesRow = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 24 }
            }

            Achievements.all.take(3).forEach { achievement ->
                val badge = createBadgeItem(
                    if (achievement.isUnlocked) achievement.icon else Icons.pathLock,
                    if (achievement.isUnlocked) Palette.primary else Palette.textMuted,
                    achievement.title,
                    Palette.tint,
                    if (achievement.isUnlocked) Palette.text else Palette.textMuted,
                    achievement.isUnlocked,
                )
                badge.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                badgesRow.addView(badge)
            }

            addView(badgesRow)
        }
    }

    private fun createMetricCard(value: String, iconSpec: IconSpec, label: String, iconColor: Int): LinearLayout {
        val cardBg = GradientDrawable().apply {
            setColor(Palette.surface)
            setStroke(2, Palette.border)
            cornerRadius = 36f
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(32, 28, 32, 28)

            val topRow = LinearLayout(this@StatsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val valueView = TextView(this@StatsActivity).apply {
                text = value
                textSize = 20f
                setTextColor(Palette.text)
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val iconView = icon(iconSpec, iconColor)

            topRow.addView(valueView)
            topRow.addView(iconView)

            val labelView = TextView(this@StatsActivity).apply {
                text = label
                textSize = 11f
                setTextColor(Palette.textSecondary)
                setPadding(0, 8, 0, 0)
            }

            addView(topRow)
            addView(labelView)
        }
    }

    private fun createBadgeItem(iconSpec: IconSpec, iconColorInt: Int, title: String, circleBgInt: Int, textColorInt: Int, isUnlocked: Boolean): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(8, 8, 8, 8)
            if (!isUnlocked) alpha = 0.55f

            val circleBg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(circleBgInt)
            }

            val iconTile = FrameLayout(this@StatsActivity).apply {
                background = circleBg
                layoutParams = LinearLayout.LayoutParams(dp(50), dp(50))
                val iconView = icon(iconSpec, iconColorInt)
                addView(iconView, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
            }

            val titleView = TextView(this@StatsActivity).apply {
                text = title
                textSize = 12f
                setTextColor(textColorInt)
                gravity = Gravity.CENTER
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 10, 0, 2)
            }

            addView(iconTile)
            addView(titleView)
        }
    }
}

class RadarChartView(context: android.content.Context) : View(context) {
    var dataPoints: FloatArray = FloatArray(5)
        set(value) {
            field = value
            invalidate()
        }

    private val labels = arrayOf("Trajektoria\nruchu", "Płynność", "Prędkość", "Orientacja\ndłoni", "Ułożenie\npalców")

    private val path = Path()
    private val dataPath = Path()

    private val density = context.resources.displayMetrics.density

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }

    private val dataPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val dataStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10f * density
        textAlign = Paint.Align.CENTER
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        gridPaint.color = Palette.border
        dataPaint.color = Palette.primary.withAlpha(0.3f)
        dataStrokePaint.color = Palette.primary
        textPaint.color = Palette.textSecondary

        val cx = width / 2f
        val cy = height / 2f
        val radius = (Math.min(width, height) / 2f) * 0.65f

        val numPoints = 5
        val angleStep = Math.PI * 2 / numPoints

        for (step in 1..4) {
            val r = radius * (step / 4f)
            path.reset()
            for (i in 0 until numPoints) {
                val angle = i * angleStep - Math.PI / 2
                val x = cx + Math.cos(angle).toFloat() * r
                val y = cy + Math.sin(angle).toFloat() * r
                if (i == 0) path.moveTo(x, y)
                else path.lineTo(x, y)
            }
            path.close()
            canvas.drawPath(path, gridPaint)
        }

        for (i in 0 until numPoints) {
            val angle = i * angleStep - Math.PI / 2
            val x = cx + Math.cos(angle).toFloat() * radius
            val y = cy + Math.sin(angle).toFloat() * radius
            canvas.drawLine(cx, cy, x, y, gridPaint)

            val textR = radius * 1.35f
            val tx = cx + Math.cos(angle).toFloat() * textR
            val ty = cy + Math.sin(angle).toFloat() * textR
            val lines = labels[i].split("\n")
            var textY = ty - (lines.size - 1) * textPaint.textSize / 2
            for (line in lines) {
                canvas.drawText(line, tx, textY + textPaint.textSize / 3, textPaint)
                textY += textPaint.textSize + 2f * density
            }
        }

        dataPath.reset()
        for (i in 0 until numPoints) {
            val angle = i * angleStep - Math.PI / 2
            val value = dataPoints.getOrElse(i) { 0f }.coerceIn(0f, 1f)
            val x = cx + Math.cos(angle).toFloat() * radius * value
            val y = cy + Math.sin(angle).toFloat() * radius * value
            if (i == 0) dataPath.moveTo(x, y)
            else dataPath.lineTo(x, y)
        }
        dataPath.close()
        canvas.drawPath(dataPath, dataPaint)
        canvas.drawPath(dataPath, dataStrokePaint)
    }
}

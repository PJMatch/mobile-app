package com.example.pjm_match

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.example.pjm_match.ui.LearningPathLayout
import com.example.pjm_match.ui.LearningPathLayout.Side
import com.example.pjm_match.ui.LearningPathLayout.Slot
import com.example.pjm_match.ui.MATCH
import com.example.pjm_match.ui.Palette
import com.example.pjm_match.ui.WRAP
import com.example.pjm_match.ui.dp
import com.example.pjm_match.ui.horizontal
import com.example.pjm_match.ui.icon
import com.example.pjm_match.ui.iconTile
import com.example.pjm_match.ui.label
import com.example.pjm_match.ui.onTap
import com.example.pjm_match.ui.oval
import com.example.pjm_match.ui.pad
import com.example.pjm_match.ui.place
import com.example.pjm_match.ui.roundedRect
import com.example.pjm_match.ui.vertical

class LearningPathActivity : BaseActivity() {

    override val tabRoot = Tab.LEARN

    private var isPathExpanded = false
    private lateinit var pathContainer: LinearLayout

    private var categoryOffset = 0
    private lateinit var categoriesContainer: LinearLayout

    private val slots = listOf(
        Slot(0.18f, 36, 44, Side.RIGHT),
        Slot(0.82f, 156, 44, Side.LEFT),
        Slot(0.18f, 276, 56, Side.RIGHT),
        Slot(0.82f, 396, 44, Side.LEFT),
        Slot(0.18f, 516, 44, Side.RIGHT),
        Slot(0.82f, 636, 44, Side.LEFT),
        Slot(0.18f, 756, 44, Side.RIGHT),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        scaffold(Tab.LEARN) {
            place(horizontal {
                gravity = Gravity.TOP
                place(vertical {
                    place(eyebrow("Polski język migowy", Palette.primary))
                    place(screenTitle("Gest po geście"), top = 6)
                }, 0, WRAP, 1f)
                place(pill("${LearningStatistics.streak()} dni", Palette.accent, Palette.accentTint, Icons.pathFlame), WRAP, WRAP, top = 18)
            })
            place(topicCard(), top = 24)
            place(sectionTitle("Ścieżka nauki"), top = 24, bottom = 10)
            pathContainer = place(vertical(), MATCH, WRAP)
            renderPathSection()
            place(cameraTrainingCard(), top = 28)
            place(sectionTitle("Odkrywaj dalej"), top = 28, bottom = 10)
            categoriesContainer = place(vertical(), MATCH, WRAP)
            renderCategoriesSection()
        }
    }

    private fun renderPathSection() {
        pathContainer.removeAllViews()
        val visibleLessons = if (isPathExpanded) Curriculum.pathLessons else Curriculum.pathLessons.take(4)
        val visibleSlots = if (isPathExpanded) slots else slots.take(4)

        val pathLayout = LearningPathLayout(this).apply {
            visibleLessons.forEachIndexed { index, lesson ->
                val slot = visibleSlots[index]
                addStep(slot, pathNode(lesson), pathLabel(lesson, slot.side), lesson.status != LessonStatus.LOCKED)
            }
        }
        pathContainer.place(pathLayout)

        if (!isPathExpanded) {
            val btn = ActionButton(this, Palette.onPrimary).apply {
                background = roundedRect(Palette.primary, 18)
                setContent("Dalsza ścieżka", Icons.pathArrowRight)
                isClickable = true
                isFocusable = true
                onTap(18, Palette.ripple) {
                    post {
                        isPathExpanded = true
                        renderPathSection()
                    }
                }
            }
            pathContainer.place(btn, MATCH, 52, top = 20)
        } else {
            val btn = ActionButton(this, Palette.text).apply {
                background = roundedRect(Palette.surface, 18, Palette.border, 1)
                setContent("Zwiń ścieżkę", Icons.lessonClose)
                isClickable = true
                isFocusable = true
                onTap(18, Palette.ripple) {
                    post {
                        isPathExpanded = false
                        renderPathSection()
                    }
                }
            }
            pathContainer.place(btn, MATCH, 52, top = 20)
        }
    }

    private fun renderCategoriesSection() {
        categoriesContainer.removeAllViews()

        val allTopics = Curriculum.nextTopics
        val maxOffset = (allTopics.size - 4).coerceAtLeast(0)
        categoryOffset = categoryOffset.coerceIn(0, maxOffset)

        val visibleTopics = allTopics.subList(categoryOffset, (categoryOffset + 4).coerceAtMost(allTopics.size))

        val controlsBar = horizontal {
            gravity = Gravity.CENTER_VERTICAL
            pad(0, 0, 0, 10)

            place(label("Kategorie ${categoryOffset + 1}–${categoryOffset + visibleTopics.size} z ${allTopics.size}", 13.5f, Palette.textSecondary, 700), 0, WRAP, 1f)

            val btnUp = horizontal {
                background = roundedRect(if (categoryOffset > 0) Palette.tint else Palette.surface, 12, Palette.border, 1)
                pad(12, 6)
                place(label("Góra", 12.5f, if (categoryOffset > 0) Palette.primary else Palette.textSecondary, 700))
                if (categoryOffset > 0) {
                    onTap(10, Palette.ripple) {
                        categoryOffset--
                        renderCategoriesSection()
                    }
                }
            }
            place(btnUp, WRAP, WRAP, end = 8)

            val btnDown = horizontal {
                background = roundedRect(if (categoryOffset < maxOffset) Palette.tint else Palette.surface, 12, Palette.border, 1)
                pad(12, 6)
                place(label("Dół", 12.5f, if (categoryOffset < maxOffset) Palette.primary else Palette.textSecondary, 700))
                if (categoryOffset < maxOffset) {
                    onTap(10, Palette.ripple) {
                        categoryOffset++
                        renderCategoriesSection()
                    }
                }
            }
            place(btnDown, WRAP, WRAP)
        }
        categoriesContainer.place(controlsBar)

        visibleTopics.forEach { topic ->
            categoriesContainer.place(topicRow(topic), bottom = 12)
        }
    }

    private fun topicCard(): LinearLayout = card(background = Palette.tint, border = Palette.tint) {
        val topic = Curriculum.currentTopic
        val completed = LearningStatistics.completedIn(topic.title).coerceAtMost(topic.lessonCount)
        place(horizontal {
            place(icon(topic.icon, Palette.primary), WRAP, WRAP, end = 16)
            place(vertical {
                place(eyebrow(Curriculum.currentTopicLabel, Palette.primary))
                place(label(topic.title, 28f, Palette.text, 800), top = 2)
            }, 0, WRAP, 1f)
            place(label("${LearningStatistics.completedIn(topic.title).coerceAtMost(topic.lessonCount)} / ${topic.lessonCount}", 17f, Palette.primary, 700), WRAP, WRAP)
        })
        place(progressBar(completed.toFloat() / topic.lessonCount, track = Palette.surface), MATCH, 10, top = 18)
    }

    private fun pathNode(lesson: PathLesson): View = FrameLayout(this).apply {
        contentDescription = lesson.title
        when (lesson.status) {
            LessonStatus.DONE -> {
                background = oval(Palette.primary)
                place(icon(Icons.pathCheck, Palette.onPrimary), WRAP, WRAP, gravity = Gravity.CENTER)
                onTap(100, Palette.ripple) { openLesson(lesson.categoryName) }
            }
            LessonStatus.CURRENT -> {
                background = oval(Palette.tint, Palette.primary, 2)
                place(icon(Icons.pathPlay, Palette.primary), WRAP, WRAP, gravity = Gravity.CENTER, start = 3)
                onTap(100, Palette.ripple) { openLesson(lesson.categoryName) }
            }
            LessonStatus.LOCKED -> {
                background = oval(Palette.locked)
                place(icon(Icons.pathLock, Palette.textSecondary), WRAP, WRAP, gravity = Gravity.CENTER)
                onTap(100, Palette.ripple) { openLesson(lesson.categoryName) }
            }
        }
    }

    private fun pathLabel(lesson: PathLesson, side: Side): View = vertical {
        val locked = lesson.status == LessonStatus.LOCKED
        val current = lesson.status == LessonStatus.CURRENT
        val alignGravity = if (side == Side.LEFT) Gravity.END else Gravity.START

        val titleColor = when {
            locked -> Palette.textSecondary
            current -> Palette.primary
            else -> Palette.text
        }
        place(label(lesson.title, 17f, titleColor, 700) {
            gravity = alignGravity
            maxLines = 2
        }, WRAP, WRAP)

        val subtitleColor = if (lesson.status == LessonStatus.DONE) Palette.primary else Palette.textSecondary
        place(label(lesson.subtitle, 13f, subtitleColor, 500) {
            gravity = alignGravity
        }, WRAP, WRAP, top = 2)

        val actionText = when {
            current -> "Kontynuuj →"
            !locked -> "Ćwicz →"
            else -> "Zablokowana"
        }
        val actionColor = if (locked) Palette.textSecondary else Palette.primary
        place(label(actionText, 13.5f, actionColor, 700) {
            gravity = alignGravity
            pad(0, 2)
            onTap(8, Palette.ripple) { openLesson(lesson.categoryName) }
        }, WRAP, WRAP, top = 3)
    }

    private fun topicRow(topic: Topic): LinearLayout = horizontal {
        background = roundedRect(Palette.surface, 20, Palette.border, 1)
        pad(18, 16)
        place(iconTile(topic.icon, Palette.primary, Palette.tint, radiusDp = 14), 52, 52)
        place(vertical {
            place(label(topic.title, 19f, Palette.text, 700))
            place(label("${LearningStatistics.completedIn(topic.title).coerceAtMost(topic.lessonCount)} / ${topic.lessonCount} lekcji · ${topic.availability}", 13.5f, Palette.textSecondary, 600), top = 3)
        }, 0, WRAP, 1f, start = 16, end = 12)
        val trailing = if (topic.unlocked) icon(Icons.pathArrowRight, Palette.primary) else icon(Icons.pathLockSmall, Palette.textSecondary)
        place(trailing, WRAP, WRAP)
        onTap(20, Palette.ripple) {
            openLesson(topic.title)
        }
    }

    private fun cameraTrainingCard(): LinearLayout = card(background = Palette.tint, border = Palette.primary) {
        place(horizontal {
            place(iconTile(Icons.trCamera, Palette.primary, Palette.surface, radiusDp = 16), 52, 52)
            place(vertical {
                place(eyebrow("TRENING Z KAMERĄ · MEDIAPIPE", Palette.primary))
                place(label("Praktyczny Trening z Kamerą", 20f, Palette.text, 800), top = 2)
                place(label("Przejdź do wyboru znaku i przećwicz gest z detekcją kamery w czasie rzeczywistym.", 13.5f, Palette.textSecondary, 500), top = 4)
            }, 0, WRAP, 1f, start = 16)
        })

        place(ActionButton(this@LearningPathActivity, Palette.onPrimary).apply {
            background = roundedRect(Palette.primary, 18)
            setContent("Ćwicz znak z kamerą", Icons.pathPlay)
            onTap(18, Palette.ripple) {
                startActivity(Intent(this@LearningPathActivity, SignSelectionActivity::class.java))
            }
        }, MATCH, 52, top = 18)
    }

    private fun openLesson(categoryName: String? = null) {
        val category = categoryName ?: Curriculum.currentLesson.categoryName
        if (Curriculum.pathLessons.first { it.categoryName == category }.status == LessonStatus.LOCKED) {
            toast("Najpierw ukończ poprzednią lekcję")
            return
        }
        val intent = Intent(this, LessonActivity::class.java).apply {
            putExtra("EXTRA_CATEGORY", category)
        }
        startActivity(intent)
    }

}

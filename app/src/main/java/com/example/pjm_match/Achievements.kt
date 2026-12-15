package com.example.pjm_match

import com.example.pjm_match.ui.IconSpec

data class Achievement(
    val id: String,
    val title: String,
    val requirement: String,
    val icon: IconSpec,
    val isUnlocked: Boolean = false,
)

object Achievements {
    private val definitions = listOf(
        Achievement("first_lesson", "Pierwszy krok", "Ukończ pierwszą lekcję.", Icons.pathHand),
        Achievement("seven_day_streak", "7 dni razem", "Ucz się przez 7 kolejnych dni.", Icons.startFlame),
        Achievement("communication", "Mistrz komunikacji", "Ukończ lekcję „Pytania i Komunikacja”.", Icons.pathMessages),
        Achievement("daily_goal", "Mały cel, wielki krok", "Osiągnij dzienny cel XP pierwszy raz.", Icons.startTarget),
        Achievement("family", "Znam rodzinę", "Ukończ lekcję „Rodzina i Osoby”.", Icons.pathUsers),
        Achievement("ten_signs", "Kolekcjoner znaków", "Poprawnie rozpoznaj 10 różnych znaków.", Icons.trSparkles),
        Achievement("five_lessons", "Wytrwały uczeń", "Ukończ 5 różnych lekcji.", Icons.profileBook),
    )

    val all: List<Achievement>
        get() {
            val unlocked = LearningStatistics.unlockedAchievements()
            return definitions.map { it.copy(isUnlocked = it.id in unlocked) }
        }

    val unlockedCount: Int
        get() = all.count { it.isUnlocked }

    val countLabel: String
        get() = "$unlockedCount / ${all.size}"
}

package com.example.pjm_match

import com.example.pjm_match.ui.IconSpec

enum class LessonStatus { DONE, CURRENT, LOCKED }

private fun slug(text: String): String {
    val map = mapOf('ą' to 'a', 'ć' to 'c', 'ę' to 'e', 'ł' to 'l', 'ń' to 'n', 'ó' to 'o', 'ś' to 's', 'ź' to 'z', 'ż' to 'z')
    return text.lowercase().map { map[it] ?: it }.joinToString("").replace(' ', '_').replace("-", "_")
}

data class PathLesson(
    val title: String,
    val categoryName: String,
    val status: LessonStatus,
    val subtitle: String,
)

data class Topic(
    val title: String,
    val icon: IconSpec,
    val lessonCount: Int,
    val completedLessons: Int,
    val availability: String,
    val unlocked: Boolean,
)

data class LessonQuestion(
    val answer: String,
    val options: List<String>,
    val motion: String? = null,
    val explanation: String? = null,
    val videoAsset: String = "signs/${slug(answer)}.mp4",
)

data class WordCategory(
    val name: String,
    val icon: IconSpec,
    val words: List<String>,
)

object Curriculum {
    const val XP_PER_ANSWER = 10

    // Categorized words from slowa.txt
    val categories = listOf(
        WordCategory(
            name = "Rodzina i Osoby",
            icon = Icons.pathUsers,
            words = listOf("Mama", "Tata", "Brat", "Dziadek", "Kolega", "Przyjaciel", "Mężczyzna")
        ),
        WordCategory(
            name = "Czas i Kalendarz",
            icon = Icons.pathHash,
            words = listOf("Czas", "Dzień", "Noc", "Rano", "Dzisiaj", "Wczoraj", "Jutro", "Poniedziałek", "Rok")
        ),
        WordCategory(
            name = "Pytania i Komunikacja",
            icon = Icons.pathMessages,
            words = listOf("Kto", "Gdzie", "Kiedy", "Dlaczego", "Mówić", "Migać")
        ),
        WordCategory(
            name = "Jedzenie i Napoje",
            icon = Icons.pathUtensils,
            words = listOf("Kawa", "Herbata", "Woda", "Gorąca")
        ),
        WordCategory(
            name = "Przedmioty i Miejsca",
            icon = Icons.pathHand,
            words = listOf("Dom", "Szkoła", "Książka", "Telefon", "Klucz", "Pieniądze", "Pomysł")
        ),
        WordCategory(
            name = "Czynności i Stany",
            icon = Icons.pathHand,
            words = listOf("Myśleć", "Czekać", "Uczyć się", "Kupić", "Wiedzieć", "Mieć", "Musieć", "Lubić", "Kochać", "Spać", "Nie chcę", "Chory", "Zmęczony", "Wesoły")
        ),
        WordCategory(
            name = "Określenia i Inne",
            icon = Icons.pathHand,
            words = listOf("Duży", "Mały", "Nowy", "Stary", "Ważny", "Dużo", "Bardzo", "Dla ciebie", "Urodziny", "Zawsze", "Często")
        )
    )

    fun generateQuestionForWord(answer: String, categoryWords: List<String>): LessonQuestion {
        val distractors = categoryWords.filter { it != answer }.shuffled()
        val options = (listOf(answer) + distractors.take(3)).shuffled()
        return LessonQuestion(
            answer = answer,
            options = options,
            videoAsset = "signs/${slug(answer)}.mp4"
        )
    }

    fun getQuestionsForCategory(categoryName: String?): List<LessonQuestion> {
        if (categoryName.isNullOrBlank()) return lessonQuestions
        val category = categories.firstOrNull { it.name.equals(categoryName, ignoreCase = true) }
            ?: return lessonQuestions
        return category.words.map { generateQuestionForWord(it, category.words) }
    }

    val allQuestions: List<LessonQuestion> by lazy {
        categories.flatMap { cat ->
            cat.words.map { word -> generateQuestionForWord(word, cat.words) }
        }
    }

    val currentTopic = Topic(
        title = "Pytania i Komunikacja",
        icon = Icons.pathMessages,
        lessonCount = 6,
        completedLessons = 4,
        availability = "",
        unlocked = true,
    )

    val currentTopicLabel = "TEMAT 03 · KOMUNIKACJA"

    val pathLessons = listOf(
        PathLesson("Rodzina i Osoby", "Rodzina i Osoby", LessonStatus.DONE, "Ukończono · 7 słów"),
        PathLesson("Czas i Kalendarz", "Czas i Kalendarz", LessonStatus.DONE, "Ukończono · 9 słów"),
        PathLesson("Pytania i Komunikacja", "Pytania i Komunikacja", LessonStatus.CURRENT, "Lekcja 3 · 4 / 6 pytań"),
        PathLesson("Jedzenie i Napoje", "Jedzenie i Napoje", LessonStatus.LOCKED, "4 słowa do odblokowania"),
        PathLesson("Przedmioty i Miejsca", "Przedmioty i Miejsca", LessonStatus.LOCKED, "7 słów do odblokowania"),
        PathLesson("Czynności i Stany", "Czynności i Stany", LessonStatus.LOCKED, "14 słów do odblokowania"),
        PathLesson("Określenia i Inne", "Określenia i Inne", LessonStatus.LOCKED, "13 słów do odblokowania"),
    )

    val currentLesson: PathLesson
        get() = pathLessons.first { it.status == LessonStatus.CURRENT }

    val currentLessonNumber: Int
        get() = pathLessons.indexOf(currentLesson) + 1

    val nextTopics = categories.map { cat ->
        Topic(cat.name, cat.icon, (cat.words.size + 4) / 5, 0, "${cat.words.size} słów", true)
    }

    private val politeWords = listOf("Dzień dobry", "Cześć", "Dziękuję", "Do widzenia", "Proszę", "Przepraszam")

    val lessonQuestions = listOf(
        question("Proszę", listOf("Proszę", "Przepraszam", "Cześć", "Dziękuję")),
        question("Przepraszam", listOf("Do widzenia", "Przepraszam", "Proszę", "Dzień dobry")),
        question("Cześć", listOf("Cześć", "Dziękuję", "Do widzenia", "Przepraszam")),
        question(
            "Dziękuję",
            listOf("Dzień dobry", "Cześć", "Dziękuję", "Do widzenia"),
            motion = "Od brody → do przodu",
            explanation = "Dłoń odsuwa się od brody do przodu.",
        ),
        question("Do widzenia", listOf("Proszę", "Dzień dobry", "Przepraszam", "Do widzenia")),
    )

    private fun question(
        answer: String,
        options: List<String>,
        motion: String? = null,
        explanation: String? = null,
    ): LessonQuestion {
        return LessonQuestion(answer, options, motion, explanation, "signs/${slug(answer)}.mp4")
    }

    private fun slug(text: String): String {
        val map = mapOf('ą' to 'a', 'ć' to 'c', 'ę' to 'e', 'ł' to 'l', 'ń' to 'n', 'ó' to 'o', 'ś' to 's', 'ź' to 'z', 'ż' to 'z')
        return text.lowercase().map { map[it] ?: it }.joinToString("").replace(' ', '_').replace("-", "_")
    }
}


object LearnerStats {
    const val greetingName = "Aniu"
    const val initial = "A"
    const val streakDays = 7
    const val totalXp = 240
    const val todayXp = 40
    const val dailyGoalXp = 50
}

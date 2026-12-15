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

    fun lessonId(categoryName: String) = "category_${slug(categoryName)}"

    fun questionId(categoryName: String, answer: String) = "${lessonId(categoryName)}:${slug(answer)}"

    val pathLessons: List<PathLesson>
        get() {
            val firstIncomplete = categories.indexOfFirst { !LearningStatistics.isCompleted(lessonId(it.name)) }
            return categories.mapIndexed { index, category ->
                val done = LearningStatistics.isCompleted(lessonId(category.name))
                val status = when {
                    done -> LessonStatus.DONE
                    index == firstIncomplete -> LessonStatus.CURRENT
                    else -> LessonStatus.LOCKED
                }
                PathLesson(category.name, category.name, status, when (status) {
                    LessonStatus.DONE -> "Ukończono · ${category.words.size} pytań"
                    LessonStatus.CURRENT -> "${category.words.size} pytań"
                    LessonStatus.LOCKED -> "Ukończ poprzednią lekcję"
                })
            }
        }

    val currentLesson: PathLesson
        get() = pathLessons.firstOrNull { it.status == LessonStatus.CURRENT } ?: pathLessons.last()

    val currentLessonNumber: Int
        get() = pathLessons.indexOf(currentLesson) + 1

    val currentTopic: Topic
        get() = nextTopics.first { it.title == currentLesson.categoryName }

    val currentTopicLabel: String
        get() = if (pathLessons.all { it.status == LessonStatus.DONE }) "ŚCIEŻKA UKOŃCZONA"
            else "LEKCJA ${currentLessonNumber} Z ${categories.size}"

    // One category currently corresponds to one complete quiz.
    val nextTopics: List<Topic>
        get() = categories.map { category ->
            val lesson = pathLessons.first { it.categoryName == category.name }
            Topic(category.name, category.icon, 1,
                if (lesson.status == LessonStatus.DONE) 1 else 0,
                "${category.words.size} pytań", lesson.status != LessonStatus.LOCKED)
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



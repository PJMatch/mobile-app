package com.example.pjm_match

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LearningProgressTest {
    @Test
    fun quizResultsUnlockPathAndSurviveAccountReloadWithoutDuplicateXp() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val prefix = "test_progress_${UUID.randomUUID()}_"
        val files = mutableSetOf<String>()
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                files += prefix + name
                return app.getSharedPreferences(prefix + name, mode)
            }
        }
        fun account(id: String) {
            context.getSharedPreferences("pjm_match_session", Context.MODE_PRIVATE)
                .edit().putString("user_id", prefix + id).commit()
            LearningStatistics.initialize(context)
        }
        try {
            account("first")
            assertEquals(0, LearningStatistics.totalXp())
            assertEquals(0, LearningStatistics.completedCount())
            assertEquals(LessonStatus.CURRENT, Curriculum.pathLessons.first().status)
            assertTrue(Curriculum.pathLessons.drop(1).all { it.status == LessonStatus.LOCKED })
            assertEquals(7, Curriculum.nextTopics.sumOf { it.lessonCount })

            val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.time
            val today = Calendar.getInstance().time
            assertEquals(15, LearningStatistics.recordAttempt(true, 0, 60_000, date = yesterday, eventId = "answer1"))
            assertEquals(0, LearningStatistics.recordAttempt(false, 0, 60_000, date = today, eventId = "answer2"))
            // Replaying the same answer, e.g. after rotation, does not duplicate its XP or time.
            LearningStatistics.recordAttempt(true, 0, 60_000, date = yesterday, eventId = "answer1")
            assertEquals(15, LearningStatistics.totalXp())
            assertEquals(50, LearningStatistics.accuracy())
            assertEquals(2L, LearningStatistics.minutes())
            assertEquals(2, LearningStatistics.streak(today))
            assertEquals(15, LearningStatistics.xpOn(yesterday))
            assertEquals(0, LearningStatistics.xpOn(today))
            assertNull(LearningStatistics.technique(today, today))

            val first = Curriculum.categories.first()
            val id = Curriculum.lessonId(first.name)
            assertFalse(LearningStatistics.completeLesson(id, first.name, first.words.size - 1, first.words.size))
            assertEquals(0, LearningStatistics.completedCount())
            assertEquals(LessonStatus.LOCKED, Curriculum.pathLessons[1].status)
            LearningStatistics.completeLesson(id, first.name, first.words.size, first.words.size)
            LearningStatistics.completeLesson(id, first.name, first.words.size, first.words.size)
            assertEquals(1, LearningStatistics.completedCount())
            assertEquals(LessonStatus.DONE, Curriculum.pathLessons[0].status)
            assertEquals(LessonStatus.CURRENT, Curriculum.pathLessons[1].status)
            assertEquals(1, Curriculum.nextTopics.first().completedLessons)

            account("second")
            assertEquals(0, LearningStatistics.totalXp())
            assertEquals(0, LearningStatistics.completedCount())
            assertEquals(LessonStatus.CURRENT, Curriculum.pathLessons[0].status)

            account("first")
            assertEquals(15, LearningStatistics.totalXp())
            assertEquals(1, LearningStatistics.completedCount())
            assertEquals(LessonStatus.CURRENT, Curriculum.pathLessons[1].status)
            LearningStatistics.recordAttempt(true, 0, 60_000, date = yesterday, eventId = "answer1")
            assertEquals(15, LearningStatistics.totalXp())

            val questionId = Curriculum.questionId(first.name, first.words.first())
            assertEquals(0, LearningStatistics.recordAttempt(false, 0, 100,
                eventId = "quiz1:0", questionId = questionId))
            assertEquals(15, LearningStatistics.recordAttempt(true, 0, 100,
                eventId = "quiz2:0", questionId = questionId))
            assertEquals(0, LearningStatistics.recordAttempt(true, 0, 100,
                eventId = "quiz3:0", questionId = questionId))
            assertEquals(30, LearningStatistics.totalXp())
            account("second")
            account("first")
            assertEquals(0, LearningStatistics.recordAttempt(true, 0, 100,
                eventId = "quiz_after_restart:0", questionId = questionId))
            assertEquals(30, LearningStatistics.totalXp())
            // A different question can still award XP.
            assertEquals(15, LearningStatistics.recordAttempt(true, 0, 100,
                eventId = "quiz4:1", questionId = Curriculum.questionId(first.name, first.words[1])))
            assertEquals(45, LearningStatistics.totalXp())

            Curriculum.categories.forEach {
                LearningStatistics.completeLesson(Curriculum.lessonId(it.name), it.name, it.words.size, it.words.size)
            }
            assertTrue(Curriculum.pathLessons.all { it.status == LessonStatus.DONE })
            // Completing the final lesson still leaves a valid lesson to repeat on the home screen.
            assertEquals(Curriculum.categories.last().name, Curriculum.currentLesson.categoryName)

            // Legacy completions cannot prove a perfect quiz; retain historical XP only.
            context.getSharedPreferences("learning_statistics_${prefix}legacy", Context.MODE_PRIVATE)
                .edit().putString("history", org.json.JSONObject()
                    .put("lessons", org.json.JSONObject().put(id, first.name))
                    .put("attempts", org.json.JSONArray().put(org.json.JSONObject()
                        .put("date", today.time).put("correct", true).put("xp", 15).put("duration", 100)))
                    .toString()).commit()
            account("legacy")
            assertEquals(0, LearningStatistics.completedCount())
            assertEquals(15, LearningStatistics.totalXp())
            assertEquals(LessonStatus.LOCKED, Curriculum.pathLessons[1].status)
        } finally {
            LearningStatistics.initialize(app)
            files.forEach { app.deleteSharedPreferences(it) }
        }
    }
}

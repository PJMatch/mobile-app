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
class AchievementsProgressTest {
    @Test
    fun sevenBadgesFollowProgressAndStayEarnedAfterGoalChangeAndAccountReload() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val prefix = "test_achievements_${UUID.randomUUID()}_"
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
        fun unlocked(id: String) = Achievements.all.single { it.id == id }.isUnlocked
        try {
            account("first")
            assertEquals(7, Achievements.all.size)
            assertFalse(Achievements.all.any { it.id == "perfect_lesson" })
            assertEquals("0 / 7", Achievements.countLabel)

            val family = Curriculum.categories.first()
            assertFalse(LearningStatistics.completeLesson(Curriculum.lessonId(family.name), family.name, 6, 7))
            assertFalse(unlocked("first_lesson"))
            assertTrue(LearningStatistics.completeLesson(Curriculum.lessonId(family.name), family.name, 7, 7))
            assertTrue(unlocked("first_lesson"))
            assertTrue(unlocked("family"))
            assertFalse(unlocked("communication"))
            assertFalse(unlocked("five_lessons"))
            assertFalse(unlocked("daily_goal"))

            // A repeated correct answer must neither add XP nor count as a new sign.
            val question = Curriculum.questionId(family.name, family.words.first())
            repeat(10) { i ->
                LearningStatistics.recordAttempt(true, 0, 100, eventId = "repeat_$i", questionId = question)
            }
            assertEquals(15, LearningStatistics.totalXp())
            assertFalse(unlocked("ten_signs"))
            assertFalse(unlocked("daily_goal"))

            val questions = Curriculum.categories.flatMap { category ->
                category.words.map { Curriculum.questionId(category.name, it) }
            }
            questions.take(4).forEachIndexed { index, id ->
                LearningStatistics.recordAttempt(true, 0, 100, eventId = "distinct_$index", questionId = id)
            }
            assertEquals(60, LearningStatistics.totalXp())
            assertTrue(unlocked("daily_goal"))
            DailyGoalSettings.save(context, 150)
            assertTrue(unlocked("daily_goal"))
            assertTrue(LearningStatistics.totalXp() < DailyGoalSettings.get(context))
            account("second")
            assertFalse(unlocked("daily_goal"))
            account("first")
            assertTrue(unlocked("daily_goal"))
            assertEquals(60, LearningStatistics.totalXp())

            questions.drop(4).take(6).forEachIndexed { index, id ->
                LearningStatistics.recordAttempt(true, 0, 100, eventId = "more_$index", questionId = id)
            }
            assertTrue(unlocked("ten_signs"))

            Curriculum.categories.take(5).forEach { category ->
                LearningStatistics.completeLesson(Curriculum.lessonId(category.name),
                    category.name, category.words.size, category.words.size)
            }
            assertTrue(unlocked("communication"))
            assertTrue(unlocked("five_lessons"))

            // An expired historical streak still earns the badge, even in reverse insertion order.
            for (offset in 0..5) {
                val date = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -30 - offset) }.time
                LearningStatistics.recordAttempt(false, 0, 100, date = date, eventId = "day_$offset")
            }
            assertFalse(unlocked("seven_day_streak"))
            val seventhDay = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -36) }.time
            LearningStatistics.recordAttempt(false, 0, 100, date = seventhDay, eventId = "day_6")
            assertTrue(unlocked("seven_day_streak"))
            assertEquals(1, LearningStatistics.streak())
            assertEquals("7 / 7", Achievements.countLabel)

            account("second")
            assertEquals("0 / 7", Achievements.countLabel)
            account("first")
            assertEquals("7 / 7", Achievements.countLabel)
            assertEquals(7, Achievements.unlockedCount)
        } finally {
            LearningStatistics.initialize(app)
            files.forEach { app.deleteSharedPreferences(it) }
        }
    }
}

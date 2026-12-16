package com.example.pjm_match

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Learning history stored locally for the active account. */
object LearningStatistics {
    data class Technique(val trajectory: Float, val fluency: Float, val speed: Float, val orientation: Float, val fingers: Float) {
        init {
            require(listOf(trajectory, fluency, speed, orientation, fingers).all { it in 0f..1f })
        }
        fun values() = floatArrayOf(trajectory, fluency, speed, orientation, fingers)
    }

    private data class Attempt(val id: String?, val date: Date, val correct: Boolean, val xp: Int, val durationMillis: Long, val technique: Technique?, val questionId: String? = null)
    private val attempts = mutableListOf<Attempt>()
    private val completedLessons = mutableMapOf<String, String>()
    private val earnedAchievements = mutableSetOf<String>()
    private var dailyGoal = 50

    private var preferences: SharedPreferences? = null
    private var loadedAccount: String? = null

    @Synchronized
    fun initialize(context: Context) {
        val account = Session.userId(context)?.takeIf { it.isNotBlank() } ?: "guest"
        dailyGoal = DailyGoalSettings.get(context)
        if (loadedAccount == account) {
            if (updateAchievements()) save()
            return
        }
        val prefs = context.applicationContext.getSharedPreferences("learning_statistics_$account", Context.MODE_PRIVATE)
        val history = JSONObject(prefs.getString("history", null) ?: "{}")
        attempts.clear()
        completedLessons.clear()
        earnedAchievements.clear()
        val savedAttempts = history.optJSONArray("attempts") ?: JSONArray()
        repeat(savedAttempts.length()) { index ->
            val item = savedAttempts.getJSONObject(index)
            val values = item.optJSONArray("technique")
            val technique = values?.let {
                Technique(it.getDouble(0).toFloat(), it.getDouble(1).toFloat(),
                    it.getDouble(2).toFloat(), it.getDouble(3).toFloat(), it.getDouble(4).toFloat())
            }
            attempts.add(Attempt(item.optString("id").takeIf { it.isNotEmpty() },
                Date(item.getLong("date")), item.getBoolean("correct"), item.getInt("xp"),
                item.getLong("duration"), technique, item.optString("question_id").takeIf { it.isNotEmpty() }))
        }
        val lessons = history.optJSONObject("lessons") ?: JSONObject()
        // Earlier versions marked every finished quiz complete, including failed quizzes.
        if (history.optInt("version", 1) >= 2) {
            lessons.keys().forEach { id -> completedLessons[id] = lessons.getString(id) }
        }
        val savedAchievements = history.optJSONArray("achievements") ?: JSONArray()
        repeat(savedAchievements.length()) { earnedAchievements.add(savedAchievements.getString(it)) }
        preferences = prefs
        loadedAccount = account
        if (updateAchievements()) save()
    }

    private fun save() {
        val history = JSONObject().put("version", 2)
        val savedAttempts = JSONArray()
        attempts.forEach { attempt ->
            savedAttempts.put(JSONObject().apply {
                put("id", attempt.id)
                put("question_id", attempt.questionId)
                put("date", attempt.date.time)
                put("correct", attempt.correct)
                put("xp", attempt.xp)
                put("duration", attempt.durationMillis)
                attempt.technique?.let { put("technique", JSONArray(it.values().toList())) }
            })
        }
        history.put("attempts", savedAttempts)
        history.put("lessons", JSONObject(completedLessons.toMap()))
        history.put("achievements", JSONArray(earnedAchievements.toList()))
        preferences?.edit()?.putString("history", history.toString())?.apply()
    }

    @Synchronized fun unlockedAchievements(): Set<String> = earnedAchievements.toSet()

    private fun updateAchievements(): Boolean {
        val before = earnedAchievements.size
        if (completedLessons.isNotEmpty()) earnedAchievements.add("first_lesson")
        if (completedIn("Rodzina i Osoby") > 0) earnedAchievements.add("family")
        if (completedIn("Pytania i Komunikacja") > 0) earnedAchievements.add("communication")
        if (completedLessons.size >= 5) earnedAchievements.add("five_lessons")
        val signs = attempts.asSequence().filter { it.correct }
            .mapNotNull { it.questionId?.substringAfterLast(':') }.distinct().count()
        if (signs >= 10) earnedAchievements.add("ten_signs")
        if (xpOn(Date()) >= dailyGoal) earnedAchievements.add("daily_goal")
        // Evaluate historical runs as well, so an earned streak badge never expires.
        if ("seven_day_streak" !in earnedAchievements) {
            val dates = attempts.map { dayKey(it.date) }.toSet()
            for (attempt in attempts) {
                if (dayKey(day(attempt.date, -1)) in dates) continue
                var cursor = attempt.date
                var length = 0
                while (dayKey(cursor) in dates) {
                    length++
                    if (length >= 7) {
                        earnedAchievements.add("seven_day_streak")
                        break
                    }
                    cursor = day(cursor, 1)
                }
                if ("seven_day_streak" in earnedAchievements) break
            }
        }
        return earnedAchievements.size != before
    }

    @Synchronized fun isCompleted(lessonId: String) = lessonId in completedLessons

    /** An event ID prevents awarding the same answer twice after Activity recreation. */
    @Synchronized
    fun recordAttempt(correct: Boolean, previousFailures: Int, durationMillis: Long, technique: Technique? = null, date: Date = Date(), eventId: String? = null, questionId: String? = null): Int {
        require(previousFailures >= 0 && durationMillis >= 0)
        if (eventId != null) attempts.firstOrNull { it.id == eventId }?.let { return it.xp }
        val alreadyCorrect = questionId != null && attempts.any { it.questionId == questionId && it.correct }
        val xp = if (correct && !alreadyCorrect) SignExperience.reward(previousFailures) else 0
        attempts.add(Attempt(eventId, Date(date.time), correct, xp, durationMillis, technique, questionId))
        updateAchievements()
        save()
        return xp
    }

    /** Lesson IDs must be stable and unique across topics. Repeating a lesson does not add another completion. */
    @Synchronized
    fun completeLesson(lessonId: String, topic: String, correctAnswers: Int, questionCount: Int): Boolean {
        require(lessonId.isNotBlank() && topic.isNotBlank())
        require(questionCount > 0 && correctAnswers in 0..questionCount)
        if (correctAnswers != questionCount) return false
        completedLessons.putIfAbsent(lessonId, topic)
        updateAchievements()
        save()
        return true
    }

    private fun dayKey(date: Date) = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
    private fun day(date: Date, offset: Int): Date = Calendar.getInstance().apply {
        time = date
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, offset)
    }.time

    @Synchronized fun totalXp() = attempts.sumOf { it.xp }
    @Synchronized fun xpOn(date: Date): Int = attempts.filter { dayKey(it.date) == dayKey(date) }.sumOf { it.xp }
    @Synchronized fun completedCount() = completedLessons.size
    @Synchronized fun completedIn(topic: String) = completedLessons.values.count { it == topic }
    @Synchronized fun minutes() = attempts.sumOf { it.durationMillis } / 60_000
    @Synchronized fun accuracy(): Int? = if (attempts.isEmpty()) null else (100.0 * attempts.count { it.correct } / attempts.size).roundToInt()

    @Synchronized fun streak(today: Date = Date()): Int {
        val dates = attempts.map { dayKey(it.date) }.toSet()
        var cursor = if (dayKey(today) in dates) today else day(today, -1)
        var count = 0
        while (dayKey(cursor) in dates) {
            count++
            cursor = day(cursor, -1)
        }
        return count
    }

    @Synchronized fun technique(start: Date, end: Date): FloatArray? {
        val first = dayKey(start)
        val last = dayKey(end)
        val values = attempts.filter { dayKey(it.date) in first..last }.mapNotNull { it.technique?.values() }
        if (values.isEmpty()) return null
        return FloatArray(5) { index -> values.map { it[index].toDouble() }.average().toFloat() }
    }
}

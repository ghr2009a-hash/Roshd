package com.roshd.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Local private storage for the first offline-capable ROSHD release. */
class RoshdStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("roshd_database", Context.MODE_PRIVATE)
    private val notesDir = File(appContext.filesDir, "study_notes").apply { mkdirs() }

    fun getText(key: String, default: String = ""): String =
        prefs.getString(key, default) ?: default

    fun getNumber(key: String, default: Int = 0): Int =
        prefs.getInt(key, default)

    fun getLong(key: String, default: Long = 0L): Long =
        prefs.getLong(key, default)

    fun getBoolean(key: String, default: Boolean = false): Boolean =
        prefs.getBoolean(key, default)

    fun saveText(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun saveNumber(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    fun saveLong(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }

    fun saveBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    fun language(): Int =
        getNumber("language", 0).coerceIn(0, 2)

    fun theme(): Int =
        getNumber("theme", 0).coerceIn(0, 4)

    fun totalPoints(): Int =
        getNumber("total_points", 0)

    /** Random installation identifier used for one-account/one-device binding. */
    fun deviceId(): String {
        val existing = getText("device_id")

        if (existing.isNotBlank()) return existing

        val created = UUID.randomUUID().toString()
        saveText("device_id", created)

        return created
    }

    fun authToken(): String =
        AuthTokenVault.read(appContext)

    fun userEmail(): String =
        getText("auth_email")

    fun userId(): String =
        getText("auth_user_id")

    fun accountActive(): Boolean =
        getBoolean("auth_active", false)

    fun saveAccount(
        token: String,
        email: String,
        userId: String,
        active: Boolean
    ) {
        AuthTokenVault.save(appContext, token)

        prefs.edit()
            .putString("auth_email", email)
            .putString("auth_user_id", userId)
            .putBoolean("auth_active", active)
            .apply()
    }

    fun updateAccountActive(active: Boolean) {
        saveBoolean("auth_active", active)
    }

    fun clearAccount() {
        AuthTokenVault.clear(appContext)

        prefs.edit()
            .remove("auth_email")
            .remove("auth_user_id")
            .remove("auth_active")
            .apply()
    }

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun saveDaily(
        day: String,
        minutes: Int,
        tasks: List<String>,
        completed: List<Boolean>,
        sleep: String,
        wake: String,
        rest: Boolean,
        mood: Int,
        note: String,
        weight: String,
        healthScore: Int
    ): Int {

        val safeMinutes = minutes.coerceIn(0, 1440)
        val completedCount = completed.count { it }

        val newScore =
            if (rest) 0
            else (completedCount * 5 + (safeMinutes / 30) * 2)
                .coerceIn(0, 100)

        val previousScore = getNumber(
            "daily_points_$day",
            if (getBoolean("awarded_$day", false)) 10 else 0
        )

        val newTotal =
            (totalPoints() - previousScore + newScore).coerceAtLeast(0)

        val editor = prefs.edit()
            .putInt("minutes_$day", safeMinutes)
            .putString("tasks_$day", JSONArray(tasks).toString())
            // Keep the legacy plan key readable by earlier app builds too.
            .putString("plan_$day", tasks.joinToString("\n"))
            .putBoolean(
                "completed_$day",
                completed.isNotEmpty() && completed.all { it }
            )
            .putString(
                "checks_$day",
                JSONArray(completed.map { if (it) 1 else 0 }).toString()
            )
            .putString("sleep_$day", sleep)
            .putString("wake_$day", wake)
            .putBoolean("rest_$day", rest)
            .putInt("mood_$day", mood.coerceIn(-1, 4))
            .putString("note_$day", note)
            .putString("daily_weight_$day", weight)
            .putInt("daily_health_score_$day", healthScore.coerceIn(0, 100))
            .putInt("daily_points_$day", newScore)
            .putInt("total_points", newTotal)

        editor.apply()

        return newScore
    }

    fun minutes(day: String): Int =
        getNumber("minutes_$day", 0)

    fun tasks(day: String): List<String> {
        val encoded = getText("tasks_$day")

        if (encoded.isNotBlank()) {
            return parseStringArray(encoded)
        }

        // Version 1 stored the study plan as a plain string under plan_<date>.
        return getText("plan_$day")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
    }

    fun checks(day: String): List<Boolean> {
        val encoded = getText("checks_$day")

        if (encoded.isNotBlank()) {
            return parseIntArray(encoded).map { it == 1 }
        }

        // Migrate the old single completed checkbox to all listed tasks.
        return if (getBoolean("completed_$day", false)) {
            tasks(day).map { true }
        } else {
            emptyList()
        }
    }

    fun isRestDay(day: String): Boolean =
        getBoolean("rest_$day", false)

    fun mood(day: String): Int =
        getNumber("mood_$day", -1)

    fun note(day: String): String =
        getText("note_$day")

    fun sleep(day: String): String =
        getText("sleep_$day")

    fun wake(day: String): String =
        getText("wake_$day")

    fun dailyPoints(day: String): Int =
        getNumber("daily_points_$day", 0)

    fun dailyWeight(day: String): String =
        getText("daily_weight_$day")

    fun dailyHealthScore(day: String): Int =
        getNumber("daily_health_score_$day", 0)

    fun saveHealth(day: String, metric: String, value: String) {
        prefs.edit()
            .putString("health_${metric}_$day", value.trim())
            .apply()
    }

    fun health(day: String, metric: String): String =
        getText("health_${metric}_$day")

    /** Completeness of health tracking only; this is not a health-quality or medical score. */
    fun healthScore(day: String): Int {
        val fields = listOf(
            "pulse",
            "pressure",
            "glucose",
            "stress",
            "weight"
        )

        return fields.count {
            health(day, it).isNotBlank()
        } * 20
    }

    fun cardOrder(
        screen: String,
        defaults: List<String>
    ): List<String> {

        val raw = getText("card_order_$screen")

        val saved = try {
            val a = JSONArray(raw)
            (0 until a.length()).map { a.optString(it) }
        } catch (_: Exception) {
            emptyList()
        }

        val valid = saved
            .filter { it in defaults }
            .distinct()

        return (
            valid + defaults.filterNot { it in valid }
        ).toList()
    }

    fun saveCardOrder(screen: String, order: List<String>) {
        saveText(
            "card_order_$screen",
            JSONArray(order).toString()
        )
    }

    fun cardGroups(screen: String): List<List<String>> {
        return try {
            val outer = JSONArray(getText("card_groups_$screen"))

            (0 until outer.length()).mapNotNull { i ->
                val inner = outer.optJSONArray(i)
                    ?: return@mapNotNull null

                (0 until inner.length())
                    .map { inner.optString(it) }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .takeIf { it.size >= 2 }
            }

        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCardGroups(
        screen: String,
        groups: List<List<String>>
    ) {
        val outer = JSONArray()

        groups.forEach { group ->
            val cleaned = group
                .filter { it.isNotBlank() }
                .distinct()

            if (cleaned.size >= 2) {
                outer.put(JSONArray(cleaned))
            }
        }

        saveText(
            "card_groups_$screen",
            outer.toString()
        )
    }

    fun groupCards(
        screen: String,
        keys: List<String>
    ) {
        val selected = keys
            .filter { it.isNotBlank() }
            .distinct()

        if (selected.size < 2) return

        val remaining = cardGroups(screen)
            .map { it.filterNot { key -> key in selected } }
            .filter { it.size >= 2 }

        saveCardGroups(
            screen,
            remaining + listOf(selected)
        )
    }

    fun ungroupCard(
        screen: String,
        key: String
    ) {
        saveCardGroups(
            screen,
            cardGroups(screen).filterNot { key in it }
        )
    }

    fun resetCardOrders() {
        prefs.edit()
            .remove("card_order_growth")
            .remove("card_order_progress")
            .remove("card_order_health")
            .remove("card_groups_growth")
            .remove("card_groups_progress")
            .remove("card_groups_health")
            .apply()
    }

    fun studyHistory(
        days: Int,
        endDay: String
    ): List<Int> =
        history(days, endDay) { day -> minutes(day) }

    fun pointsHistory(
        days: Int,
        endDay: String
    ): List<Int> =
        history(days, endDay) { day -> dailyPoints(day) }

    private fun history(
        days: Int,
        endDay: String,
        value: (String) -> Int
    ): List<Int> {

        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        val calendar = java.util.Calendar.getInstance()

        try {
            calendar.time = fmt.parse(endDay) ?: Date()
        } catch (_: Exception) {
            calendar.time = Date()
        }

        return (days - 1 downTo 0).map { offset ->
            val c = calendar.clone() as java.util.Calendar
            c.add(java.util.Calendar.DAY_OF_YEAR, -offset)

            value(fmt.format(c.time))
        }
    }

    fun saveChat(
        online: Boolean,
        messages: List<ChatMessage>
    ) {
        val array = JSONArray()

        messages.takeLast(120).forEach { m ->
            array.put(
                JSONObject()
                    .put("user", m.fromUser)
                    .put("text", m.text)
                    .put("time", m.time)
            )
        }

        prefs.edit()
            .putString(
                if (online) "chat_online" else "chat_offline",
                array.toString()
            )
            .apply()
    }

    fun loadChat(online: Boolean): MutableList<ChatMessage> {
        val result = mutableListOf<ChatMessage>()

        val raw = getText(
            if (online) "chat_online" else "chat_offline"
        )

        try {
            val a = JSONArray(raw)

            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)

                result.add(
                    ChatMessage(
                        o.optBoolean("user"),
                        o.optString("text"),
                        o.optLong("time")
                    )
                )
            }

        } catch (_: Exception) {
        }

        return result
    }

    fun clearChat(online: Boolean) {
        prefs.edit()
            .remove(if (online) "chat_online" else "chat_offline")
            .apply()
    }

    fun appendOfflineKnowledge(text: String) {
        val old = getText("offline_knowledge")

        val combined = (
            old + "\n\n" + text
        ).trim().takeLast(120_000)

        saveText("offline_knowledge", combined)
    }

    fun offlineKnowledge(): String =
        getText("offline_knowledge")

    fun addStudyNote(
        title: String,
        text: String,
        originalName: String
    ): StudyNote {

        val id = UUID.randomUUID().toString()

        val file = File(notesDir, "$id.txt")

        file.writeText(text, Charsets.UTF_8)

        val note = StudyNote(
            id,
            title,
            originalName,
            file.absolutePath,
            System.currentTimeMillis()
        )

        val all = notes()
        all.add(note)

        saveNotes(all)

        return note
    }

    fun notes(): MutableList<StudyNote> {
        val out = mutableListOf<StudyNote>()

        try {
            val a = JSONArray(getText("study_notes"))

            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)

                out.add(
                    StudyNote(
                        o.getString("id"),
                        o.getString("title"),
                        o.getString("source"),
                        o.getString("path"),
                        o.getLong("created")
                    )
                )
            }

        } catch (_: Exception) {
        }

        return out
            .filter { File(it.path).exists() }
            .sortedByDescending { it.created }
            .toMutableList()
    }

    fun readNote(note: StudyNote): String =
        try {
            File(note.path).readText(Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }

    private fun saveNotes(items: List<StudyNote>) {
        val a = JSONArray()

        items.forEach {
            a.put(
                JSONObject()
                    .put("id", it.id)
                    .put("title", it.title)
                    .put("source", it.source)
                    .put("path", it.path)
                    .put("created", it.created)
            )
        }

        saveText("study_notes", a.toString())
    }

    fun removeNote(note: StudyNote) {
        try {
            File(note.path).delete()
        } catch (_: Exception) {
        }

        saveNotes(
            notes().filterNot { it.id == note.id }
        )
    }

    fun saveTestResult(
        noteId: String,
        percent: Int,
        questions: Int
    ) {
        val total = getNumber("tests_taken", 0) + 1

        val best = maxOf(
            getNumber("best_test_score", 0),
            percent
        )

        prefs.edit()
            .putInt("tests_taken", total)
            .putInt("last_test_percent", percent)
            .putInt("best_test_score", best)
            .putString("last_test_note", noteId)
            .putInt("last_test_questions", questions)
            .apply()
    }

    private fun parseStringArray(raw: String): List<String> =
        try {
            val a = JSONArray(raw)
            (0 until a.length()).map { a.optString(it) }
        } catch (_: Exception) {
            emptyList()
        }

    private fun parseIntArray(raw: String): List<Int> =
        try {
            val a = JSONArray(raw)
            (0 until a.length()).map { a.optInt(it) }
        } catch (_: Exception) {
            emptyList()
        }
}

data class ChatMessage(
    val fromUser: Boolean,
    val text: String,
    val time: Long = System.currentTimeMillis()
)

data class StudyNote(
    val id: String,
    val title: String,
    val source: String,
    val path: String,
    val created: Long
)

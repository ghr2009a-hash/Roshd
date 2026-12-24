package com.roshd.app

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class RoshdStore(context: Context) {

    private val prefs = context.getSharedPreferences(
        "roshd_database",
        Context.MODE_PRIVATE
    )

    fun getText(key: String, default: String = ""): String {
        return prefs.getString(key, default) ?: default
    }

    fun getNumber(key: String, default: Int = 0): Int {
        return prefs.getInt(key, default)
    }

    fun getBoolean(key: String, default: Boolean = false): Boolean {
        return prefs.getBoolean(key, default)
    }

    fun saveText(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    fun saveNumber(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    fun saveBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    fun getPoints(): Int {
        return getNumber("total_points", 0)
    }

    fun saveGrowth(
        day: String,
        minutes: Int,
        plan: String,
        completed: Boolean,
        restDay: Boolean,
        mood: Int,
        sleep: String,
        wake: String,
        note: String
    ): Int {

        val editor = prefs.edit()

        editor.putInt("minutes_$day", minutes.coerceAtLeast(0))
        editor.putString("plan_$day", plan)
        editor.putBoolean("completed_$day", completed)
        editor.putBoolean("rest_$day", restDay)
        editor.putInt("mood_$day", mood)
        editor.putString("sleep_$day", sleep)
        editor.putString("wake_$day", wake)
        editor.putString("note_$day", note)

        var awarded = 0

        val alreadyAwarded = getBoolean("awarded_$day", false)

        // روز استراحت امتیاز منفی ندارد و امتیاز مطالعه هم نمی‌گیرد.
        // برای هر روز فقط یک بار امتیاز فعالیت کامل ثبت می‌شود.
        if (!restDay && completed && !alreadyAwarded) {

            awarded = 10

            editor.putInt(
                "total_points",
                getPoints() + awarded
            )

            editor.putBoolean("awarded_$day", true)
        }

        editor.apply()

        return awarded
    }

    fun getMinutes(day: String): Int {
        return getNumber("minutes_$day", 0)
    }

    fun getMood(day: String): Int {
        return getNumber("mood_$day", 2)
    }

    fun getPlan(day: String): String {
        return getText("plan_$day")
    }

    fun isRestDay(day: String): Boolean {
        return getBoolean("rest_$day", false)
    }

    fun isCompleted(day: String): Boolean {
        return getBoolean("completed_$day", false)
    }

    fun getNote(day: String): String {
        return getText("note_$day")
    }

    fun getDailyHistory(count: Int, endDay: String): List<Int> {

        val result = mutableListOf<Int>()

        val formatter = SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        )

        val calendar = Calendar.getInstance()

        try {
            val parsed = formatter.parse(endDay)
            if (parsed != null) {
                calendar.time = parsed
            }
        } catch (_: Exception) {
            calendar.time = Date()
        }

        for (i in count - 1 downTo 0) {

            val temp = calendar.clone() as Calendar
            temp.add(Calendar.DAY_OF_YEAR, -i)

            val dateKey = formatter.format(temp.time)

            result.add(getMinutes(dateKey))
        }

        return result
    }

    fun saveHealth(
        day: String,
        pulse: String,
        pressure: String,
        glucose: String,
        stress: String
    ) {

        prefs.edit()
            .putString("health_pulse_$day", pulse)
            .putString("health_pressure_$day", pressure)
            .putString("health_glucose_$day", glucose)
            .putString("health_stress_$day", stress)
            .apply()
    }

    fun getHealth(day: String, field: String): String {
        return getText("health_${field}_$day")
    }
}

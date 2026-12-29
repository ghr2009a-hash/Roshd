package com.roshd.app

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

/** A tree that grows with total points; each fruit is one day of the current streak. */
class TreeView(c: Context, private val points: Int, private val streak: Int) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var sway = 0f
    private var fruits = 0

    init {
        setOnClickListener {
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1200
                addUpdateListener {
                    val f = it.animatedValue as Float
                    sway = sin(f * 18f) * (1 - f) * 7f
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDraw(c: Canvas) {
        fruits = min(streak, 30)
        paint.color = 0xFFFFE9A8.toInt()
        c.drawCircle(width * .82f, height * .18f, height * .07f, paint)
        paint.color = 0xFF3B2E74.toInt()
        c.drawOval(-width * .2f, height * .88f, width * 1.2f, height * 1.2f, paint)
        branch(c, width / 2f, height * .9f, -90f, height * .24f, min(8, 2 + points / 60), 1)
    }

    private fun branch(c: Canvas, x: Float, y: Float, angle: Float, len: Float, depth: Int, id: Int) {
        val a = Math.toRadians((angle + sway).toDouble())
        val ex = x + (cos(a) * len).toFloat()
        val ey = y + (sin(a) * len).toFloat()
        paint.color = 0xFFB59CFF.toInt()
        paint.strokeWidth = depth * depth * .6f + 3f
        c.drawLine(x, y, ex, ey, paint)
        if (depth == 0) {
            paint.color = 0xFF4FE0B0.toInt()
            c.drawCircle(ex, ey, len * .3f, paint)
            if (fruits > 0) {
                fruits--
                paint.color = 0xFFFFC145.toInt()
                c.drawCircle(ex, ey, len * .22f + 4f, paint)
            }
            return
        }
        branch(c, ex, ey, angle - 26f - id % 3 * 4, len * .77f, depth - 1, id * 2)
        branch(c, ex, ey, angle + 24f + id % 5 * 2, len * .74f, depth - 1, id * 2 + 1)
    }
}

object Garden {
    private fun key(c: Calendar) = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)

    /** Rest days do not break the streak, and an unfinished today does not either. */
    fun streak(s: RoshdStore): Int {
        val c = Calendar.getInstance()
        if (s.dailyPoints(key(c)) == 0) c.add(Calendar.DATE, -1)
        var n = 0
        repeat(3650) {
            val d = key(c)
            if (s.dailyPoints(d) > 0) n++ else if (!s.isRestDay(d)) return n
            c.add(Calendar.DATE, -1)
        }
        return n
    }

    fun missing(s: RoshdStore): String? {
        val d = s.todayKey()
        if (s.language() != 0 || s.isRestDay(d)) return null
        val list = listOfNotNull(
            "کارهای امروز".takeIf { s.tasks(d).isEmpty() },
            "ساعت خواب".takeIf { s.sleep(d).isBlank() },
            "ساعت بیداری".takeIf { s.wake(d).isBlank() },
            "حال امروز".takeIf { s.mood(d) < 0 },
            "دقیقه‌ی مطالعه".takeIf { s.minutes(d) == 0 })
        return if (list.isEmpty()) null else "⚠️ هنوز ثبت نکرده‌ای: " + list.joinToString("، ")
    }

    fun build(a: Activity, page: LinearLayout, s: RoshdStore, refresh: () -> Unit) {
        fun t(fa: String, en: String) = if (s.language() == 2) en else fa
        fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()
        fun button(value: String, action: () -> Unit) = TextView(a).apply {
            text = value
            textSize = 15f
            gravity = android.view.Gravity.CENTER
            setPadding(dp(12), dp(14), dp(12), dp(14))
            setTextColor(0xFF1B1438.toInt())
            background = GradientDrawable().apply {
                setColor(0xFFFFC145.toInt())
                cornerRadius = dp(28).toFloat()
            }
            setOnClickListener { action() }
        }
        fun add(v: View, h: Int = -2) =
            page.addView(v, LinearLayout.LayoutParams(-1, h).apply { bottomMargin = dp(10) })

        val days = streak(s)
        add(TreeView(a, s.totalPoints(), days), dp(300))
        add(TextView(a).apply {
            text = t("$days روز پشت‌سرهم، ${s.totalPoints()} امتیاز", "$days day streak, ${s.totalPoints()} points")
            textSize = 22f
            gravity = android.view.Gravity.CENTER
            setTextColor(if (s.theme() == 0 || s.theme() == 2) Color.WHITE else 0xFF1B1438.toInt())
        })

        fun section(title: String) = add(TextView(a).apply {
            text = title
            textSize = 17f
            setTextColor(0xFF4FE0B0.toInt())
        })
        missing(s)?.let { warning ->
            add(TextView(a).apply { text = warning; setTextColor(0xFFFFC145.toInt()) })
        }
        section(t("📅 برنامه‌ریزی", "📅 Planning"))
        add(button(t("امتحان‌ها، فعالیت‌ها و آلارم", "Exams, activities and alarms")) {
            a.startActivity(Intent(a, PlannerActivity::class.java))
        })
        section(t("🌱 تمرکز و انگیزه", "🌱 Focus"))

        // The start time is stored, so the timer survives closing the app.
        val start = s.getLong("focus_start")
        if (start > 0) {
            add(Chronometer(a).apply {
                base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - start)
                textSize = 40f
                gravity = android.view.Gravity.CENTER
                setTextColor(0xFF4FE0B0.toInt())
                this.start()
            })
        }
        add(button(if (start > 0) t("پایان آبیاری", "Stop watering") else t("آبیاری: شروع تمرکز", "Water: start focus")) {
            if (start > 0) {
                val minutes = ((System.currentTimeMillis() - start) / 60000).toInt().coerceIn(0, 1440)
                val day = s.todayKey()
                s.saveNumber("minutes_$day", (s.minutes(day) + minutes).coerceAtMost(1440))
                s.saveLong("focus_start", 0L)
                Toast.makeText(a, t("$minutes دقیقه اضافه شد؛ برای امتیاز، روز را ذخیره کن", "$minutes min added; save the day to score it"), Toast.LENGTH_LONG).show()
            } else s.saveLong("focus_start", System.currentTimeMillis())
            refresh()
        })

        add(button(t("نامه به آینده", "Letter to the future")) { capsules(a, s, ::t) })
        section(t("🎵 سرگرمی", "🎵 Fun"))
        add(button(t("موسیقی", "Music")) { a.startActivity(Intent(a, MusicActivity::class.java)) })
        section(t("👤 حساب و اطلاعات", "👤 Account and data"))
        add(button(t("حساب کاربری", "Account")) { a.startActivity(Intent(a, AccountActivity::class.java)) })
        add(button(t("پشتیبان‌گیری و بازیابی", "Backup and restore")) {
            a.startActivity(Intent(a, BackupActivity::class.java))
        })
    }

    private fun capsules(a: Activity, s: RoshdStore, t: (String, String) -> String) {
        val list = JSONArray(s.getText("capsules", "[]"))
        val now = System.currentTimeMillis()
        val shown = (0 until list.length()).joinToString("\n\n") {
            val o = list.getJSONObject(it)
            val left = ceil((o.getLong("open") - now) / 86400000.0).toInt()
            if (left <= 0) "💌 " + o.getString("text") else "🔒 " + t("$left روز دیگر", "in $left days")
        }
        val input = EditText(a).apply { hint = t("به خودِ آینده‌ات چه می‌گویی؟", "Tell your future self...") }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
            addView(TextView(a).apply { text = shown })
            addView(input)
        }
        fun seal(days: Int) {
            val value = input.text.toString().trim()
            if (value.isEmpty()) return
            list.put(JSONObject().put("text", value).put("open", System.currentTimeMillis() + days * 86400000L))
            s.saveText("capsules", list.toString())
            Toast.makeText(a, t("مهر و موم شد", "Sealed"), Toast.LENGTH_SHORT).show()
        }
        AlertDialog.Builder(a)
            .setTitle(t("نامه به آینده", "Letter to the future"))
            .setView(ScrollView(a).apply { addView(box) })
            .setPositiveButton(t("۳۰ روز قفل شود", "Lock 30 days")) { _, _ -> seal(30) }
            .setNeutralButton(t("۷ روز قفل شود", "Lock 7 days")) { _, _ -> seal(7) }
            .setNegativeButton(t("بستن", "Close"), null)
            .show()
    }
}

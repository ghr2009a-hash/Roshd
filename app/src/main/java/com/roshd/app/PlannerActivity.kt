package com.roshd.app

import android.app.*
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

/** Exams and activities with a day countdown, linked to the phone's clock and calendar. */
class PlannerActivity : Activity() {
    private val store by lazy { RoshdStore(this) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        draw()
    }

    private fun events(): List<JSONObject> {
        val a = JSONArray(store.getText("events", "[]"))
        return (0 until a.length()).map { a.getJSONObject(it) }.sortedBy { it.getLong("at") }
    }

    private fun save(list: List<JSONObject>) {
        store.saveText("events", JSONArray(list).toString())
        draw()
    }

    private fun day(millis: Long) = Calendar.getInstance().run {
        timeInMillis = millis
        (timeInMillis + timeZone.getOffset(millis)) / 86400000L
    }

    private fun draw() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 60, 40, 40) }
        fun button(t: String, f: () -> Unit) = box.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        button("➕ امتحان یا فعالیت جدید") { create() }
        val list = events()
        list.forEach { e ->
            val at = e.getLong("at")
            val left = day(at) - day(System.currentTimeMillis())
            val status = if (left > 0) "$left روز مانده" else if (left == 0L) "امروز" else "گذشته"
            val date = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(at))
            button("${e.getString("title")}\n$status  |  $date") { options(e, list) }
        }
        setContentView(ScrollView(this).apply { addView(box) })
    }

    private fun create() {
        val input = EditText(this).apply { hint = "عنوان" }
        AlertDialog.Builder(this).setTitle("عنوان").setView(input).setPositiveButton("انتخاب تاریخ") { _, _ ->
            val title = input.text.toString().trim().ifBlank { "فعالیت" }
            val c = Calendar.getInstance()
            DatePickerDialog(this, { _, y, m, d ->
                TimePickerDialog(this, { _, h, min ->
                    c.set(y, m, d, h, min, 0)
                    save(events() + JSONObject().put("title", title).put("at", c.timeInMillis))
                }, 8, 0, true).show()
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
        }.show()
    }

    private fun options(e: JSONObject, list: List<JSONObject>) {
        val c = Calendar.getInstance().apply { timeInMillis = e.getLong("at") }
        AlertDialog.Builder(this).setItems(arrayOf("آلارم ساعت گوشی", "ثبت در تقویم گوشی", "حذف")) { _, i ->
            if (i == 2) save(list.filter { it !== e })
            else runCatching {
                startActivity(if (i == 0) Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, e.getString("title"))
                    .putExtra(AlarmClock.EXTRA_HOUR, c.get(Calendar.HOUR_OF_DAY))
                    .putExtra(AlarmClock.EXTRA_MINUTES, c.get(Calendar.MINUTE))
                else Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                    .putExtra(CalendarContract.Events.TITLE, e.getString("title"))
                    .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, c.timeInMillis))
            }.onFailure { Toast.makeText(this, "برنامه‌ی مناسب پیدا نشد", Toast.LENGTH_LONG).show() }
        }.show()
    }
}

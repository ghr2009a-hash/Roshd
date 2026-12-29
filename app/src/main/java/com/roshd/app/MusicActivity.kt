package com.roshd.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.*

class MusicActivity : Activity() {
    private val prefs by lazy { Music.prefs(this) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 60, 40, 40) }
        fun button(t: String, f: () -> Unit) = box.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        fun toggle(t: String, key: String, default: Boolean) = box.addView(Switch(this).apply {
            text = t
            isChecked = prefs.getBoolean(key, default)
            setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply(); Music.next(this@MusicActivity) }
        })
        toggle("پخش موسیقی", "music_on", false)
        toggle("پخش تصادفی", "music_shuffle", true)
        val modes = arrayOf("فقط آهنگ‌های پیش‌فرض", "فقط آهنگ‌های خودم", "هر دو")
        button("منبع آهنگ‌ها") {
            AlertDialog.Builder(this).setSingleChoiceItems(modes, prefs.getInt("music_mode", 2)) { d, i ->
                prefs.edit().putInt("music_mode", i).apply(); Music.next(this); d.dismiss()
            }.show()
        }
        button("انتخاب آهنگ‌هایی که پخش شوند") { choose() }
        button("افزودن آهنگ از گوشی") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 1)
        }
        button("حذف آهنگ‌های افزوده‌شده") { prefs.edit().remove("music_files").apply(); Music.next(this) }
        button("آهنگ بعدی") { Music.next(this) }
        box.addView(TextView(this).apply { text = "بلندی صدا" })
        box.addView(SeekBar(this).apply {
            progress = prefs.getInt("music_volume", 50)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, user: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {
                    prefs.edit().putInt("music_volume", progress).apply(); Music.next(this@MusicActivity)
                }
            })
        })
        setContentView(ScrollView(this).apply { addView(box) })
    }

    override fun onUserLeaveHint() {
        Music.stop()
    }

    private fun choose() {
        val list = Music.all(this)
        val off = Music.off(this).toMutableSet()
        AlertDialog.Builder(this)
            .setMultiChoiceItems(list.map { Music.name(it) }.toTypedArray(), BooleanArray(list.size) { list[it] !in off }) { _, i, on ->
                if (on) off.remove(list[i]) else off.add(list[i])
            }
            .setPositiveButton("ذخیره") { _, _ -> prefs.edit().putString("music_off", off.joinToString("\n")).apply(); Music.next(this) }
            .show()
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        if (result != RESULT_OK || data == null) return
        val clip = data.clipData
        val uris = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri } else listOfNotNull(data.data)
        uris.forEach { runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        prefs.edit().putString("music_files", (Music.userFiles(this) + uris.map { it.toString() }).distinct().joinToString("\n")).apply()
        Music.next(this)
    }
}

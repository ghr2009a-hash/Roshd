package com.roshd.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/** Saves all app data to a JSON file and restores it. Login data is left out. */
class BackupActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("roshd_database", Context.MODE_PRIVATE) }
    private fun secret(k: String) = k.startsWith("auth_") || k == "device_id"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (state != null) return
        val items = arrayOf("ذخیره در فایل", "بازیابی از فایل", "ارسال به حساب آنلاین", "دریافت از حساب آنلاین")
        AlertDialog.Builder(this)
            .setTitle("پشتیبان‌گیری")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> pick(Intent.ACTION_CREATE_DOCUMENT, 1)
                    1 -> pick(Intent.ACTION_OPEN_DOCUMENT, 2)
                    else -> cloud(i == 2)
                }
            }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun export(): JSONObject {
        val json = JSONObject()
        prefs.all.filterKeys { !secret(it) }.forEach { (k, v) ->
            val type = when (v) {
                is Int -> "i"
                is Long -> "l"
                is Boolean -> "b"
                is Float -> "f"
                is String -> "s"
                else -> return@forEach
            }
            json.put(k, JSONArray().put(type).put(v))
        }
        return json
    }

    private fun restore(json: JSONObject) {
        val edit = prefs.edit()
        json.keys().forEach { k ->
            if (secret(k)) return@forEach
            val item = json.getJSONArray(k)
            when (item.getString(0)) {
                "i" -> edit.putInt(k, item.getInt(1))
                "l" -> edit.putLong(k, item.getLong(1))
                "b" -> edit.putBoolean(k, item.getBoolean(1))
                "f" -> edit.putFloat(k, item.getDouble(1).toFloat())
                "s" -> edit.putString(k, item.getString(1))
            }
        }
        check(edit.commit())
    }

    private fun cloud(upload: Boolean) {
        val token = RoshdStore(this).authToken()
        Thread {
            val ok = runCatching {
                if (upload) RoshdBackend.postJson("/v1/sync", JSONObject().put("data", export()), token)
                else restore(RoshdBackend.getJson("/v1/sync", token).getJSONObject("data"))
            }.isSuccess
            runOnUiThread {
                Toast.makeText(this, if (ok) "انجام شد" else "ناموفق؛ ورود و سرور را بررسی کن", Toast.LENGTH_LONG).show()
                finish()
            }
        }.start()
    }

    private fun pick(action: String, code: Int) {
        startActivityForResult(Intent(action).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (code == 1) "application/json" else "*/*"
            putExtra(Intent.EXTRA_TITLE, "roshd-backup.json")
        }, code)
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val uri = data?.data
        if (result != RESULT_OK || uri == null) return finish()
        val ok = runCatching {
            if (code == 1) {
                val json = export()
                contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toString().toByteArray()) }
            } else {
                val json = JSONObject(contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
                restore(json)
            }
        }.isSuccess
        Toast.makeText(this, if (ok) "انجام شد" else "ناموفق بود", Toast.LENGTH_LONG).show()
        finish()
    }
}

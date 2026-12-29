package com.roshd.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.*
import android.os.*
import android.view.Gravity
import android.widget.TextView

/** Uses the phone's heart-rate sensor; falls back to camera + flash when it cannot. */
class HeartSensorActivity : Activity(), SensorEventListener {
    private val manager by lazy { getSystemService(SENSOR_SERVICE) as SensorManager }
    private val handler = Handler(Looper.getMainLooper())
    private val values = mutableListOf<Float>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(TextView(this).apply {
            text = "انگشتت را آرام روی حسگر ضربان نگه دار…"
            textSize = 20f
            gravity = Gravity.CENTER
        })
        if (manager.getDefaultSensor(Sensor.TYPE_HEART_RATE) == null) camera()
        else if (checkSelfPermission(Manifest.permission.BODY_SENSORS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.BODY_SENSORS), 1)
        else listen()
    }

    private fun listen() {
        manager.registerListener(this, manager.getDefaultSensor(Sensor.TYPE_HEART_RATE), SensorManager.SENSOR_DELAY_NORMAL)
        handler.postDelayed({
            if (values.size < 3) camera() else {
                setResult(RESULT_OK, Intent().putExtra("pulse", values.sorted()[values.size / 2].toInt()))
                finish()
            }
        }, 15000)
    }

    private fun camera() {
        startActivity(Intent(this, PulseCameraActivity::class.java)
            .putExtra("language", intent.getIntExtra("language", 0))
            .addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT))
        finish()
    }

    override fun onRequestPermissionsResult(code: Int, p: Array<out String>, r: IntArray) {
        if (r.firstOrNull() == PackageManager.PERMISSION_GRANTED) listen() else camera()
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.values[0] in 35f..220f) values.add(e.values[0])
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onStop() {
        super.onStop()
        manager.unregisterListener(this)
        handler.removeCallbacksAndMessages(null)
    }
}

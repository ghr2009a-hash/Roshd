package com.roshd.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.Animation
import android.view.animation.ScaleAnimation
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MeasurementActivity : Activity() {

    private lateinit var metric: String
    private lateinit var input: EditText
    private var language = 0

    private var colors = intArrayOf(
        0xFF1677E8.toInt(),
        0xFFEAF3FF.toInt(),
        0xFF14233D.toInt()
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        metric = intent.getStringExtra("metric") ?: "pulse"
        language = intent.getIntExtra("language", 0)

        val theme = intent.getIntExtra("theme", 0)

        colors = when (theme) {
            1 -> intArrayOf(
                0xFF8A6444.toInt(),
                0xFFF1EBDD.toInt(),
                0xFF3B3027.toInt()
            )

            2 -> intArrayOf(
                0xFFB7A7FF.toInt(),
                0xFF202124.toInt(),
                0xFFF5F5F5.toInt()
            )

            3 -> intArrayOf(
                0xFF8A62B8.toInt(),
                0xFFF4F0FF.toInt(),
                0xFF332447.toInt()
            )

            4 -> intArrayOf(
                0xFF47845D.toInt(),
                0xFFE8F3EC.toInt(),
                0xFF1E3B2A.toInt()
            )

            else -> intArrayOf(
                0xFF1677E8.toInt(),
                0xFFEAF3FF.toInt(),
                0xFF14233D.toInt()
            )
        }

        val direction = if (language == 2) {
            View.LAYOUT_DIRECTION_LTR
        } else {
            View.LAYOUT_DIRECTION_RTL
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = direction
            setPadding(22, 18, 22, 22)
            setBackgroundColor(colors[1])
        }

        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = direction
        }

        top.addView(
            TextView(this).apply {
                text = "‹"
                textSize = 34f
                setTextColor(colors[2])
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(54, 54)
        )

        top.addView(
            TextView(this).apply {
                text = titleForMetric()
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setTextColor(colors[2])
            }
        )

        root.addView(top)

        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }

        val heart = TextView(this).apply {
            text = "♥"
            textSize = 112f
            gravity = Gravity.CENTER
            setTextColor(0xFFE25770.toInt())
        }

        val beat = ScaleAnimation(
            1f,
            1.10f,
            1f,
            1.10f,
            Animation.RELATIVE_TO_SELF,
            .5f,
            Animation.RELATIVE_TO_SELF,
            .5f
        ).apply {
            duration = 520
            repeatMode = Animation.REVERSE
            repeatCount = Animation.INFINITE
        }

        heart.startAnimation(beat)
        center.addView(heart)

        center.addView(TextView(this).apply {
            text = if (language == 2) {
                "Approximate measurement"
            } else if (language == 1) {
                "قياس تقريبي"
            } else {
                "اندازه‌گیری تقریبی"
            }

            textSize = 15f
            setTextColor(colors[2])
        })

        center.addView(TextView(this).apply {
            text = when (language) {
                1 -> "هذا القياس ليس تشخيصاً طبياً."
                2 -> "This is not a medical diagnosis."
                else -> "این اندازه‌گیری تشخیص پزشکی نیست."
            }

            textSize = 12f
            setTextColor(colors[2])
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
        })

        if (metric == "pulse") {
            center.addView(makeButton(
                if (language == 2) {
                    "Measure with camera and flash"
                } else if (language == 1) {
                    "القياس بالكاميرا والفلاش"
                } else {
                    "اندازه‌گیری با دوربین و فلش"
                }
            ) {
                startActivityForResult(
                    Intent(this, PulseCameraActivity::class.java)
                        .putExtra("language", language),
                    REQ_CAMERA
                )
            })
        }

        val hint = when (metric) {
            "pulse" ->
                if (language == 2) "Enter pulse (bpm)"
                else if (language == 1) "أدخل النبض (نبضة/دقيقة)"
                else "نبض را وارد کن (ضربان در دقیقه)"

            "pressure" ->
                if (language == 2) "Example format: 120/80"
                else if (language == 1) "الصيغة: 120/80"
                else "فشار خون؛ مثل ۱۲۰/۸۰"

            "stress" ->
                if (language == 2) "Stress level from 0 to 10"
                else if (language == 1) "مستوى التوتر من 0 إلى 10"
                else "میزان استرس از ۰ تا ۱۰"

            "glucose" ->
                if (language == 2) "Blood glucose (mg/dL or mmol/L)"
                else if (language == 1) "سكر الدم (mg/dL أو mmol/L)"
                else "قند خون (mg/dL یا mmol/L)"

            else ->
                if (language == 2) "Weight in kg"
                else if (language == 1) "الوزن بالكيلوغرام"
                else "وزن به کیلوگرم"
        }

        input = EditText(this).apply {
            this.hint = hint
            textSize = 16f
            setSingleLine(true)
            setPadding(16, 12, 16, 12)
            background = rounded(Color.WHITE, 16)
        }

        center.addView(
            input,
            LinearLayout.LayoutParams(-1, 54).apply {
                topMargin = 10
            }
        )

        center.addView(makeButton(
            if (language == 2) "Save result"
            else if (language == 1) "حفظ النتيجة"
            else "ثبت نتیجه"
        ) {
            saveResult(input.text.toString())
        })

        root.addView(center)

        root.addView(TextView(this).apply {
            text = when (language) {
                1 ->
                    "القياس تقريبي؛ للحصول على نتائج أدق، يُرجى مراجعة الطبيب. لا يقيس الهاتف ضغط الدم أو الوزن أو مستوى التوتر بدقة من خلال الكاميرا وحدها."

                2 ->
                    "This measurement is approximate. For accurate results, consult a healthcare professional. A phone camera alone cannot accurately measure blood pressure, weight, or stress."

                else ->
                    "اندازه‌گیری حدودی است؛ برای به‌دست‌آوردن نتایج دقیق‌تر به پزشک مراجعه نمایید. دوربین گوشی به‌تنهایی فشار خون، وزن یا استرس را دقیق اندازه نمی‌گیرد."
            }

            textSize = 12f
            setTextColor(colors[2])
            gravity = Gravity.CENTER
            setPadding(8, 12, 8, 8)
        })

        setContentView(root)
    }

    private fun titleForMetric(): String =
        when (metric) {
            "pulse" -> when (language) {
                1 -> "النبض"
                2 -> "Pulse"
                else -> "نبض"
            }

            "pressure" -> when (language) {
                1 -> "ضغط الدم"
                2 -> "Blood pressure"
                else -> "فشار خون"
            }

            "stress" -> when (language) {
                1 -> "التوتر"
                2 -> "Stress"
                else -> "استرس"
            }

            "glucose" -> when (language) {
                1 -> "سكر الدم"
                2 -> "Blood glucose"
                else -> "قند خون"
            }

            else -> when (language) {
                1 -> "الوزن"
                2 -> "Weight"
                else -> "وزن"
            }
        }

    private fun makeButton(
        text: String,
        action: () -> Unit
    ): Button =
        Button(this).apply {
            this.text = text
            setOnClickListener { action() }
            setTextColor(Color.WHITE)
            background = rounded(colors[0], 24)
            isAllCaps = false
        }

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun saveResult(raw: String) {
        if (raw.isBlank()) {
            Toast.makeText(
                this,
                if (language == 2) "Enter a value" else "یک مقدار وارد کن",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val valid = when (metric) {
            "pulse" ->
                raw.toIntOrNull()?.let { it in 30..220 } == true

            "stress" ->
                raw.toIntOrNull()?.let { it in 0..10 } == true

            "glucose" ->
                raw.replace(',', '.')
                    .toFloatOrNull()
                    ?.let { it > 0f && it <= 700f } == true

            "pressure" ->
                Regex("\\d{2,3}/\\d{2,3}").matches(raw.trim())

            else ->
                raw.replace(',', '.')
                    .toFloatOrNull()
                    ?.let { it in 1f..500f } == true
        }

        if (!valid) {
            Toast.makeText(
                this,
                if (language == 2) {
                    "Value format is not valid"
                } else {
                    "قالب یا مقدار واردشده معتبر نیست"
                },
                Toast.LENGTH_LONG
            ).show()

            return
        }

        setResult(
            RESULT_OK,
            Intent()
                .putExtra("metric", metric)
                .putExtra("value", raw.trim())
        )

        finish()
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == REQ_CAMERA && resultCode == RESULT_OK) {
            val pulse = data?.getIntExtra("pulse", -1) ?: -1

            if (pulse > 0) {
                input.setText(pulse.toString())

                Toast.makeText(
                    this,
                    "${pulse} bpm",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    companion object {
        private const val REQ_CAMERA = 612
    }
}

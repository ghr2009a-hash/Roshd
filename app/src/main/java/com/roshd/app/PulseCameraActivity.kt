package com.roshd.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.sqrt

/** Experimental camera/flash pulse estimate. It is not a medical device. */
class PulseCameraActivity : Activity() {

    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var worker: Handler? = null

    private lateinit var status: TextView
    private lateinit var countDown: TextView

    private val samples = ArrayList<Pair<Long, Double>>()
    private val peaks = ArrayList<Long>()

    private var startedAt = 0L
    private var measuring = false
    private var finished = false
    private var flashAvailable = false
    private var language = 0

    private fun t(fa: String, en: String, ar: String): String =
        when (language) {
            1 -> ar
            2 -> en
            else -> fa
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        language = intent.getIntExtra("language", 0)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutDirection = if (language == 2) {
                android.view.View.LAYOUT_DIRECTION_LTR
            } else {
                android.view.View.LAYOUT_DIRECTION_RTL
            }

            setPadding(24, 24, 24, 24)
            setBackgroundColor(0xFF101D32.toInt())
        }

        root.addView(TextView(this).apply {
            text = "♥"
            textSize = 100f
            setTextColor(0xFFFF5877.toInt())
        })

        root.addView(TextView(this).apply {
            text = t(
                "اندازه‌گیری آزمایشی نبض",
                "Experimental pulse estimate",
                "تقدير تجريبي للنبض"
            )
            textSize = 21f
            setTextColor(Color.WHITE)
        })

        status = TextView(this).apply {
            text = t(
                "انگشت را بدون فشار روی دوربین و فلش پشت گوشی قرار بده.",
                "Place your finger gently over the rear camera and flash.",
                "ضع إصبعك برفق فوق الكاميرا الخلفية والفلاش."
            )
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 12)
        }

        root.addView(status)

        countDown = TextView(this).apply {
            text = if (language == 0) "۱۵" else "15"
            textSize = 40f
            setTextColor(0xFF8EBBFF.toInt())
        }

        root.addView(countDown)

        root.addView(TextView(this).apply {
            text = t(
                "این روش فقط تخمین تقریبی است و جایگزین دستگاه پزشکی نیست.",
                "This is only an approximate estimate, not a medical device.",
                "هذا تقدير تقريبي فقط وليس بديلاً عن جهاز طبي."
            )
            textSize = 12f
            setTextColor(0xFFCCD5E2.toInt())
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 0)
        })

        root.addView(TextView(this).apply {
            text = t(
                "بازگشت و ورود دستی",
                "Back / enter manually",
                "رجوع / إدخال يدوي"
            )
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(18, 16, 18, 16)

            setOnClickListener {
                setResult(RESULT_CANCELED)
                finish()
            }
        })

        setContentView(root)

        if (
            checkSelfPermission(Manifest.permission.CAMERA) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.CAMERA),
                REQ_CAMERA
            )
        } else {
            startCamera()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (
            requestCode == REQ_CAMERA &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            Toast.makeText(
                this,
                t(
                    "مجوز دوربین داده نشد؛ اندازه‌گیری دستی را انجام بده.",
                    "Camera permission denied; use manual entry.",
                    "لم يتم منح إذن الكاميرا؛ استخدم الإدخال اليدوي."
                ),
                Toast.LENGTH_LONG
            ).show()

            finish()
        }
    }

    private fun startCamera() {
        try {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager

            val id = manager.cameraIdList.firstOrNull { cameraId ->
                val c = manager.getCameraCharacteristics(cameraId)

                c.get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: run {
                status.text = t(
                    "دوربین پشت پیدا نشد.",
                    "Rear camera not found.",
                    "لم يتم العثور على الكاميرا الخلفية."
                )
                return
            }

            flashAvailable =
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

            if (!flashAvailable) {
                status.text = t(
                    "فلش دستگاه در دسترس نیست؛ از اندازه‌گیری دستی استفاده کن.",
                    "Flash is unavailable; use manual entry.",
                    "الفلاش غير متاح؛ استخدم الإدخال اليدوي."
                )
                return
            }

            thread = HandlerThread("RoshdPulseCamera").also {
                it.start()
            }

            worker = Handler(thread!!.looper)

            imageReader = ImageReader.newInstance(
                320,
                240,
                android.graphics.ImageFormat.YUV_420_888,
                3
            ).also { reader ->

                reader.setOnImageAvailableListener({ source ->
                    val image = source.acquireLatestImage()
                        ?: return@setOnImageAvailableListener

                    try {
                        processImage(image)
                    } finally {
                        image.close()
                    }
                }, worker)
            }

            manager.openCamera(
                id,
                object : CameraDevice.StateCallback() {

                    override fun onOpened(device: CameraDevice) {
                        camera = device

                        val builder = device.createCaptureRequest(
                            CameraDevice.TEMPLATE_PREVIEW
                        ).apply {
                            addTarget(imageReader!!.surface)

                            set(
                                CaptureRequest.CONTROL_MODE,
                                CaptureRequest.CONTROL_MODE_AUTO
                            )

                            set(
                                CaptureRequest.FLASH_MODE,
                                CaptureRequest.FLASH_MODE_TORCH
                            )

                            set(
                                CaptureRequest.CONTROL_AE_MODE,
                                CaptureRequest.CONTROL_AE_MODE_ON
                            )
                        }

                        device.createCaptureSession(
                            listOf(imageReader!!.surface),
                            object : CameraCaptureSession.StateCallback() {

                                override fun onConfigured(
                                    s: CameraCaptureSession
                                ) {
                                    session = s

                                    try {
                                        s.setRepeatingRequest(
                                            builder.build(),
                                            null,
                                            worker
                                        )

                                        beginMeasurement()

                                    } catch (_: Exception) {
                                        status.text = t(
                                            "شروع دریافت تصویر ممکن نشد.",
                                            "Could not start image capture.",
                                            "تعذر بدء التقاط الصورة."
                                        )
                                    }
                                }

                                override fun onConfigureFailed(
                                    s: CameraCaptureSession
                                ) {
                                    status.text = t(
                                        "راه‌اندازی دوربین ناموفق بود.",
                                        "Camera setup failed.",
                                        "فشل إعداد الكاميرا."
                                    )
                                }
                            },
                            worker
                        )
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        device.close()
                        camera = null

                        status.text = t(
                            "اتصال دوربین قطع شد.",
                            "Camera disconnected.",
                            "انقطع اتصال الكاميرا."
                        )
                    }

                    override fun onError(
                        device: CameraDevice,
                        error: Int
                    ) {
                        device.close()
                        camera = null

                        status.text = t(
                            "خطای دوربین؛ از ورود دستی استفاده کن.",
                            "Camera error; use manual entry.",
                            "خطأ في الكاميرا؛ استخدم الإدخال اليدوي."
                        )
                    }
                },
                worker
            )

        } catch (_: SecurityException) {
            status.text = t(
                "مجوز دوربین لازم است.",
                "Camera permission is required.",
                "يلزم إذن الكاميرا."
            )

        } catch (_: Exception) {
            status.text = t(
                "دوربین یا فلش برای این روش قابل استفاده نیست.",
                "Camera or flash cannot be used for this method.",
                "لا يمكن استخدام الكاميرا أو الفلاش لهذه الطريقة."
            )
        }
    }

    private fun beginMeasurement() {
        measuring = true
        startedAt = SystemClock.elapsedRealtime()

        runOnUiThread {
            status.text = t(
                "در حال اندازه‌گیری؛ انگشت را ثابت نگه دار.",
                "Measuring; keep your finger still.",
                "جارٍ القياس؛ أبقِ إصبعك ثابتاً."
            )
        }

        val ticker = object : Runnable {
            override fun run() {
                if (!measuring || finished) return

                val elapsed = (
                    (SystemClock.elapsedRealtime() - startedAt) / 1000
                ).toInt()

                val remaining = (15 - elapsed).coerceAtLeast(0)

                runOnUiThread {
                    countDown.text = remaining.toString()
                }

                if (elapsed >= 15) {
                    finishMeasurement()
                } else {
                    worker?.postDelayed(this, 500)
                }
            }
        }

        worker?.post(ticker)
    }

    private fun processImage(image: Image) {
        if (!measuring || finished) return

        val plane = image.planes[0]
        val buffer = plane.buffer

        var sum = 0L
        var count = 0

        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val width = image.width
        val height = image.height

        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        val startY = height / 4
        val endY = height * 3 / 4
        val startX = width / 4
        val endX = width * 3 / 4

        for (y in startY until endY step 4) {
            for (x in startX until endX step 4) {
                val index = y * rowStride + x * pixelStride

                if (index in bytes.indices) {
                    sum += bytes[index].toInt() and 0xFF
                    count++
                }
            }
        }

        if (count > 0) {
            val now = SystemClock.elapsedRealtime()

            samples.add(now to (sum.toDouble() / count))

            while (
                samples.isNotEmpty() &&
                now - samples.first().first > 8000
            ) {
                samples.removeAt(0)
            }

            detectPeaks()
        }
    }

    private fun detectPeaks() {
        if (samples.size < 12) return

        val now = samples.last().first
        val window = samples.takeLast(60).map { it.second }
        val mean = window.average()

        val sd = sqrt(
            window.map {
                (it - mean) * (it - mean)
            }.average().coerceAtLeast(0.0)
        )

        val threshold = (sd * 0.45).coerceAtLeast(0.35)

        val n = samples.size
        val previous = samples[n - 3]
        val peak = samples[n - 2]
        val next = samples[n - 1]

        if (
            peak.second > previous.second &&
            peak.second >= next.second &&
            peak.second > mean + threshold
        ) {
            if (peaks.isEmpty() || peak.first - peaks.last() > 350) {
                peaks.add(peak.first)
            }
        }

        peaks.removeAll {
            now - it > 18_000
        }
    }

    private fun finishMeasurement() {
        if (finished) return

        finished = true
        measuring = false

        val intervals = peaks.zipWithNext { a, b -> b - a }
            .filter { it in 350..1500 }

        val bpm = if (intervals.size >= 3) {
            (60_000.0 / intervals.average()).toInt()
        } else {
            -1
        }

        runOnUiThread {
            if (bpm in 30..220) {
                status.text = t(
                    "تخمین نبض: $bpm ضربان در دقیقه",
                    "Estimated pulse: $bpm bpm",
                    "تقدير النبض: $bpm نبضة في الدقيقة"
                )

                setResult(
                    RESULT_OK,
                    Intent().putExtra("pulse", bpm)
                )

                countDown.text = "$bpm"
                status.postDelayed({ finish() }, 1400)

            } else {
                status.text = t(
                    "سیگنال واضح نبود. انگشت را ثابت‌تر بگذار یا مقدار را دستی وارد کن.",
                    "Signal was unclear. Keep your finger still or enter the value manually.",
                    "الإشارة غير واضحة. ثبّت إصبعك أو أدخل القيمة يدوياً."
                )

                countDown.text = "—"
            }
        }

        stopCamera()
    }

    private fun stopCamera() {
        try {
            session?.stopRepeating()
        } catch (_: Exception) {
        }

        try {
            session?.close()
        } catch (_: Exception) {
        }

        session = null

        try {
            camera?.close()
        } catch (_: Exception) {
        }

        camera = null

        try {
            imageReader?.close()
        } catch (_: Exception) {
        }

        imageReader = null

        thread?.quitSafely()
        thread = null
        worker = null
    }

    override fun onDestroy() {
        stopCamera()
        super.onDestroy()
    }

    companion object {
        private const val REQ_CAMERA = 620
    }
}

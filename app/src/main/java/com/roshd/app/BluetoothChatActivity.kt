package com.roshd.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.Camera
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import java.io.*
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val TEXT = 0
private const val IMAGE = 1
private const val VIDEO = 2
private const val VOICE = 3
private const val OTHER = 4
private const val CALL = 10
private const val ACCEPT = 11
private const val HANGUP = 12
private const val FRAME = 13
private const val SOUND = 14

/** Messenger-style chat and live video call between two paired phones over Bluetooth. */
@Suppress("DEPRECATION")
class BluetoothChatActivity : Activity() {
    private class Packet(val type: Int, val name: String, val size: Long, val open: () -> InputStream, val done: () -> Unit)

    private val serviceId = UUID.fromString("7b0c7f3e-2a4d-4e57-9a51-5f0d3c2b9e10")
    private val limit = 50L * 1024 * 1024
    private val adapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var server: BluetoothServerSocket? = null
    private var socket: BluetoothSocket? = null
    @Volatile private var queue: LinkedBlockingQueue<Packet>? = null
    private val framesWaiting = AtomicInteger()

    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView
    private lateinit var callView: FrameLayout
    private lateinit var remote: ImageView
    private lateinit var local: ImageView
    private lateinit var input: EditText

    private var recorder: MediaRecorder? = null
    private var voiceFile: File? = null
    private var player: MediaPlayer? = null
    private var camera: Camera? = null
    private var texture: SurfaceTexture? = null
    private var track: AudioTrack? = null
    @Volatile private var inCall = false
    private var saving: File? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun shape(color: Long, radius: Int = 20) = GradientDrawable().apply { setColor(color.toInt()); cornerRadius = dp(radius).toFloat() }
    private fun chip(t: String, color: Long, f: () -> Unit) = TextView(this).apply {
        text = t
        textSize = 18f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setPadding(dp(12), dp(9), dp(12), dp(9))
        background = shape(color)
        setOnClickListener { f() }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF0F0B22.toInt()) }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(0xFF2A2056.toInt()) }
        status = TextView(this).apply { text = "چت نزدیک\nوصل نیست"; textSize = 15f; setTextColor(Color.WHITE) }
        header.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(chip("📹", 0xFF7C5CFF) { startCall() })
        header.addView(View(this), dp(8), 1)
        header.addView(chip("🔗", 0xFF3B2E74) { connectMenu() })
        root.addView(header)

        messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(10), dp(10), dp(10)) }
        scroll = ScrollView(this).apply { addView(messages) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(8)) }
        bar.addView(chip("📎", 0xFF2A2056) { attach() })
        input = EditText(this).apply { hint = "پیام..."; maxLines = 4; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); background = shape(0xFF2A2056); setPadding(dp(14), dp(10), dp(14), dp(10)) }
        bar.addView(input, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(5), 0, dp(5), 0) })
        var mic: TextView? = null
        mic = chip("🎤", 0xFF2A2056) { voice(mic!!) }
        bar.addView(mic)
        bar.addView(View(this), dp(5), 1)
        bar.addView(chip("➤", 0xFF7C5CFF) {
            val text = input.text.toString().trim().take(5000)
            if (text.isNotEmpty()) {
                val bytes = text.toByteArray()
                send(TEXT, "", bytes.size.toLong(), { ByteArrayInputStream(bytes) }) { bubble(true, label(text)); input.setText("") }
            }
        })
        root.addView(bar)

        callView = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); visibility = View.GONE; isClickable = true }
        remote = ImageView(this)
        local = ImageView(this)
        callView.addView(remote, FrameLayout.LayoutParams(-1, -1))
        callView.addView(local, FrameLayout.LayoutParams(dp(110), dp(150), Gravity.TOP or Gravity.RIGHT))
        callView.addView(chip("پایان تماس", 0xFFE5484D) { endCall(true) }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(40) })

        setContentView(FrameLayout(this).apply { addView(root); addView(callView) })
        allowed()
    }

    private fun allowed(): Boolean {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 31) needed.add(Manifest.permission.BLUETOOTH_CONNECT)
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) return true
        requestPermissions(missing.toTypedArray(), 1)
        return false
    }

    private fun connectMenu() {
        if (!allowed()) return
        val a = adapter ?: return toast("این گوشی بلوتوث ندارد.")
        if (!a.isEnabled) { startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return }
        val devices = a.bondedDevices.toList()
        val items = listOf("⏳ منتظر اتصال می‌مانم", "⚙ جفت‌کردن گوشی جدید") + devices.map { "📱 " + (it.name ?: it.address) }
        AlertDialog.Builder(this).setItems(items.toTypedArray()) { _, i ->
            if (i == 1) { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)); return@setItems }
            disconnect()
            state(if (i == 0) "منتظر اتصال..." else "در حال اتصال...")
            thread {
                runCatching {
                    val s = if (i == 0) {
                        val listener = a.listenUsingRfcommWithServiceRecord("RoshdChat", serviceId)
                        server = listener
                        listener.accept().also { listener.close() }
                    } else devices[i - 2].createRfcommSocketToServiceRecord(serviceId).also { socket = it; it.connect() }
                    run(s)
                }.onFailure { state("وصل نیست"); runOnUiThread { endCall(false) } }
            }
        }.show()
    }

    /** Writes from one queue thread and reads on the current thread until the link drops. */
    private fun run(s: BluetoothSocket) {
        socket = s
        val mine = LinkedBlockingQueue<Packet>()
        queue = mine
        val out = DataOutputStream(BufferedOutputStream(s.outputStream))
        thread {
            runCatching {
                while (queue === mine) {
                    val p = mine.take()
                    p.open().use { data ->
                        out.writeByte(p.type)
                        out.writeUTF(p.name)
                        out.writeLong(p.size)
                        copy(data, out, p.size)
                        out.flush()
                    }
                    runOnUiThread(p.done)
                }
            }.onFailure { runCatching { s.close() } }
        }
        state("✅ وصل شد")
        val inp = DataInputStream(BufferedInputStream(s.inputStream))
        while (true) {
            val type = inp.readByte().toInt()
            val name = inp.readUTF().take(100)
            val size = inp.readLong()
            val isFile = type in IMAGE..OTHER
            if (size < 0 || size > if (isFile) limit else 300_000L) throw IOException("bad size")
            if (isFile) {
                val ext = name.substringAfterLast('.', "bin").filter { it.isLetterOrDigit() }.take(6)
                val file = File(filesDir, "bt_${System.nanoTime()}.$ext")
                file.outputStream().use { copy(inp, it, size) }
                runOnUiThread { showFile(false, type, file, name) }
            } else {
                val bytes = ByteArray(size.toInt())
                inp.readFully(bytes)
                if (type == SOUND) { if (inCall) track?.write(bytes, 0, bytes.size, AudioTrack.WRITE_NON_BLOCKING) }
                else if (type == FRAME) {
                    val image = decode(bytes, name)
                    runOnUiThread { remote.setImageBitmap(image) }
                } else runOnUiThread {
                    when (type) {
                        TEXT -> bubble(false, label(String(bytes)))
                        CALL -> AlertDialog.Builder(this).setTitle("📹 تماس تصویری").setCancelable(false)
                            .setPositiveButton("پاسخ") { _, _ -> if (allowed()) { signal(ACCEPT); beginCall() } else signal(HANGUP) }
                            .setNegativeButton("رد") { _, _ -> signal(HANGUP) }.show()
                        ACCEPT -> beginCall()
                        HANGUP -> { endCall(false); toast("تماس پایان یافت.") }
                    }
                }
            }
        }
    }

    private fun copy(from: InputStream, to: OutputStream, size: Long) {
        val buffer = ByteArray(8192)
        var left = size
        while (left > 0) {
            val n = from.read(buffer, 0, minOf(left, 8192L).toInt())
            if (n < 0) throw EOFException()
            to.write(buffer, 0, n)
            left -= n
        }
    }

    private fun send(type: Int, name: String, size: Long, open: () -> InputStream, done: () -> Unit = {}) {
        val q = queue ?: return toast("اول با دکمه‌ی 🔗 وصل شو.")
        q.put(Packet(type, name, size, open, done))
    }

    private fun signal(type: Int) = send(type, "", 0, { ByteArrayInputStream(ByteArray(0)) })

    private fun sendFile(type: Int, file: File) = send(type, file.name, file.length(), { file.inputStream() }) { showFile(true, type, file, file.name) }

    private fun attach() {
        val kinds = arrayOf("🖼 عکس", "🎬 ویدیو", "🎵 صدا", "📄 فایل")
        val mimes = arrayOf("image/*", "video/*", "audio/*", "*/*")
        AlertDialog.Builder(this).setItems(kinds) { _, i ->
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType(mimes[i]).addCategory(Intent.CATEGORY_OPENABLE), i + 1)
        }.show()
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val uri = data?.data
        if (result != RESULT_OK || uri == null) return
        if (code == 9) {
            val source = saving ?: return
            runCatching { contentResolver.openOutputStream(uri)!!.use { o -> source.inputStream().use { it.copyTo(o) } } }
                .onSuccess { toast("ذخیره شد.") }.onFailure { toast("ذخیره نشد.") }
            return
        }
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "file"
        thread {
            runCatching {
                // A private copy gives an exact size and stays readable after the picker closes.
                val file = File(filesDir, "bt_${System.nanoTime()}_" + name.takeLast(40).replace('/', '_'))
                contentResolver.openInputStream(uri)!!.use { i -> file.outputStream().use { i.copyTo(it) } }
                if (file.length() > limit) { file.delete(); runOnUiThread { toast("حداکثر ۵۰ مگابایت.") } }
                else runOnUiThread { sendFile(code, file) }
            }.onFailure { runOnUiThread { toast("فایل خوانده نشد.") } }
        }
    }

    private fun voice(button: TextView) {
        if (!allowed() || inCall) return
        val active = recorder
        if (active == null) {
            if (queue == null) return toast("اول وصل شو.")
            runCatching {
                val file = File(filesDir, "voice_${System.currentTimeMillis()}.m4a")
                recorder = MediaRecorder().apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setOutputFile(file.absolutePath)
                    prepare()
                    start()
                }
                voiceFile = file
                button.text = "⏹"
            }.onFailure { recorder?.release(); recorder = null; toast("ضبط نشد.") }
        } else {
            val ok = runCatching { active.stop() }.isSuccess
            active.release()
            recorder = null
            button.text = "🎤"
            if (ok) voiceFile?.let { sendFile(VOICE, it) }
        }
    }

    private fun label(t: String) = TextView(this).apply {
        text = t
        textSize = 16f
        setTextColor(Color.WHITE)
        maxWidth = resources.displayMetrics.widthPixels * 3 / 4
    }

    private fun bubble(mine: Boolean, content: View) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(8), dp(13), dp(6))
            background = shape(if (mine) 0xFF6D4AE8 else 0xFF2A2056, 18)
            addView(content)
            addView(TextView(context).apply { text = SimpleDateFormat("HH:mm", Locale.US).format(Date()) + if (mine) " ✓" else ""; textSize = 10f; setTextColor(0xFFCFC6F5.toInt()) })
        }
        messages.addView(box, LinearLayout.LayoutParams(-2, -2).apply { gravity = if (mine) Gravity.RIGHT else Gravity.LEFT; bottomMargin = dp(6) })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun save(file: File, name: String) {
        saving = file
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, name), 9)
    }

    private fun showFile(mine: Boolean, type: Int, file: File, name: String) {
        val view: View = if (type == IMAGE) ImageView(this).apply {
            setImageBitmap(BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 4 }))
            adjustViewBounds = true
            maxWidth = dp(240)
            maxHeight = dp(300)
        } else label(when (type) { VIDEO -> "▶ ویدیو\n"; VOICE -> "▶ پیام صوتی\n"; else -> "📄 " } + name)
        view.setOnClickListener {
            if (type == VOICE) {
                player?.release()
                player = runCatching { MediaPlayer().apply { setDataSource(file.path); prepare(); start() } }.getOrNull()
            } else if (type == VIDEO) {
                val video = VideoView(this).apply { setVideoURI(Uri.fromFile(file)); minimumHeight = dp(300) }
                val dialog = AlertDialog.Builder(this).setView(video).show()
                video.setOnCompletionListener { dialog.dismiss() }
                video.start()
            } else save(file, name)
        }
        view.setOnLongClickListener { save(file, name); true }
        bubble(mine, view)
    }

    private fun startCall() {
        if (!allowed()) return
        if (queue == null) return toast("اول وصل شو.")
        signal(CALL)
        toast("در حال زنگ زدن...")
    }

    private fun beginCall() {
        if (inCall) return
        inCall = true
        callView.visibility = View.VISIBLE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.isSpeakerphoneOn = true
        runCatching {
            val size = maxOf(AudioRecord.getMinBufferSize(8000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 3200)
            val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 8000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(mic.audioSessionId)?.setEnabled(true)
            track = AudioTrack(AudioManager.STREAM_VOICE_CALL, 8000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, size, AudioTrack.MODE_STREAM).apply { play() }
            mic.startRecording()
            thread {
                val buffer = ByteArray(1600)
                while (inCall) {
                    val n = mic.read(buffer, 0, buffer.size)
                    if (n <= 0) break
                    val copy = buffer.copyOf(n)
                    queue?.put(Packet(SOUND, "", n.toLong(), { ByteArrayInputStream(copy) }, {}))
                }
                mic.release()
            }
        }.onFailure { toast("میکروفون باز نشد.") }
        runCatching { openCamera() }.onFailure { toast("دوربین باز نشد.") }
    }

    private fun openCamera() {
        val info = Camera.CameraInfo()
        var id = 0
        for (i in 0 until Camera.getNumberOfCameras()) {
            Camera.getCameraInfo(i, info)
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) { id = i; break }
        }
        Camera.getCameraInfo(id, info)
        val rotation = info.orientation.toString()
        val c = Camera.open(id)
        camera = c
        val params = c.parameters
        val size = params.supportedPreviewSizes.filter { it.width >= 320 }.minByOrNull { it.width * it.height } ?: params.previewSize
        params.setPreviewSize(size.width, size.height)
        c.parameters = params
        texture = SurfaceTexture(10).also { c.setPreviewTexture(it) }
        var last = 0L
        c.setPreviewCallback { data, _ ->
            val now = System.currentTimeMillis()
            // Frames are skipped while one is still queued, so the picture never lags behind.
            if (now - last >= 140 && framesWaiting.get() == 0) {
                last = now
                val jpeg = ByteArrayOutputStream()
                YuvImage(data, ImageFormat.NV21, size.width, size.height, null).compressToJpeg(Rect(0, 0, size.width, size.height), 35, jpeg)
                val bytes = jpeg.toByteArray()
                local.setImageBitmap(decode(bytes, rotation))
                queue?.let {
                    framesWaiting.incrementAndGet()
                    it.put(Packet(FRAME, rotation, bytes.size.toLong(), { ByteArrayInputStream(bytes) }, { framesWaiting.decrementAndGet() }))
                }
            }
        }
        c.startPreview()
    }

    private fun decode(bytes: ByteArray, rotation: String): Bitmap? {
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val matrix = Matrix().apply { postRotate(rotation.toFloatOrNull() ?: 0f) }
        return Bitmap.createBitmap(image, 0, 0, image.width, image.height, matrix, true)
    }

    private fun endCall(tell: Boolean) {
        if (!inCall) return
        inCall = false
        if (tell) signal(HANGUP)
        camera?.setPreviewCallback(null)
        camera?.release()
        camera = null
        framesWaiting.set(0)
        track?.release()
        track = null
        (getSystemService(AUDIO_SERVICE) as AudioManager).mode = AudioManager.MODE_NORMAL
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        callView.visibility = View.GONE
    }

    private fun state(t: String) = runOnUiThread { status.text = "چت نزدیک\n$t" }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

    private fun disconnect() {
        queue = null
        runCatching { server?.close() }
        runCatching { socket?.close() }
        framesWaiting.set(0)
    }

    override fun onBackPressed() {
        if (inCall) endCall(true) else super.onBackPressed()
    }

    override fun onStop() {
        super.onStop()
        endCall(true)
    }

    override fun onDestroy() {
        super.onDestroy()
        recorder?.release()
        player?.release()
        disconnect()
    }
}

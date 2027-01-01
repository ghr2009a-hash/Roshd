package com.roshd.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.*
import java.io.*
import java.util.UUID
import kotlin.concurrent.thread

/** Text, photo and video chat between two paired phones over classic Bluetooth. */
class BluetoothChatActivity : Activity() {
    private val serviceId = UUID.fromString("7b0c7f3e-2a4d-4e57-9a51-5f0d3c2b9e10")
    private val maxSize = 50L * 1024 * 1024
    private val adapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var server: BluetoothServerSocket? = null
    private var socket: BluetoothSocket? = null
    private var out: DataOutputStream? = null
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 32, 24, 24) }
        fun button(parent: LinearLayout, t: String, f: () -> Unit) =
            parent.addView(Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } })
        status = TextView(this).apply { text = "اول دو گوشی را در تنظیمات بلوتوث جفت کنید."; textSize = 15f }
        root.addView(status)
        button(root, "تنظیمات بلوتوث (جفت‌کردن)") { startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) }
        button(root, "منتظر اتصال می‌مانم") { if (ready()) listen() }
        button(root, "وصل شدن به گوشی دیگر") { if (ready()) choose() }
        messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply { addView(messages) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val input = EditText(this).apply { hint = "پیام..." }
        root.addView(input)
        val row = LinearLayout(this)
        button(row, "ارسال") {
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) {
                val bytes = text.toByteArray().take(20000).toByteArray()
                send(0, bytes.size.toLong(), { ByteArrayInputStream(bytes) }) { showText("من: $text"); input.setText("") }
            }
        }
        button(row, "عکس") { pick("image/*", 1) }
        button(row, "فیلم") { pick("video/*", 2) }
        root.addView(row)
        setContentView(root)
        ready()
    }

    private fun ready(): Boolean {
        val a = adapter ?: return false.also { status.text = "این گوشی بلوتوث ندارد." }
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
            return false
        }
        if (!a.isEnabled) {
            startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return false
        }
        return true
    }

    private fun listen() {
        close()
        status.text = "منتظر اتصال... حالا در گوشی دیگر «وصل شدن» را بزنید."
        thread {
            runCatching {
                val s = adapter!!.listenUsingRfcommWithServiceRecord("RoshdChat", serviceId)
                server = s
                val client = s.accept()
                s.close()
                receive(client)
            }.onFailure { state("اتصال قطع شد.") }
        }
    }

    private fun choose() {
        val devices = adapter!!.bondedDevices.toList()
        if (devices.isEmpty()) { status.text = "هیچ گوشی جفت‌شده‌ای نیست."; return }
        AlertDialog.Builder(this).setItems(devices.map { it.name ?: it.address }.toTypedArray()) { _, i ->
            close()
            status.text = "در حال اتصال..."
            thread {
                runCatching {
                    val s = devices[i].createRfcommSocketToServiceRecord(serviceId)
                    socket = s
                    s.connect()
                    receive(s)
                }.onFailure { state("اتصال برقرار نشد یا قطع شد.") }
            }
        }.show()
    }

    private fun receive(s: BluetoothSocket) {
        socket = s
        out = DataOutputStream(BufferedOutputStream(s.outputStream))
        state("✅ وصل شد")
        val input = DataInputStream(BufferedInputStream(s.inputStream))
        while (true) {
            val type = input.readByte().toInt()
            val size = input.readLong()
            if (type !in 0..2 || size < 0 || size > if (type == 0) 100000L else maxSize) throw IOException("bad data")
            if (type == 0) {
                val bytes = ByteArray(size.toInt())
                input.readFully(bytes)
                runOnUiThread { showText("دوستم: " + String(bytes)) }
            } else {
                val file = File(filesDir, "bt_${System.currentTimeMillis()}" + if (type == 1) ".jpg" else ".mp4")
                state("در حال دریافت...")
                file.outputStream().use { copy(input, it, size) }
                state("✅ وصل شد")
                runOnUiThread { showFile(type, Uri.fromFile(file), "دوستم") }
            }
        }
    }

    private fun copy(from: InputStream, to: OutputStream, size: Long) {
        val buffer = ByteArray(8192)
        var left = size
        while (left > 0) {
            val n = from.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (n < 0) throw EOFException()
            to.write(buffer, 0, n)
            left -= n
        }
    }

    private fun send(type: Int, size: Long, open: () -> InputStream, done: () -> Unit) {
        val stream = out ?: return Toast.makeText(this, "هنوز وصل نیستی.", Toast.LENGTH_SHORT).show()
        thread {
            runCatching {
                synchronized(stream) {
                    open().use {
                        stream.writeByte(type)
                        stream.writeLong(size)
                        copy(it, stream, size)
                        stream.flush()
                    }
                }
            }.onSuccess { runOnUiThread(done) }.onFailure { close(); state("ارسال ناموفق بود؛ دوباره وصل شوید.") }
        }
    }

    private fun pick(type: String, code: Int) {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE), code)
    }

    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        val uri = data?.data
        if (result != RESULT_OK || uri == null) return
        val size = runCatching { contentResolver.openAssetFileDescriptor(uri, "r")!!.use { it.length } }.getOrDefault(-1L)
        if (size <= 0 || size > maxSize) {
            Toast.makeText(this, "فایل باید کمتر از ۵۰ مگابایت و روی خود گوشی باشد.", Toast.LENGTH_LONG).show()
            return
        }
        status.text = "در حال ارسال..."
        send(code, size, { contentResolver.openInputStream(uri)!! }) {
            status.text = "✅ وصل شد"
            showFile(code, uri, "من")
        }
    }

    private fun state(text: String) = runOnUiThread { status.text = text }

    private fun add(view: View) {
        messages.addView(view)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun showText(text: String) = add(TextView(this).apply { this.text = text; textSize = 16f; setPadding(8, 12, 8, 12) })

    private fun showFile(type: Int, uri: Uri, who: String) {
        if (type == 1) {
            showText("$who:")
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bitmap = runCatching { contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) } }.getOrNull()
            add(ImageView(this).apply { setImageBitmap(bitmap); adjustViewBounds = true; maxHeight = 600 })
        } else {
            add(Button(this).apply {
                text = "▶ فیلم از $who"
                setOnClickListener {
                    val video = VideoView(this@BluetoothChatActivity).apply { setVideoURI(uri); minimumHeight = 600 }
                    val dialog = AlertDialog.Builder(this@BluetoothChatActivity).setView(video).show()
                    video.setOnCompletionListener { dialog.dismiss() }
                    video.start()
                }
            })
        }
    }

    private fun close() {
        out = null
        runCatching { server?.close() }
        runCatching { socket?.close() }
    }

    override fun onDestroy() {
        super.onDestroy()
        close()
    }
}

package com.roshd.app

import android.content.Context
import android.media.*
import android.net.Uri
import android.os.*
import kotlin.math.*

/** 100 instrumental tracks synthesized on the phone, plus the user's own files. */
object Music {
    private val handler = Handler(Looper.getMainLooper())
    private var synth: AudioTrack? = null
    private var file: MediaPlayer? = null
    private var index = -1
    private var turn = 0

    fun prefs(c: Context) = c.getSharedPreferences("roshd_database", Context.MODE_PRIVATE)
    fun userFiles(c: Context) = prefs(c).getString("music_files", "")!!.split("\n").filter { it.isNotBlank() }
    fun off(c: Context) = prefs(c).getString("music_off", "")!!.split("\n").toSet()
    fun name(id: String) = if (id.startsWith("#")) "آهنگ ${id.drop(1)}" else Uri.decode(id).substringAfterLast('/')
    fun all(c: Context): List<String> {
        val built = (1..100).map { "#$it" }
        return when (prefs(c).getInt("music_mode", 2)) { 0 -> built; 1 -> userFiles(c); else -> built + userFiles(c) }
    }

    fun start(c: Context) { if (synth == null && file == null) next(c) }

    fun next(c: Context) {
        stop()
        val p = prefs(c)
        if (!p.getBoolean("music_on", false)) return
        val list = all(c) - off(c)
        if (list.isEmpty()) return
        index = if (p.getBoolean("music_shuffle", true)) list.indices.random() else (index + 1) % list.size
        val id = list[index]
        val volume = p.getInt("music_volume", 50) / 100f
        val app = c.applicationContext
        val mine = ++turn
        if (id.startsWith("#")) {
            Thread {
                val pcm = compose(id.drop(1).toInt())
                handler.post {
                    if (mine != turn) return@post
                    synth = AudioTrack(AudioManager.STREAM_MUSIC, 22050, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, pcm.size * 2, AudioTrack.MODE_STATIC).apply {
                        write(pcm, 0, pcm.size)
                        setLoopPoints(0, pcm.size, 3)
                        setVolume(volume)
                        play()
                    }
                    handler.postDelayed({ next(app) }, pcm.size * 4000L / 22050)
                }
            }.start()
        } else {
            file = runCatching {
                MediaPlayer().apply {
                    setDataSource(app, Uri.parse(id))
                    prepare()
                    setVolume(volume, volume)
                    setOnCompletionListener { next(app) }
                    start()
                }
            }.getOrNull()
        }
    }

    /** The seed picks key, scale, tempo and melody, so each number sounds the same every time. */
    private fun compose(seed: Int): ShortArray {
        val r = java.util.Random(seed * 7919L)
        val scales = listOf(intArrayOf(0, 2, 4, 7, 9), intArrayOf(0, 3, 5, 7, 10), intArrayOf(0, 2, 3, 7, 8), intArrayOf(0, 2, 5, 7, 9))
        val scale = scales[seed % 4]
        val root = 196.0 * 2.0.pow(r.nextInt(12) / 12.0)
        val beat = (22050 * (0.3 + r.nextInt(30) / 100.0)).toInt()
        val out = ShortArray(beat * 32)
        var step = 2
        for (n in 0 until 32) {
            step = (step + r.nextInt(5) - 2).coerceIn(0, 9)
            val f = root * 2.0.pow((scale[step % 5] + 12 * (step / 5)) / 12.0)
            val bass = root / 2 * 2.0.pow(scale[(n / 8 * 2) % 5] / 12.0)
            for (i in 0 until beat) {
                val t = i / 22050.0
                val fade = min(1.0, t * 40) * (1 - i.toDouble() / beat)
                val v = sin(2 * PI * f * t) * fade * 0.35 + sin(2 * PI * bass * t) * fade * 0.2
                out[n * beat + i] = (v * 32767).toInt().toShort()
            }
        }
        return out
    }

    fun stop() {
        turn++
        handler.removeCallbacksAndMessages(null)
        synth?.release()
        synth = null
        file?.release()
        file = null
    }
}

package com.pitwall.overlay

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/** เสียงวิศวกร: สร้างเสียงพูดเป็นไฟล์ ใส่เอฟเฟกต์วิทยุ แล้วเล่น */
class EngineerVoice(private val ctx: Context, private val prefs: Prefs, private val onReady: (EngineerVoice) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private var player: MediaPlayer? = null
    private var ready = false
    private var closed = false
    private var job = 0
    private var done: (() -> Unit)? = null
    private val timeout = Runnable { finish(job) }
    private lateinit var tts: TextToSpeech
    private fun pack(name: String) = try { ClipVoice(ctx.assets.open("$name.txt"), ctx.assets.open("$name.ulaw")) } catch (e: Exception) { null }
    private val miles by lazy { pack(Prefs.MILES) }
    private val archie by lazy { pack(Prefs.ARCHIE) }
    /** เสียงคนขับ อัดทีละประโยคทั้งประโยค */
    private val driverBank by lazy { pack("driver") }

    var thai = prefs.thai; private set

    init {
        tts = TextToSpeech(ctx) { status -> main.post {
            if (!closed) {
                ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    tts.setAudioAttributes(attrs)
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { main.post { spoken(id) } }
                        @Deprecated("Deprecated in Java")
                        override fun onError(id: String?) { main.post { failed(id) } }
                    })
                    applySettings()
                }
                onReady(this)
            }
        } }
    }

    fun voices(): List<Voice> {
        if (!ready) return emptyList()
        val lang = if (thai) "th" else "en"
        val all = try { tts.voices } catch (e: Exception) { null } ?: return emptyList()
        return all.filter { it.locale.language == lang && it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true }
            .sortedWith(compareBy({ if (it.locale.country == "GB" || thai) 0 else 1 }, { it.name }))
    }

    fun applySettings() {
        thai = prefs.thai
        if (!ready) return
        if (thai && tts.setLanguage(Locale("th", "TH")) < TextToSpeech.LANG_AVAILABLE) thai = false
        if (!thai) tts.setLanguage(Locale.UK)
        voices().firstOrNull { it.name == prefs.voice(thai) }?.let { tts.setVoice(it) }
        tts.setPitch(prefs.pitch)
        tts.setSpeechRate(1.12f)
    }

    /** พูดหนึ่งประโยค แล้วเรียก onDone เสมอไม่ว่าจะสำเร็จหรือไม่ */
    fun speak(r: Radio, onDone: () -> Unit) {
        stop()
        val id = ++job
        done = onDone
        main.postDelayed(timeout, 30000)
        // นักขับใช้คลิปของตัวเองเสมอ แม้วิศวกรจะตั้งเป็นเสียงของเครื่อง
        val driver = r.speaker == DRIVER && !prefs.thai
        if (prefs.clipVoice() != null || driver) {
            val old = prefs.clipVoice() == Prefs.ARCHIE; val fx = prefs.radioFx
            thread {
                val f = file(id)
                val ok = try {
                    val pcm = if (driver) driverBank?.speak(r.en) else ((if (old) archie?.speak(r.en) else null) ?: miles?.speak(r.en))
                    pcm?.let { f.writeBytes(RadioFx.writeWav(if (fx) RadioFx.apply(it) else it)) } != null
                } catch (e: Exception) { false }
                main.post { if (id == job && !closed) { if (ok) play(f, id) else deviceSpeak(r, id) } }
            }
            return
        }
        deviceSpeak(r, id)
    }

    private fun deviceSpeak(r: Radio, id: Int) {
        if (!ready) return
        val text = if (thai) r.th else r.en
        val ok = if (prefs.radioFx) tts.synthesizeToFile(text, null, file(id), "fx$id") else tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "plain$id")
        if (ok != TextToSpeech.SUCCESS) finish(id)
    }

    private fun file(id: Int) = File(ctx.cacheDir, "radio${id % 4}.wav")

    private fun spoken(id: String?) {
        if (id == "plain$job") return finish(job)
        if (id != "fx$job") return
        val n = job
        thread {
            val f = file(n)
            val ok = try {
                RadioFx.readWav(f.readBytes())?.let { f.writeBytes(RadioFx.writeWav(RadioFx.apply(it))) } != null
            } catch (e: Exception) { false }
            main.post { if (n == job && !closed) { if (ok) play(f, n) else finish(n) } }
        }
    }

    private fun play(f: File, n: Int) {
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setDataSource(f.path)
                setOnCompletionListener { finish(n) }
                setOnErrorListener { _, _, _ -> finish(n); true }
                prepare(); start()
            }
        } catch (e: Exception) { finish(n) }
    }

    /** เสียงแบบออนไลน์ใช้ไม่ได้ตอนไม่มีเน็ต ข้ามประโยคนี้ไป ไม่ให้คิวค้าง */
    private fun failed(id: String?) { if (id == "fx$job" || id == "plain$job") finish(job) }

    private fun finish(n: Int) {
        if (n != job) return
        main.removeCallbacks(timeout)
        player?.release(); player = null
        val d = done; done = null
        if (!closed) d?.invoke()
    }

    fun stop() {
        main.removeCallbacks(timeout)
        done = null; job++
        player?.release(); player = null
        if (ready) tts.stop()
    }

    fun close() { stop(); closed = true; tts.shutdown() }
}

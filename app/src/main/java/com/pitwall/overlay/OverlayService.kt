package com.pitwall.overlay

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.display.*
import android.media.*
import android.media.projection.*
import android.os.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.DisplayMetrics
import android.view.*
import android.widget.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

class OverlayService : Service(), TextToSpeech.OnInitListener {

    private lateinit var wm: WindowManager
    private lateinit var rootView: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var bubble: TextView
    private lateinit var mainTxt: TextView
    private lateinit var subTxt: TextView
    private lateinit var radioTxt: TextView
    private lateinit var statusTxt: TextView

    private var tts: TextToSpeech? = null
    private var projection: MediaProjection? = null
    private var vDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var prefs: Prefs
    private lateinit var engine: RaceEngine
    private val carIcon = CarIcon()
    private var readingAge = false
    private lateinit var radioBox: RadioBox
    private var ttsReady = false
    private var useThai = true
    private val queue = ArrayDeque<Radio>()
    private var talking = false
    private val hideBox = Runnable { radioBox.hide() }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val voiceAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(voiceAttrs).build()
    private var scanning = false
    private var busy = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        useThai = prefs.thai
        engine = RaceEngine(prefs.driver)
        buildHud()
        radioBox = RadioBox(this, wm, prefs.team, prefs.driver, prefs.color)
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val chId = "pitwall_hud"
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(chId, "Pitwall HUD", NotificationManager.IMPORTANCE_LOW)
        )
        val notif = Notification.Builder(this, chId)
            .setContentTitle("Pitwall Monoposto Sync")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(1, notif)
        }

        val code = intent?.getIntExtra("RESULT_CODE", Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("DATA", Intent::class.java)
        } else {
            @Suppress("DEPRECATION") intent?.getParcelableExtra("DATA")
        }

        if (code == Activity.RESULT_OK && data != null && projection == null) {
            try {
                val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                projection = mgr.getMediaProjection(code, data)
                projection?.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        scanning = false
                        handler.removeCallbacksAndMessages(null)
                        vDisplay?.release()
                        reader?.close()
                        statusTxt.text = "👁️ STOPPED  "
                        statusTxt.setTextColor(Color.LTGRAY)
                    }
                }, handler)

                // สร้างกล้องครั้งเดียวด้วยขนาดด้านยาวสุด (รองรับทั้งแนวตั้งและแนวนอนโดยไม่ต้องสร้างใหม่)
                val m = DisplayMetrics()
                @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
                val maxSide = maxOf(m.widthPixels, m.heightPixels).coerceAtLeast(720)
                reader = ImageReader.newInstance(maxSide, maxSide, PixelFormat.RGBA_8888, 2)
                vDisplay = projection?.createVirtualDisplay(
                    "PitwallCap", maxSide, maxSide, m.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, handler
                )

                scanning = true
                statusTxt.text = "👁️ MONOPOSTO SYNC  "
                statusTxt.setTextColor(Color.parseColor("#00D2BE"))
                loopScan()
            } catch (e: Exception) {
                radioTxt.text = "⚠️ โหมดกดมือ (กล้องถูกจำกัด)"
            }
        }
        return START_NOT_STICKY
    }

    override fun onInit(status: Int) {
        val t = tts
        if (status == TextToSpeech.SUCCESS && t != null) {
            if (useThai && t.setLanguage(Locale("th", "TH")) < TextToSpeech.LANG_AVAILABLE) {
                useThai = false
                Toast.makeText(this, "เครื่องนี้ไม่มีเสียงไทย จะใช้เสียงอังกฤษแทน", Toast.LENGTH_LONG).show()
            }
            if (!useThai) t.setLanguage(Locale.UK)
            t.setAudioAttributes(voiceAttrs)
            t.setSpeechRate(1.1f)
            t.setPitch(0.9f)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { handler.post { finishTalking() } }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { handler.post { finishTalking() } }
            })
            ttsReady = true
        }
        say(Radio("เช็กวิทยุ วิศวกรพร้อมแล้ว", "Radio check. Your engineer is ready."))
    }

    private fun say(r: Radio) {
        // เรื่องด่วนแทรกหน้าคิวและทิ้งเรื่องทั่วไปที่ค้างอยู่
        if (r.urgent) queue.removeAll { !it.urgent }
        if (queue.size < 3) queue.addLast(r)
        nextRadio()
    }

    private fun nextRadio() {
        if (talking) return
        val r = queue.removeFirstOrNull() ?: return
        talking = true
        val text = if (useThai) r.th else r.en
        handler.removeCallbacks(hideBox)
        radioBox.show(text)
        radioTxt.text = "📻 $text"
        audio.requestAudioFocus(focus)
        val ok = ttsReady && tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "radio") == TextToSpeech.SUCCESS
        if (!ok) handler.postDelayed({ finishTalking() }, 4000)
    }

    private fun finishTalking() {
        if (!talking) return
        talking = false
        audio.abandonAudioFocusRequest(focus)
        handler.postDelayed(hideBox, 1200)
        nextRadio()
    }

    private fun loopScan() {
        if (!scanning) return
        handler.postDelayed({
            scanFrame()
            loopScan()
        }, 1200)
    }

    private fun scanFrame() {
        if (busy) return
        val img = try { reader?.acquireLatestImage() } catch (e: Exception) { null } ?: return
        busy = true
        try {
            val p = img.planes[0]
            val pad = p.rowStride - p.pixelStride * img.width
            val raw = Bitmap.createBitmap(img.width + pad / p.pixelStride, img.height, Bitmap.Config.ARGB_8888)
            raw.copyPixelsFromBuffer(p.buffer)
            val full = Bitmap.createBitmap(raw, 0, 0, img.width, img.height)
            raw.recycle()

            // สแกนทั้งภาพแบบย่อส่วนที่อ่านชัด ปลอดภัยไม่ติดขอบจอเมื่อหมุนเครื่อง
            val input = InputImage.fromBitmap(full, 0)
            ocr.process(input)
                .addOnSuccessListener { res ->
                    readScreen(res, full)
                    full.recycle()
                    busy = false
                }
                .addOnFailureListener {
                    full.recycle()
                    busy = false
                }
        } catch (e: Exception) {
            busy = false
        } finally {
            img.close()
        }
    }

    /** ตัดข้อความจากหน้าต่างของเราเองออกก่อน ไม่งั้นแอปจะอ่านตัวเลขของตัวเอง */
    private fun readScreen(res: Text, frame: Bitmap) {
        if (!scanning) return
        val m = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        val dx = (frame.width - m.widthPixels) / 2
        val dy = (frame.height - m.heightPixels) / 2
        val own = listOf(rootView, radioBox.view).filter { it.visibility == View.VISIBLE && it.width > 0 }.map {
            val p = IntArray(2); it.getLocationOnScreen(p)
            Rect(p[0] + dx, p[1] + dy, p[0] + dx + it.width, p[1] + dy + it.height)
        }
        val lines = res.textBlocks.flatMap { it.lines }.filter { l ->
            val b = l.boundingBox
            b == null || own.none { it.contains(b.centerX(), b.centerY()) }
        }
        val words = lines.flatMap { it.elements }.mapNotNull { e ->
            e.boundingBox?.let { Word(e.text.uppercase(Locale.US), it.left, it.top, it.right, it.bottom) }
        }
        val px = IntArray(frame.width * frame.height)
        frame.getPixels(px, 0, frame.width, 0, 0, frame.width, frame.height)
        val pixel = { x: Int, y: Int -> if (x in 0 until frame.width && y in 0 until frame.height) px[y * frame.width + x] else 0 }
        val row = Board.read(words, m.heightPixels, engine.driver, pixel) ?: Board.read(words, m.heightPixels, prefs.driver, pixel)
        engine.onScreen(rows(lines), row?.pos ?: rowPosition(lines)).forEach { say(it) }
        engine.onBoard(row).forEach { say(it) }
        row?.ring?.let { readTyreAge(frame, it) }
        if (m.widthPixels > m.heightPixels) {
            engine.onCar(carIcon.read(m.widthPixels, m.heightPixels) { x, y -> pixel(x + dx, y + dy) }).forEach { say(it) }
        }
        refreshUI()
    }

    /** ตัดเลขในวงกลมมาขยายแล้วอ่านแยก เพราะตัวเล็กเกินกว่าจะอ่านจากภาพเต็ม */
    private fun readTyreAge(frame: Bitmap, ring: Ring) {
        if (readingAge) return
        val r = (ring.radius * 0.75).toInt()
        if (r < 4 || ring.cx - r < 0 || ring.cy - r < 0 || ring.cx + r >= frame.width || ring.cy + r >= frame.height) return
        val cut = Bitmap.createBitmap(frame, ring.cx - r, ring.cy - r, 2 * r, 2 * r)
        val canvasBmp = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
        Canvas(canvasBmp).apply {
            drawColor(Color.BLACK)
            drawBitmap(cut, null, Rect(100, 20, 220, 140), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        readingAge = true
        ocr.process(InputImage.fromBitmap(canvasBmp, 0))
            .addOnSuccessListener { t -> t.text.trim().replace("O", "0").toIntOrNull()?.let { engine.onTyreAge(it) } }
            .addOnCompleteListener { readingAge = false }
    }

    /** เรียงข้อความที่อยู่แถวเดียวกันบนจอให้ติดกัน เช่น "24" กับ "MAI" */
    private fun rows(lines: List<Text.Line>): String {
        val rows = mutableListOf<MutableList<Text.Line>>()
        lines.filter { it.boundingBox != null }.sortedBy { it.boundingBox!!.centerY() }.forEach { l ->
            val b = l.boundingBox!!
            val row = rows.lastOrNull()?.takeIf { kotlin.math.abs(it[0].boundingBox!!.centerY() - b.centerY()) < b.height() / 2 }
            if (row != null) row.add(l) else rows.add(mutableListOf(l))
        }
        return rows.joinToString("\n") { r -> r.sortedBy { it.boundingBox!!.left }.joinToString(" ") { it.text } }.uppercase(Locale.US)
    }

    /** หาอันดับจากตัวเลขที่ใกล้ที่สุดทางซ้ายของชื่อย่อ ในแถวเดียวกัน */
    private fun rowPosition(lines: List<Text.Line>): Int? {
        val els = lines.flatMap { it.elements }.filter { it.boundingBox != null }
        val tag = els.firstOrNull { it.text.uppercase(Locale.US) == prefs.driver }?.boundingBox ?: return null
        return els.filter {
            val b = it.boundingBox!!
            it.text.toIntOrNull() in 1..24 && b.right <= tag.left + tag.height() / 2 &&
                tag.left - b.right < tag.width() * 2 && kotlin.math.abs(b.centerY() - tag.centerY()) < tag.height() / 2
        }.maxByOrNull { it.boundingBox!!.right }?.text?.toIntOrNull()
    }

    private fun refreshUI() {
        val e = engine
        val lap = if (e.finished) "จบการแข่ง" else if (e.retired) "ออกจากการแข่ง" else if (e.isQuali) "ควอลิฟาย ${e.timeLeft ?: ""}" else if (e.lap == 0) "รอบ --" else if (e.totalLaps > 0) "รอบ ${e.lap}/${e.totalLaps}" else "รอบ ${e.lap}"
        val c = e.car
        fun dot(w: Wear?) = w?.dot ?: "❌"
        val age = e.tyreAge?.let { " $it รอบ" } ?: ""
        val tyres = if (c != null) "${e.tire}$age หน้า ${dot(c.fl)}${dot(c.fr)} หลัง ${dot(c.rl)}${dot(c.rr)}" else "${e.tire}$age ≈${e.wear}%"
        val bad = c?.worstTyre?.let { it >= Wear.ORANGE } ?: (e.wear <= 25)
        val mid = c?.worstTyre?.let { it == Wear.YELLOW } ?: (e.wear <= 50)
        val gap = e.gapAhead?.let { g -> "${e.ahead} +${String.format(Locale.US, "%.1f", g)} | " } ?: ""
        val wing = if (c?.wingBroken == true) "⚠️ปีกหน้า | " else ""
        mainTxt.text = "${e.pos?.let { "P$it" } ?: "--"} | $lap | $tyres"
        mainTxt.setTextColor(if (bad) Color.RED else if (mid) Color.YELLOW else Color.WHITE)
        subTxt.text = "${if (e.isSC) "🟡 SC | " else ""}$wing${gap}TEMP: ${e.temp?.let { "$it°C" } ?: "--"} | BEST: ${e.bestTime ?: "--"}"
    }

    private fun buildHud() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = 12 }

        rootView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bubble = TextView(this).apply {
            text = "🏎️ PIT"; textSize = 13f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(24, 14, 24, 14); visibility = View.GONE
            background = GradientDrawable().apply { setColor(Color.parseColor("#E6E10600")); cornerRadius = 32f }
            setOnClickListener { visibility = View.GONE; panel.visibility = View.VISIBLE }
        }

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(16, 10, 16, 10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D912141C")); cornerRadius = 20f; setStroke(2, Color.parseColor("#E10600"))
            }
        }

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        statusTxt = TextView(this).apply { text = "👁️ WAIT  "; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.LTGRAY) }
        val minBtn = TextView(this).apply {
            text = " [ย่อจอ] "; textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.YELLOW)
            setOnClickListener { panel.visibility = View.GONE; bubble.visibility = View.VISIBLE }
        }
        top.addView(statusTxt); top.addView(minBtn)

        mainTxt = TextView(this).apply { text = "-- | รอบ -- | ยาง ≈100% (SOFT)"; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE) }
        subTxt = TextView(this).apply { text = "TEMP: -- | BEST: --:--.---"; textSize = 10f; setTextColor(Color.parseColor("#90CAF9")) }
        radioTxt = TextView(this).apply { text = "📻 พร้อมซิงค์ข้อมูลสนาม..."; textSize = 11f; setTextColor(Color.YELLOW) }

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(label: String, onTap: (Button) -> Unit) = Button(this).apply {
            text = label; textSize = 10f; minWidth = 0; minimumWidth = 0
            setOnClickListener { onTap(this); refreshUI() }
        }
        row.addView(btn("+1") { engine.nextLapManual().forEach { r -> say(r) } })
        row.addView(btn("RST") { engine.reset() })
        row.addView(btn("BAL") { engine.cycleMode(); it.text = engine.mode })
        row.addView(btn("ยาง") { engine.cycleTire() })
        row.addView(btn("BOX") { engine.toggleBox()?.let { r -> say(r) } })

        panel.addView(top); panel.addView(mainTxt); panel.addView(subTxt); panel.addView(radioTxt); panel.addView(row)
        rootView.addView(bubble); rootView.addView(panel)

        var ix = 0; var iy = 0; var tx = 0f; var ty = 0f
        rootView.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { ix = params.x; iy = params.y; tx = e.rawX; ty = e.rawY; true }
                MotionEvent.ACTION_MOVE -> { params.x = ix + (e.rawX - tx).toInt(); params.y = iy + (e.rawY - ty).toInt(); wm.updateViewLayout(rootView, params); true }
                else -> false
            }
        }
        wm.addView(rootView, params)
    }

    override fun onDestroy() {
        super.onDestroy()
        scanning = false
        handler.removeCallbacksAndMessages(null)
        vDisplay?.release()
        projection?.stop()
        reader?.close()
        tts?.shutdown()
        audio.abandonAudioFocusRequest(focus)
        if (::radioBox.isInitialized) radioBox.remove()
        if (::rootView.isInitialized) wm.removeView(rootView)
    }
}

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
import android.util.DisplayMetrics
import android.view.*
import android.widget.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var rootView: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var bubble: TextView
    private lateinit var mainTxt: TextView
    private lateinit var subTxt: TextView
    private lateinit var radioTxt: TextView
    private lateinit var statusTxt: TextView

    private lateinit var voice: EngineerVoice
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
    private lateinit var ask: AskButton
    private lateinit var talk: AskButton
    private var decisionView: LinearLayout? = null
    private var decisionShown = false
    private var decisionAfter = false
    private val director = Director()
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
        engine = RaceEngine(prefs.driver)
        director.talk = prefs.talk
        buildHud()
        radioBox = RadioBox(this, wm, prefs.team, prefs.driver, prefs.color)
        ask = AskButton(this, wm, prefs, onAsk = { answer() }, onHold = { say(engine.planReport()) })
        ask.setShown(prefs.askButton)
        talk = AskButton(this, wm, prefs, slot = 1, label = "คุย", onAsk = { say(engine.talk()) }, onHold = {})
        talk.setShown(prefs.askButton)
        voice = EngineerVoice(this, prefs) {
            if (prefs.thai && !it.thai) Toast.makeText(this, "เครื่องนี้ไม่มีเสียงไทย จะใช้เสียงอังกฤษแทน", Toast.LENGTH_LONG).show()
            say(Radio("เช็กวิทยุ วิศวกรพร้อมแล้ว", "Radio check. Your engineer is ready."))
        }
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

    private var lastAsk = 0L
    /** บทต่อเนื่อง เช่น ช่วงจบการแข่ง พูดต่อกันโดยเว้นจังหวะให้คนขับหายใจ */
    private val followUps = ArrayDeque<Radio>()

    /** แตะครั้งแรกตอบสถานการณ์แข่ง แตะซ้ำภายใน 20 วินาทีตอบสภาพยางและรถ */
    private fun answer() {
        val now = SystemClock.elapsedRealtime()
        val again = now - lastAsk < 20_000
        lastAsk = if (again) 0 else now
        say(if (again) engine.carReport() else engine.report())
    }

    private fun say(r: Radio) {
        director.offer(r, SystemClock.elapsedRealtime())
        nextRadio()
    }

    private fun nextRadio() {
        if (talking) return
        val r = director.next(SystemClock.elapsedRealtime()) ?: return
        followUps.clear(); followUps.addAll(r.then)
        speakNow(r)
    }

    private fun speakNow(r: Radio) {
        talking = true
        // คำขึ้นต้นแบบคนพูดจริง ใช้กับเรื่องไม่ด่วนเท่านั้น
        val o = if (r.urgent || r.topic != "info" || r.speaker == DRIVER) 0 else kotlin.random.Random.nextInt(3)
        val line = Radio(listOf("", "โอเค ", "เอาล่ะ ")[o] + r.th, listOf("", "Okay. ", "Right. ")[o] + r.en, r.urgent, speaker = r.speaker)
        val text = if (voice.thai) line.th else "${line.en}\n${r.th}"
        handler.removeCallbacks(hideBox)
        radioBox.show(text, if (r.speaker == DRIVER) prefs.driver else r.speaker)
        if (r.decision) decisionAfter = true
        radioTxt.text = "📻 ${r.th}"
        audio.requestAudioFocus(focus)
        voice.speak(line) { finishTalking() }
    }

    private fun finishTalking() {
        if (!talking) return
        val more = followUps.removeFirstOrNull()
        if (more != null && scanning) {
            handler.postDelayed(hideBox, 900)
            handler.postDelayed({ if (scanning) speakNow(more) else { talking = false; followUps.clear() } }, 2200)
            return
        }
        talking = false
        if (decisionAfter) { decisionAfter = false; showDecision() }
        director.ended(SystemClock.elapsedRealtime())
        audio.abandonAudioFocusRequest(focus)
        handler.postDelayed(hideBox, 1200)
        nextRadio()
    }

    /** ทีมขอให้ตัดสินใจ: ปุ่มตกลงกับปฏิเสธ ซ่อนเองหลัง 12 วินาที */
    private fun showDecision() {
        if (decisionShown) return
        val d = resources.displayMetrics.density
        fun button(text: String, color: Int, accept: Boolean) = TextView(this).apply {
            this.text = text; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD); textSize = 15f
            gravity = Gravity.CENTER; setPadding((22 * d).toInt(), (12 * d).toInt(), (22 * d).toInt(), (12 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(color) }
            setOnClickListener { hideDecision(); say(engine.decide(accept)) }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 20 * d; setColor(Color.parseColor("#E60D0E12")) }
            addView(button("ตกลง", Color.parseColor("#229971"), true))
            addView(button("ปฏิเสธ", Color.parseColor("#E10600"), false).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = (12 * d).toInt() }
            })
        }
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = (90 * d).toInt() }
        decisionView = row
        wm.addView(row, lp)
        decisionShown = true
        handler.postDelayed({ hideDecision() }, 12_000)
    }

    private fun hideDecision() {
        val v = decisionView ?: return
        if (decisionShown) runCatching { wm.removeView(v) }
        decisionShown = false
        decisionView = null
    }

    private fun loopScan() {
        if (!scanning) return
        handler.postDelayed({
            scanFrame()
            nextRadio()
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
                .addOnSuccessListener { res -> readBoard(res, full) }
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

    /** อ่าน leaderboard ซ้ำจากภาพขยาย 2 เท่า เพราะเวลาตัวเล็กบนพื้นเขียวอ่านพลาดง่าย */
    private fun readBoard(res: Text, frame: Bitmap) {
        val m = DisplayMetrics()
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
        val dx = (frame.width - m.widthPixels) / 2; val dy = (frame.height - m.heightPixels) / 2
        fun done(board: Text?) {
            try { readScreen(res, board, frame, m, dx, dy) } finally { frame.recycle(); busy = false }
        }
        if (m.widthPixels <= m.heightPixels || dx < 0 || dy < 0) return done(null)
        val w = (m.heightPixels * 0.62).toInt().coerceAtMost(m.widthPixels); val h = (m.heightPixels * 0.95).toInt()
        val cut = Bitmap.createBitmap(frame, dx, dy, w, h)
        val big = Bitmap.createScaledBitmap(cut, w * 2, h * 2, true)
        ocr.process(InputImage.fromBitmap(big, 0))
            .addOnSuccessListener { done(it) }
            .addOnFailureListener { done(null) }
            .addOnCompleteListener { big.recycle(); if (cut !== frame) cut.recycle() }
    }

    private fun readScreen(res: Text, board: Text?, frame: Bitmap, m: DisplayMetrics, dx: Int, dy: Int) {
        if (!scanning) return
        // ตัดข้อความจากหน้าต่างของเราเองออกก่อน ไม่งั้นแอปจะอ่านตัวเลขของตัวเอง
        val own = listOf(rootView, radioBox.view, ask.view, talk.view).filter { it.isAttachedToWindow && it.visibility == View.VISIBLE && it.width > 0 }.map {
            val p = IntArray(2); it.getLocationOnScreen(p)
            Rect(p[0] + dx, p[1] + dy, p[0] + dx + it.width, p[1] + dy + it.height)
        }
        fun words(t: Text?, zoom: Int, ox: Int, oy: Int, byLine: Boolean): List<Word> = (t?.textBlocks ?: emptyList()).flatMap { it.lines }.flatMap { l ->
            if (byLine) listOf(l.text to l.boundingBox) else l.elements.map { it.text to it.boundingBox }
        }.mapNotNull { (s, b) ->
            b?.let { Word(s.uppercase(Locale.US), it.left / zoom + ox, it.top / zoom + oy, it.right / zoom + ox, it.bottom / zoom + oy) }
        }.filter { w -> own.none { it.contains((w.left + w.right) / 2, w.cy) } }

        val px = IntArray(frame.width * frame.height)
        frame.getPixels(px, 0, frame.width, 0, 0, frame.width, frame.height)
        val pixel = { x: Int, y: Int -> if (x in 0 until frame.width && y in 0 until frame.height) px[y * frame.width + x] else 0 }
        val row = listOf(words(board, 2, dx, dy, false), words(res, 1, 0, 0, false)).firstNotNullOfOrNull { ws ->
            Board.read(ws, m.heightPixels, engine.driver, pixel) ?: Board.read(ws, m.heightPixels, prefs.driver, pixel)
        }
        val text = rows(words(board, 2, dx, dy, true)) + "\n" + rows(words(res, 1, 0, 0, true))
        engine.onScreen(text, row?.pos).forEach { say(it) }
        engine.onBoard(row).forEach { say(it) }
        row?.ring?.let { readTyreAge(frame, it) }
        if (m.widthPixels > m.heightPixels) {
            val at = { x: Int, y: Int -> pixel(x + dx, y + dy) }
            engine.onCar(carIcon.read(m.widthPixels, m.heightPixels, at)).forEach { say(it) }
            engine.onHeat(carIcon.heat(m.widthPixels, m.heightPixels, at))?.let { say(it) }
        }
        if (director.wantsInfo(SystemClock.elapsedRealtime())) engine.smallTalk()?.let { say(it) }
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
    private fun rows(lines: List<Word>): String {
        val rows = mutableListOf<MutableList<Word>>()
        lines.sortedBy { it.cy }.forEach { l ->
            val row = rows.lastOrNull()?.takeIf { kotlin.math.abs(it[0].cy - l.cy) < (l.bottom - l.top) / 2 }
            if (row != null) row.add(l) else rows.add(mutableListOf(l))
        }
        return rows.joinToString("\n") { r -> r.sortedBy { it.left }.joinToString(" ") { it.text } }
    }

    private fun refreshUI() {
        val e = engine
        val lap = if (e.inPitLane) "ในพิท" else if (e.finished) "จบการแข่ง" else if (e.retired) "ออกจากการแข่ง" else if (e.isQuali) "ควอลิฟาย ${e.timeLeft ?: ""}" else if (e.lap == 0) "รอบ --" else if (e.totalLaps > 0) "รอบ ${e.lap}/${e.totalLaps}" else "รอบ ${e.lap}"
        val c = e.car
        fun dot(w: Wear?) = w?.dot ?: "❌"
        val age = e.tyreAge?.let { " $it รอบ" } ?: ""
        val tyres = if (c != null) "${e.tire}$age หน้า ${dot(c.fl)}${dot(c.fr)} หลัง ${dot(c.rl)}${dot(c.rr)}" else "${e.tire}$age ≈${e.wear}%"
        val bad = c?.worstTyre?.let { it >= Wear.ORANGE } ?: (e.wear <= 25)
        val mid = c?.worstTyre?.let { it == Wear.YELLOW } ?: (e.wear <= 50)
        fun gapText(arrow: String, who: String?, g: Double?) = g?.let { "$arrow$who ${String.format(Locale.US, "%.1f", it)} " } ?: ""
        val gaps = gapText("▲", e.ahead, e.gapAhead) + gapText("▼", e.behind, e.gapBehind)
        val gap = if (gaps.isEmpty()) "" else "$gaps| "
        val wing = if (c?.brokenL == true || c?.brokenR == true) "⚠️ปีกหน้า | " else ""
        mainTxt.text = "${e.pos?.let { "P$it" } ?: "--"} | $lap | $tyres"
        mainTxt.setTextColor(if (bad) Color.RED else if (mid) Color.YELLOW else Color.WHITE)
        subTxt.text = "${if (e.isSC) "🟡 SC | " else ""}${e.plan?.let { p -> "แผน $p${e.targetLap?.let { "→$it" } ?: ""} | " } ?: ""}$wing${gap}${when (e.heat) { Heat.COLD -> "🔵"; Heat.GOOD -> "🟢"; Heat.WARM -> "🟡"; Heat.HOT -> "🔴"; null -> "" }}TEMP: ${e.temp?.let { "$it°C" } ?: "--"} | BEST: ${e.bestTime ?: "--"}"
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
        fun askLabel() = if (prefs.askButton) "ปุ่มถาม✅" else "ปุ่มถาม"
        row.addView(btn(askLabel()) { prefs.askButton = !prefs.askButton; ask.setShown(prefs.askButton); talk.setShown(prefs.askButton); it.text = askLabel() })
        row.addView(btn("+1") { engine.nextLapManual().forEach { r -> say(r) } })
        row.addView(btn("RST") { engine.reset() })
        row.addView(btn("BAL") { engine.cycleMode(); it.text = engine.mode })
        row.addView(btn("ยาง") { engine.cycleTire() })
        row.addView(btn("แผน") { say(engine.switchPlan()) })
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

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::ask.isInitialized) handler.post { ask.place(); talk.place() }
    }

    override fun onDestroy() {
        super.onDestroy()
        scanning = false
        handler.removeCallbacksAndMessages(null)
        vDisplay?.release()
        projection?.stop()
        reader?.close()
        if (::voice.isInitialized) voice.close()
        audio.abandonAudioFocusRequest(focus)
        if (::radioBox.isInitialized) radioBox.remove()
        if (::ask.isInitialized) ask.setShown(false)
        if (::talk.isInitialized) talk.setShown(false)
        hideDecision()
        if (::rootView.isInitialized) wm.removeView(rootView)
    }
}

package com.pitwall.overlay

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.text.InputFilter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var projectionManager: MediaProjectionManager
    private val REQ_MEDIA_PROJECTION = 202
    private var voice: EngineerVoice? = null

    override fun onDestroy() { voice?.close(); super.onDestroy() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0D0E12"))
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "PITWALL // AUTO-VISION HUD"
            textSize = 21f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#E10600"))
            gravity = Gravity.CENTER
        }

        val desc = TextView(this).apply {
            text = "ระบบสแกนหน้าจอเกมอัตโนมัติ (OCR)\nอ่านเลขรอบ (LAP) และแจ้งเตือนเข้าพิทด้วยเสียงโดยไม่ต้องกดเอง"
            textSize = 14f
            setTextColor(Color.parseColor("#B0B5C0"))
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 48)
        }

        val prefs = Prefs(this)
        fun field(hintText: String, value: String, max: Int) = EditText(this).apply {
            hint = hintText; setText(value); setSingleLine()
            filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(max))
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        fun label(t: String) = TextView(this).apply { text = t; textSize = 13f; setTextColor(Color.parseColor("#B0B5C0")) }
        val driverField = field("เช่น MAI", prefs.driver, 3)
        val teamField = field("ชื่อทีม", prefs.team, 24)
        val btnColor = Button(this).apply {
            text = "สีทีม (แตะเพื่อเปลี่ยน)"; setTextColor(Color.WHITE); setBackgroundColor(prefs.color)
            setOnClickListener {
                prefs.color = Prefs.COLORS[(Prefs.COLORS.indexOf(prefs.color) + 1) % Prefs.COLORS.size]
                setBackgroundColor(prefs.color)
            }
        }
        fun langText() = if (prefs.thai) "เสียงวิศวกร: ไทย" else "เสียงวิศวกร: English"
        val btnLang = Button(this).apply {
            text = langText()
        }
        val sample = Radio("บ็อกซ์ บ็อกซ์ ยางหมดแล้ว เข้าพิทรอบนี้", "Box, box. Tyres are finished. Box this lap.", true)
        val btnVoice = Button(this)
        fun showVoice() {
            val v = voice?.voices() ?: emptyList()
            val i = v.indexOfFirst { it.name == prefs.voice(prefs.thai) }
            btnVoice.text = if (prefs.clipVoice() == Prefs.MILES) "เสียงคนพูด: Miles วิศวกรอังกฤษ (AI ใหม่)" else if (prefs.clipVoice() == Prefs.ARCHIE) "เสียงคนพูด: Archie วิศวกรอังกฤษ (AI)" else if (v.isEmpty()) "เสียงคนพูด: ค่าเริ่มต้นของเครื่อง" else
                "เสียงคนพูด: ${if (i < 0) "ค่าเริ่มต้น" else "แบบที่ ${i + 1}" + if (v[i].isNetworkConnectionRequired) " (ใช้เน็ต)" else ""} จาก ${v.size}"
        }
        fun preview() { voice?.applySettings(); showVoice(); voice?.speak(sample) {} }
        voice = EngineerVoice(this, prefs) { showVoice() }
        showVoice()
        btnLang.setOnClickListener { prefs.thai = !prefs.thai; btnLang.text = langText(); preview() }
        btnVoice.setOnClickListener {
            val v = voice?.voices() ?: emptyList()
            val names = (if (prefs.thai) emptyList() else listOf(Prefs.MILES, Prefs.ARCHIE)) + v.map { it.name }
            val now = prefs.clipVoice() ?: prefs.voice(prefs.thai)
            if (names.isNotEmpty()) prefs.setVoice(prefs.thai, names[(names.indexOf(now) + 1) % names.size])
            preview()
        }
        val pitches = listOf(0.78f to "ทุ้มมาก", 0.88f to "ทุ้ม", 1.0f to "ปกติ")
        fun pitchText() = "โทนเสียง: ${pitches.firstOrNull { it.first == prefs.pitch }?.second ?: "ทุ้ม"}"
        val btnPitch = Button(this).apply {
            text = pitchText()
            setOnClickListener {
                prefs.pitch = pitches[(pitches.indexOfFirst { it.first == prefs.pitch } + 1) % pitches.size].first
                text = pitchText(); preview()
            }
        }
        fun fxText() = if (prefs.radioFx) "เอฟเฟกต์วิทยุทีม: เปิด" else "เอฟเฟกต์วิทยุทีม: ปิด"
        val btnFx = Button(this).apply {
            text = fxText()
            setOnClickListener { prefs.radioFx = !prefs.radioFx; text = fxText(); preview() }
        }
        val btnTalk = Button(this).apply {
            text = "ความช่างพูด: ${prefs.talk.label}"
            setOnClickListener {
                prefs.talk = Director.Talk.values().let { it[(prefs.talk.ordinal + 1) % it.size] }
                text = "ความช่างพูด: ${prefs.talk.label}"
            }
        }
        val btnTry = Button(this).apply { text = "▶ ลองฟังเสียง"; setOnClickListener { preview() } }

        val btnStart = Button(this).apply {
            text = "👁️ เปิดระบบอ่านหน้าจอ + HUD"
            setBackgroundColor(Color.parseColor("#E10600"))
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            setPadding(32, 24, 32, 24)
            setOnClickListener {
                prefs.driver = driverField.text.toString().trim().ifEmpty { "MAI" }
                prefs.team = teamField.text.toString().trim().ifEmpty { "TEAM RADIO" }
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "กรุณาอนุญาตสิทธิ์ 'แสดงทับแอปอื่น'", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else {
                    startActivityForResult(projectionManager.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION)
                }
            }
        }

        val btnStop = Button(this).apply {
            text = "🛑 ปิดหน้าต่างลอย"
            setBackgroundColor(Color.parseColor("#1E222D"))
            setTextColor(Color.LTGRAY)
            setPadding(32, 20, 32, 20)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = 24
            layoutParams = lp
            setOnClickListener {
                stopService(Intent(this@MainActivity, OverlayService::class.java))
                Toast.makeText(this@MainActivity, "ปิด Pitwall HUD แล้ว", Toast.LENGTH_SHORT).show()
            }
        }

        root.addView(title)
        root.addView(desc)
        root.addView(label("ชื่อย่อนักแข่ง 3 ตัว ตามที่ขึ้นใน leaderboard"))
        root.addView(driverField)
        root.addView(label("ชื่อทีมบนกล่องวิทยุ"))
        root.addView(teamField)
        root.addView(btnColor)
        listOf(btnTalk, btnLang, btnVoice, btnPitch, btnFx, btnTry).forEach { root.addView(it) }
        root.addView(btnStart)
        root.addView(btnStop)
        setContentView(android.widget.ScrollView(this).apply { isFillViewport = true; addView(root) })
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_MEDIA_PROJECTION && resultCode == RESULT_OK && data != null) {
            val svc = Intent(this, OverlayService::class.java).apply {
                putExtra("RESULT_CODE", resultCode)
                putExtra("DATA", data)
            }
            startForegroundService(svc)
            Toast.makeText(this, "เปิดระบบสแกนหน้าจอแล้ว! เข้าเกม Monoposto ได้เลย", Toast.LENGTH_SHORT).show()
            moveTaskToBack(true)
        } else {
            Toast.makeText(this, "จำเป็นต้องกด 'เริ่มเลย' เพื่ออนุญาตให้อ่านหน้าจอเกม", Toast.LENGTH_LONG).show()
        }
    }
}

package com.pitwall.overlay

/** ข้อความวิทยุหนึ่งข้อความ มีทั้งไทยและอังกฤษ */
data class Radio(val th: String, val en: String, val urgent: Boolean = false)

/** ตรรกะการแข่งทั้งหมด ไม่ผูกกับ Android เพื่อให้ทดสอบได้ */
class RaceEngine(private val driverTag: String) {
    var lap = 0; private set
    var totalLaps = 0; private set
    var pos: Int? = null; private set
    var temp: Int? = null; private set
    var bestTime: String? = null; private set
    var isSC = false; private set
    /** ค่าประเมินจากจำนวนรอบ ยังไม่ได้อ่านสียางจริงจากจอ */
    var wear = 100; private set
    var tire = "SOFT"; private set
    var mode = "BAL"; private set
    var boxQueued = false; private set

    var isQuali = false; private set
    var timeLeft: String? = null; private set
    var retired = false; private set
    /** สียางที่อ่านจากจอจริง null = ยังอ่านไม่ได้ */
    var wheels: Wheels? = null; private set

    private var qualiMisses = 0
    private var minutesCalled = 99
    private var yellow: String? = null
    private var yellowMisses = 0
    private var retiredMisses = 0
    private var wheelsSeen: Wheels? = null
    private var wheelsSeenCount = 0
    private var scMisses = 0
    private var warnLevel = 0
    private var lapSeen = 0
    private var lapSeenCount = 0
    private var posSeen = 0
    private var posSeenCount = 0

    private val lapFull = Regex("""(?<!BEST )(?<!LAST )(?<!OUT )(?<!IN )LAP\s*(\d{1,2})\s*[/|\\I]\s*(\d{1,2})(?![\d:.])""")
    private val lapSingle = Regex("""(?<!BEST )(?<!LAST )(?<!OUT )(?<!IN )LAP\s*(\d{1,2})(?![\d:.])""")
    private val tempRe = Regex("""(\d{2,3})\s*[°º]""")
    private val bestRe = Regex("""BEST\s*(?:TIME|LAP)?[^0-9A-Z\n]*(\d{1,2}:\d{2}\.\d{3})""")
    private val posRe = Regex("""(?<!\d)(\d{1,2})\s*${Regex.escape(driverTag)}\b""")

    private val clockRe = Regex("""(\d{1,2}):(\d{2})\s*QUALI""")
    private val yellowRe = Regex("""YELLOW FLAG(?:\s*SECTOR\s*(\d))?""")

    /** text = ข้อความบนจอเป็นตัวพิมพ์ใหญ่ โดยตัดข้อความของแอปเราเองออกแล้ว */
    fun onScreen(text: String, rowPos: Int? = null): List<Radio> {
        val out = mutableListOf<Radio>()
        if (text.contains("RETIRED")) {
            retiredMisses = 0
            if (retired) return out
            retired = true; boxQueued = false
            return listOf(Radio("รถเราจบแล้ว ดับเครื่องได้ ไม่เป็นไร เดี๋ยวเอาใหม่", "That is us out. Switch the car off. We go again.", true))
        } else if (retired) {
            if (++retiredMisses < 4) return out
            reset()
        }
        readQuali(text)?.let { out += it }
        readYellow(text)?.let { out += it }
        readSafetyCar(text)?.let { out += it }

        val full = if (isQuali) null else lapFull.find(text)
        val l = full?.groupValues?.get(1)?.toInt()
        val t = full?.groupValues?.get(2)?.toInt()
        if (l != null && t != null && t in 3..78 && l in 1..t) {
            totalLaps = t
            out += seeLap(l)
        } else if (full == null && !isQuali) {
            lapSingle.find(text)?.groupValues?.get(1)?.toInt()
                ?.takeIf { it in 1..78 }?.let { out += seeLap(it) }
        }

        (rowPos ?: posRe.find(text)?.groupValues?.get(1)?.toInt())
            ?.takeIf { it in 1..24 }?.let { p -> seePos(p)?.let { out += it } }
        tempRe.find(text)?.groupValues?.get(1)?.toInt()?.takeIf { it in 30..145 }?.let { temp = it }
        bestRe.find(text)?.let { bestTime = it.groupValues[1] }
        return out
    }

    private fun readQuali(text: String): Radio? {
        if (!text.contains("QUALI")) {
            if (isQuali && ++qualiMisses >= 5) reset()
            return null
        }
        qualiMisses = 0
        val m = clockRe.find(text)
        val min = m?.groupValues?.get(1)?.toInt()
        if (m != null) timeLeft = "${m.groupValues[1]}:${m.groupValues[2]}"
        if (!isQuali) {
            reset(); isQuali = true
            if (min != null) { timeLeft = "${m.groupValues[1]}:${m.groupValues[2]}"; minutesCalled = min }
            return Radio("รอบควอลิฟาย" + (min?.let { " เหลือเวลา $it นาที" } ?: "") + " วอร์มยางแล้วหาช่องว่าง",
                "Qualifying." + (min?.let { " $it minutes on the clock." } ?: "") + " Warm the tyres and find a gap.")
        }
        for (mark in listOf(1, 5)) if (min != null && min < mark && minutesCalled >= mark) {
            minutesCalled = min
            return Radio("เหลือเวลาไม่ถึง $mark นาที", "Less than $mark minute${if (mark > 1) "s" else ""} remaining.", mark == 1)
        }
        return null
    }

    private fun readYellow(text: String): Radio? {
        val m = yellowRe.find(text)
        if (m == null) {
            if (yellow != null && ++yellowMisses >= 4) yellow = null
            return null
        }
        yellowMisses = 0
        val sector = m.groupValues[1]
        if (yellow != null && (sector.isEmpty() || sector == yellow)) return null
        yellow = sector
        return if (sector.isEmpty()) Radio("ธงเหลือง ระวังข้างหน้า", "Yellow flag. Take care.", true)
        else Radio("ธงเหลืองเซกเตอร์ $sector ระวังข้างหน้า", "Yellow flag, sector $sector. Take care.", true)
    }

    /** ต้องเห็นสีเดิม 3 เฟรมติดกันก่อนจึงเชื่อ */
    fun onWheels(w: Wheels?): List<Radio> {
        if (w == null || retired) return emptyList()
        if (w == wheelsSeen) wheelsSeenCount++ else { wheelsSeen = w; wheelsSeenCount = 1 }
        if (wheelsSeenCount != 3 || w == wheels) return emptyList()
        val old = wheels
        wheels = w
        if (w.missing > (old?.missing ?: 0)) {
            val name = when { w.fl == null -> "หน้าซ้าย" to "front left"; w.fr == null -> "หน้าขวา" to "front right"
                w.rl == null -> "หลังซ้าย" to "rear left"; else -> "หลังขวา" to "rear right" }
            return listOf(Radio("รถเสียหาย ล้อ${name.first}มีปัญหา ประคองรถไว้", "We have damage, ${name.second}. Take it easy.", true))
        }
        val now = w.worst ?: return emptyList()
        val before = old?.worst ?: Wear.GREEN
        if (now == Wear.GREEN && before > Wear.GREEN) {
            if (boxQueued) fitTire(if (tire == "SOFT") "MED" else "HARD")
            return listOf(Radio("ยางชุดใหม่เรียบร้อย ดันได้เลย", "Fresh tyres are on. Push now.", true))
        }
        if (now <= before) return emptyList()
        val ending = totalLaps > 0 && totalLaps - lap <= 2
        return listOf(when (now) {
            Wear.YELLOW -> Radio("ยางเริ่มสึกแล้ว ถนอมไว้หน่อย", "Tyres are starting to go. Look after them.")
            Wear.ORANGE -> Radio("ยางเป็นสีส้มแล้ว เตรียมเข้าพิท", "Tyres are getting worn. Prepare to box.")
            else -> if (ending || isQuali) Radio("ยางหมดแล้ว ประคองไว้", "Tyres are gone. Nurse it.", true)
                else Radio("บ็อกซ์ บ็อกซ์ ยางเป็นสีแดงแล้ว เข้าพิทรอบนี้", "Box, box. Tyres are finished. Box this lap.", true)
        })
    }

    private fun readSafetyCar(text: String): Radio? {
        if (text.contains("SAFETY CAR")) {
            scMisses = 0
            if (isSC) return null
            isSC = true
            return Radio("เซฟตี้คาร์ออก เซฟตี้คาร์ออก ลดความเร็ว นี่เป็นจังหวะเข้าพิทที่ดี",
                "Safety car, safety car. Slow down. This is a good window to box.", true)
        }
        // OCR อ่านพลาดได้บางเฟรม ต้องหายไปต่อเนื่องก่อนจึงถือว่าจบ
        if (isSC && ++scMisses >= 4) {
            isSC = false
            return Radio("เซฟตี้คาร์เข้าแล้ว กรีนแฟลก ลุยได้เลย", "Safety car is in. Green flag, go go go.", true)
        }
        return null
    }

    /** ต้องเห็นเลขเดิมซ้ำก่อนจึงเชื่อ กัน OCR อ่านผิด */
    private fun seeLap(n: Int): List<Radio> {
        if (n == lapSeen) lapSeenCount++ else { lapSeen = n; lapSeenCount = 1 }
        if (n == lap || lapSeenCount < 2) return emptyList()
        return when {
            lap == 0 -> {
                lap = n
                wear = (100 - wearPerLap() * (n - 1)).coerceAtLeast(0)
                listOf(Radio("ได้ยินชัดเจน ข้อมูลเชื่อมแล้ว ตอนนี้รอบที่ $n", "Radio check, loud and clear. We are on lap $n."))
            }
            n == 1 && lap > 2 -> {
                reset(); lap = 1
                listOf(Radio("ไฟดับ ออกตัวแล้ว ขอให้โชคดี", "Lights out. Have a good race."))
            }
            n > lap && (n - lap <= 3 || lapSeenCount >= 4) -> advanceTo(n)
            n < lap && lapSeenCount >= 5 -> { lap = n; emptyList() }
            else -> emptyList()
        }
    }

    private fun seePos(p: Int): Radio? {
        if (p == posSeen) posSeenCount++ else { posSeen = p; posSeenCount = 1 }
        val old = pos
        if (p == old || posSeenCount < 2) return null
        pos = p
        return when {
            old == null -> null
            p == 1 -> Radio("ขึ้นนำแล้ว เราเป็นผู้นำ คุมจังหวะไว้", "You are P1. We lead the race. Manage the pace.")
            p < old -> Radio("แซงสวยมาก ตอนนี้อันดับ $p", "Good move. That is P$p.")
            isQuali -> null
            else -> Radio("เสียอันดับไป ตอนนี้อันดับ $p ใจเย็น ยังมีเวลา", "We are P$p now. Head down, still time.")
        }
    }

    fun nextLapManual(): List<Radio> = advanceTo(lap + 1)

    private fun wearPerLap(): Int = when (tire) { "SOFT" -> 6; "MED" -> 4; else -> 3 } +
        when (mode) { "PUSH" -> 2; "SAVE" -> -1; else -> 0 }

    private fun advanceTo(next: Int): List<Radio> {
        val diff = next - lap
        lap = next
        if (boxQueued) {
            fitTire(if (tire == "SOFT") "MED" else "HARD")
            return listOf(Radio("เข้าพิทเรียบร้อย ยางชุดใหม่ ดันได้เลย", "Good stop. Fresh tyres, push now.", true))
        }
        var step = wearPerLap()
        if (isSC) step = (step * 0.4).toInt().coerceAtLeast(1)
        wear = (wear - step * diff).coerceAtLeast(0)

        val left = if (totalLaps > 0) totalLaps - lap else Int.MAX_VALUE
        if (left == 0) return listOf(Radio("รอบสุดท้าย รอบสุดท้าย เอารถกลับบ้านให้ได้", "Final lap, final lap. Bring it home.", true))
        if (wheels == null && left > 2 && wear < 22 && warnLevel < 2) {
            warnLevel = 2
            return listOf(Radio("บ็อกซ์ บ็อกซ์ ประเมินว่ายางใกล้หมดแล้ว เข้าพิทรอบนี้", "Box, box. We think the tyres are finished. Box this lap.", true))
        }
        if (wheels == null && left > 2 && wear <= 32 && warnLevel < 1) {
            warnLevel = 1
            return listOf(Radio("ยางน่าจะเหลือราว $wear เปอร์เซ็นต์ เตรียมเข้าพิทเร็วๆ นี้", "We estimate $wear percent on the tyres. Box window is opening."))
        }
        if (left == 5) return listOf(Radio("เหลืออีก 5 รอบ", "Five laps to go."))
        return emptyList()
    }

    fun toggleBox(): Radio? {
        boxQueued = !boxQueued
        return if (boxQueued) Radio("รับทราบ บ็อกซ์รอบนี้ ทีมพร้อมแล้ว", "Copy. Box this lap, crew is ready.", true) else null
    }

    fun cycleMode() { mode = when (mode) { "BAL" -> "PUSH"; "PUSH" -> "SAVE"; else -> "BAL" } }

    fun cycleTire() = fitTire(when (tire) { "SOFT" -> "MED"; "MED" -> "HARD"; else -> "SOFT" })

    private fun fitTire(t: String) { tire = t; wear = 100; boxQueued = false; warnLevel = 0 }

    fun reset() {
        lap = 0; totalLaps = 0; pos = null; isSC = false; scMisses = 0
        lapSeen = 0; lapSeenCount = 0; posSeen = 0; posSeenCount = 0
        isQuali = false; qualiMisses = 0; timeLeft = null; minutesCalled = 99; yellow = null
        retired = false; retiredMisses = 0; wheels = null; wheelsSeen = null; wheelsSeenCount = 0
        temp = null; bestTime = null
        fitTire("SOFT")
    }
}

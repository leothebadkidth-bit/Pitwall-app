package com.pitwall.overlay

/** ข้อความวิทยุหนึ่งข้อความ มีทั้งไทยและอังกฤษ */
data class Radio(val th: String, val en: String, val urgent: Boolean = false, val topic: String = "info")

/** ตรรกะการแข่งทั้งหมด ไม่ผูกกับ Android เพื่อให้ทดสอบได้ */
class RaceEngine(private val driverTag: String) {
    /** ชื่อที่อ่านได้จากแถบสีเขียวใน leaderboard มาก่อนชื่อที่ตั้งเอง */
    var driver: String? = null; private set
    private var driverSeen: String? = null
    private var driverSeenCount = 0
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
    /** ไอคอนรถที่อ่านจากจอจริง null = ยังอ่านไม่ได้ */
    var car: Car? = null; private set
    var finished = false; private set
    var ahead: String? = null; private set
    var gapAhead: Double? = null; private set
    var behind: String? = null; private set
    var gapBehind: Double? = null; private set
    /** จำนวนรอบบนยางชุดนี้ */
    var tyreAge: Int? = null; private set
    private var ageSeen = -1
    private var ageSeenCount = 0
    private var compoundSeen: String? = null
    private var compoundSeenCount = 0
    private var compoundKnown = false
    private var penalty = 0
    private var penaltySeen = 0
    private var inPitBox = false
    private var lastPitLap = -1
    private var orangeSinceLap = 0
    private var finishedMisses = 0
    private var gapDue = false
    private var gapLap = -9
    private var posCalled: Int? = null
    private var gapWait = 0
    private var threatened = false
    private var threatSeen = 0
    private var carSeen: Car? = null
    private var carSeenCount = 0

    private var qualiMisses = 0
    private var minutesCalled = 99
    private var yellow: String? = null
    private var yellowMisses = 0
    private var retiredMisses = 0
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
        if (Regex("""\bENDED\b""").containsMatchIn(text)) {
            finishedMisses = 0
            if (finished) return out
            finished = true
            val p = pos ?: return out
            return listOf(when {
                p == 1 -> Radio("พีวัน เราชนะแล้ว สุดยอดมาก", "P1! We win the race! Fantastic job.", true)
                p <= 3 -> Radio("จบการแข่ง อันดับ $p ขึ้นโพเดียม เยี่ยมมาก", "Chequered flag. P$p. That is a podium. Great job.", true)
                else -> Radio("จบการแข่ง อันดับ $p ทำได้ดี", "Chequered flag. P$p. Good job.", true)
            })
        } else if (finished) {
            if (++finishedMisses < 4) return out
            reset()
        }
        if (text.contains("CHOOSE A TYRE")) { inPitBox = true; return out }
        if (inPitBox) { inPitBox = false; pitted()?.let { out += it } }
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
                "Qualifying." + (min?.let { " Session time remaining, $it minutes." } ?: "") + " Warm the tyres and find a gap.")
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
        return if (sector.isEmpty()) Radio("ธงเหลือง ระวังข้างหน้า", "Yellow flag. Take care.", topic = "alert")
        else Radio("ธงเหลืองเซกเตอร์ $sector ระวังข้างหน้า", "Yellow flag, sector $sector. Take care.", topic = "alert")
    }

    /** เข้าพิทจริง เรียกซ้ำในรอบเดียวกันไม่มีผล */
    private fun pitted(): Radio? {
        if (isQuali || lap == lastPitLap) return null
        lastPitLap = lap
        fitTire(tire); tyreAge = 0; car = null; carSeen = null; compoundKnown = false; orangeSinceLap = 0
        return Radio("เปลี่ยนยางเรียบร้อย ระวังความเร็วในพิทเลน ออกไปแล้วดันได้เลย", "Tyres are on. Mind the pit lane limit, then push.", true)
    }

    fun onBoard(row: BoardRow?): List<Radio> {
        if (row == null || finished || retired) return emptyList()
        if (row.driver == driverSeen) driverSeenCount++ else { driverSeen = row.driver; driverSeenCount = 1 }
        if (driver == null && driverSeenCount >= 3) driver = row.driver
        val out = mutableListOf<Radio>()
        ahead = row.ahead; gapAhead = row.gapAhead
        behind = row.behind; gapBehind = row.gapBehind
        if (row.inPit && lap > 0) pitted()?.let { out += it }
        row.ring?.compound?.let { c ->
            if (c == compoundSeen) compoundSeenCount++ else { compoundSeen = c; compoundSeenCount = 1 }
            if (compoundSeenCount == 3 && (c != tire || !compoundKnown)) {
                if (c != tire && compoundKnown) pitted()?.let { out += it }
                tire = c; compoundKnown = true
            }
        }
        val p = row.penalty ?: 0
        if (p > penalty) {
            if (++penaltySeen >= 2) {
                penalty = p; penaltySeen = 0
                out += Radio("เราโดนโทษ $p วินาที ระวังเรื่องกติกา", if (p == 5 || p == 10) "We have a $p second penalty. Keep it clean." else "We have a time penalty. Keep it clean.", true)
            }
        } else penaltySeen = 0
        if (out.isEmpty() && !row.inPit) gapCall(row)?.let { out += it }
        return out
    }

    /** บอกระยะคันหน้าและคันหลังทุกรอบ และเตือนทันทีเมื่อคันหลังเข้ามาใกล้ */
    private fun gapCall(row: BoardRow): Radio? {
        if (isQuali || isSC || lap == 0) return null
        fun n(d: Double) = if (d >= 9.95) "${Math.round(d).coerceAtMost(78)}" else String.format(java.util.Locale.US, "%.1f", d)
        fun sec(d: Double) = if (d >= 9.95) "${n(d)} seconds" else n(d)
        val f = row.gapAhead; val b = row.gapBehind
        if (gapDue) {
            // หลังเข้าเส้นตารางจะว่างอยู่พักหนึ่ง รอให้ครบทั้งสองคันก่อน แล้วค่อยพูดเท่าที่มี
            val complete = (f != null || row.pos == 1) && b != null
            if (complete || (++gapWait >= 10 && (f != null || b != null))) {
                gapDue = false; gapWait = 0
                threatened = b != null && b < 1.0
                val th = listOfNotNull(f?.let { "คันหน้าห่าง ${n(it)} วินาที" }, b?.let { "คันหลังห่าง ${n(it)} วินาที" }).joinToString(" ")
                val en = listOfNotNull(f?.let { "Gap ahead, ${sec(it)}." }, b?.let { "Car behind, ${sec(it)}." }).joinToString(" ")
                val tipTh = if (f != null && f < 1.0) " กดดันไว้" else if (threatened) " ระวังหลัง" else ""
                val tipEn = if (f != null && f < 1.0) " Keep the pressure on." else if (threatened) " Watch your mirrors." else ""
                return Radio(th + tipTh, en + tipEn)
            }
            return null
        }
        if (b == null) return null
        if (b >= 1.5) { threatened = false; threatSeen = 0 }
        else if (b < 1.0 && !threatened && ++threatSeen >= 2) {
            threatened = true; threatSeen = 0
            return Radio("ระวัง คันหลังเข้ามาแล้ว ห่าง ${n(b)} วินาที", "Car behind is closing. ${n(b)}. Watch your mirrors.", topic = "alert")
        }
        return null
    }

    /** เลขในวงกลมหน้าชื่อ ต้องอ่านได้ซ้ำและไม่เกินจำนวนรอบที่วิ่ง */
    fun onTyreAge(n: Int) {
        if (n == ageSeen) ageSeenCount++ else { ageSeen = n; ageSeenCount = 1 }
        if (ageSeenCount >= 2 && lap > 0 && n in 0..lap) tyreAge = n
    }

    /** ต้องเห็นเหมือนเดิม 3 เฟรมติดกันก่อนจึงเชื่อ เพราะไอคอนกะพริบได้ */
    fun onCar(c: Car?): List<Radio> {
        if (c == null || retired || finished) return emptyList()
        if (c == carSeen) carSeenCount++ else { carSeen = c; carSeenCount = 1 }
        if (carSeenCount != 3 || c == car) return emptyList()
        val old = car
        car = c
        val out = mutableListOf<Radio>()
        if (c.wheelMissing && old?.wheelMissing != true) {
            val name = when { c.fl == null -> "หน้าซ้าย" to "front left"; c.fr == null -> "หน้าขวา" to "front right"
                c.rl == null -> "หลังซ้าย" to "rear left"; else -> "หลังขวา" to "rear right" }
            out += Radio("รถเสียหาย ล้อ${name.first}มีปัญหา ประคองรถไว้", "We have damage, ${name.second}. Take it easy.", true)
        } else if (c.wingBroken && old?.wingBroken != true) {
            val leftBad = c.wingL == null || c.wingL >= Wear.ORANGE
            val rightBad = c.wingR == null || c.wingR >= Wear.ORANGE
            val th = if (leftBad && rightBad) "ทั้งสองข้าง" else if (leftBad) "ฝั่งซ้าย" else "ฝั่งขวา"
            val en = if (leftBad && rightBad) "both sides" else if (leftBad) "left side" else "right side"
            out += Radio("ปีกหน้าเสียหาย$th หน้ารถจะไถลมากขึ้น", "Front wing damage, $en. Expect understeer.", true)
        } else if ((c.body ?: Wear.GREEN) > (old?.body ?: Wear.GREEN)) {
            out += Radio("ตัวรถเริ่มเสียหาย เลี่ยงการปะทะ", "We are carrying some damage. Avoid contact.", topic = "alert")
        }
        val now = c.worstTyre ?: return out
        val before = old?.worstTyre ?: Wear.GREEN
        if (now == Wear.ORANGE && before != Wear.ORANGE) orangeSinceLap = lap
        val ending = totalLaps > 0 && totalLaps - lap <= 2
        if (now > before) out += when (now) {
            Wear.YELLOW -> Radio("ยางเริ่มสึกแล้ว ถนอมไว้หน่อย", "Tyres are starting to go. Look after them.", topic = "tyre")
            Wear.ORANGE -> if (ending || isQuali) Radio("ยางเป็นสีส้มแล้ว ประคองให้จบ", "Tyres are orange. Bring them to the end.", topic = "tyre")
                else Radio("ยางเป็นสีส้มแล้ว หน้าต่างพิทเปิด เตรียมเข้าพิท", "Tyres are orange. Pit window is open.", topic = "tyre")
            else -> if (ending || isQuali) Radio("ยางหมดแล้ว ประคองไว้", "Tyres are gone. Nurse it.", true) else boxNow()
        }
        return out
    }

    private fun boxNow(): Radio {
        warnLevel = 2
        return Radio("บ็อกซ์ บ็อกซ์ ยางหมดแล้ว เข้าพิทรอบนี้", "Box, box. Tyres are finished. Box this lap.", true)
    }

    private fun readSafetyCar(text: String): Radio? {
        if (text.contains("SAFETY CAR")) {
            scMisses = 0
            if (isSC) return null
            isSC = true
            if (text.contains("VIRTUAL")) return Radio("เวอร์ชวลเซฟตี้คาร์ ลดความเร็ว รักษาเดลต้าไว้",
                "Virtual safety car. Slow down and keep the delta positive.", true)
            return Radio("เซฟตี้คาร์ออก เซฟตี้คาร์ออก ลดความเร็ว นี่เป็นจังหวะเข้าพิทที่ดี",
                "Safety car, safety car. Slow down. This is a good window to box.", true)
        }
        // OCR อ่านพลาดได้บางเฟรม ต้องหายไปต่อเนื่องก่อนจึงถือว่าจบ
        if (isSC && ++scMisses >= 4) {
            isSC = false
            return Radio("เซฟตี้คาร์จบแล้ว กรีนแฟลก ลุยได้เลย", "Safety car is ending. Green flag, go go go.", true)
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
        if (posSeenCount >= 2) pos = p
        // อันดับสลับไปมาตอนสู้กัน รอให้นิ่งราว 8 วินาทีก่อนค่อยพูด
        if (posSeenCount < 7 || p == posCalled) return null
        val old = posCalled
        posCalled = p
        if (tyreAge == 0) return null
        return when {
            old == null -> null
            p == 1 -> Radio("ขึ้นนำแล้ว เราเป็นผู้นำ คุมจังหวะไว้", "You are P1. We lead the race. Manage the pace.")
            p < old -> Radio("แซงสวยมาก ตอนนี้อันดับ $p", "Good move. That is P$p.")
            isQuali -> null
            else -> Radio("เสียอันดับไป ตอนนี้อันดับ $p ใจเย็น ยังมีเวลา", "Position lost. We are P$p. Head down, still time.")
        }
    }

    fun nextLapManual(): List<Radio> = advanceTo(lap + 1)

    private fun wearPerLap(): Int = when (tire) { "SOFT" -> 6; "MED" -> 4; else -> 3 } +
        when (mode) { "PUSH" -> 2; "SAVE" -> -1; else -> 0 }

    private fun advanceTo(next: Int): List<Radio> {
        val diff = next - lap
        lap = next
        tyreAge = tyreAge?.plus(diff)
        // บอกระยะรอบเว้นรอบพอ อยากรู้ตอนไหนกดถามได้
        if (lap - gapLap >= 2) { gapDue = true; gapWait = 0; gapLap = lap }
        val onScreenData = car != null || compoundKnown
        if (boxQueued && !onScreenData) {
            fitTire(if (tire == "SOFT") "MED" else "HARD")
            return listOf(Radio("เข้าพิทเรียบร้อย ยางชุดใหม่ ดันได้เลย", "Good stop. Fresh tyres, push now.", true))
        }
        var step = wearPerLap()
        if (isSC) step = (step * 0.4).toInt().coerceAtLeast(1)
        wear = (wear - step * diff).coerceAtLeast(0)

        val left = if (totalLaps > 0) totalLaps - lap else Int.MAX_VALUE
        if (left == 0) return listOf(Radio("รอบสุดท้าย รอบสุดท้าย เอารถกลับบ้านให้ได้", "Final lap, final lap. Bring it home.", true))
        if (!onScreenData && left > 2 && wear < 22 && warnLevel < 2) {
            warnLevel = 2
            return listOf(Radio("บ็อกซ์ บ็อกซ์ ประเมินว่ายางใกล้หมดแล้ว เข้าพิทรอบนี้", "Box, box. Tyres are finished. Box this lap.", true))
        }
        if (!onScreenData && left > 2 && wear <= 32 && warnLevel < 1) {
            warnLevel = 1
            return listOf(Radio("ยางน่าจะเหลือราว $wear เปอร์เซ็นต์ เตรียมเข้าพิทเร็วๆ นี้", "Tyres are dropping off. Box window is opening."))
        }
        if (left > 2 && car?.worstTyre == Wear.ORANGE && lap - orangeSinceLap >= 2 && warnLevel < 2) return listOf(boxNow())
        if (left == 5) return listOf(Radio("เหลืออีก 5 รอบ", "Five laps to go."))
        if (lap % 5 == 0 && pos != null && tyreAge != null)
            return listOf(Radio("รอบที่ $lap อันดับ $pos ยางใช้มา $tyreAge รอบ", "Lap $lap. P$pos. Tyres are $tyreAge laps old."))
        return emptyList()
    }

    /** สรุปสถานการณ์ตอนคนขับกดถาม */
    fun report(): Radio {
        fun g(d: Double) = if (d >= 9.95) Math.round(d).coerceAtMost(78).toString() else String.format(java.util.Locale.US, "%.1f", d)
        val th = mutableListOf<String>(); val en = mutableListOf<String>()
        pos?.let { th += "อันดับ $it"; en += "P$it." }
        gapAhead?.let { th += "คันหน้าห่าง ${g(it)} วินาที"; en += "Gap ahead, ${g(it)}." + if (it >= 9.95) " seconds." else "" }
        gapBehind?.let { th += "คันหลังห่าง ${g(it)} วินาที"; en += "Car behind, ${g(it)}." + if (it >= 9.95) " seconds." else "" }
        tyreAge?.let { th += "ยางใช้มา $it รอบ"; en += "Tyres are $it laps old." }
        if (en.isEmpty()) { th += "เช็กวิทยุ วิศวกรพร้อมแล้ว"; en += "Radio check. Your engineer is ready." }
        return Radio(th.joinToString(" "), en.joinToString(" "), topic = "ask")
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
        retired = false; retiredMisses = 0; car = null; carSeen = null; carSeenCount = 0
        finished = false; finishedMisses = 0; driver = null; driverSeen = null; driverSeenCount = 0
        ahead = null; gapAhead = null; tyreAge = null; ageSeen = -1; ageSeenCount = 0
        compoundSeen = null; compoundSeenCount = 0; compoundKnown = false; penalty = 0; penaltySeen = 0
        inPitBox = false; lastPitLap = -1; orangeSinceLap = 0; behind = null; gapBehind = null; gapDue = false; gapLap = -9; posCalled = null; gapWait = 0; threatened = false; threatSeen = 0
        temp = null; bestTime = null
        fitTire("SOFT")
    }
}

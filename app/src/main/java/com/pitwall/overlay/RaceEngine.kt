package com.pitwall.overlay

/** ข้อความวิทยุหนึ่งข้อความ มีทั้งไทยและอังกฤษ */
data class Radio(val th: String, val en: String, val urgent: Boolean = false, val topic: String = "info",
    /** ใครพูด null = วิศวกร */
    val speaker: String? = null,
    /** บทที่พูดต่อทันที */
    val then: List<Radio> = emptyList(),
    /** ทีมขอให้ตัดสินใจ ขึ้นปุ่มตกลง/ปฏิเสธหลังพูดจบ */
    val decision: Boolean = false)

/** ยอมรับค่าใหม่เมื่อเห็นซ้ำติดกันครบจำนวน */
class Steady<T>(private val need: Int, start: T) {
    var value = start; private set
    private var seen = start
    private var count = 0
    /** คืน true ตอนที่ค่าที่ยืนยันแล้วเพิ่งเปลี่ยน */
    fun see(v: T): Boolean {
        if (v == seen) count++ else { seen = v; count = 1 }
        if (count < need || v == value) return false
        value = v
        return true
    }
}

/** A = เข้าพิทตามแผน, B = ลากยาว, C = อันเดอร์คัต */
enum class Plan { A, B, C }

const val BOSS = "TEAM PRINCIPAL"

/** คนขับ ใช้ตอนคำพูดเป็นของนักขับ เสียงและชื่อจะเปลี่ยนตามนั้น */
const val DRIVER = "DRIVER"

/** บทคนขับ มีไทยกับอังกฤษ อังกฤษต้องตรงกับไฟล์ driver.txt ทุกตัวอักษร */
fun drv(th: String, en: String, urgent: Boolean = false) = Radio(th, en, urgent, topic = "info", speaker = DRIVER)

/** คำบ่น คำด่าเบาๆ และเรื่องอาการรถ ที่คนขับพูดเล่นกับทีมได้ตอนผู้เล่นกดคุย */
val DRIVER_BANTER = listOf(
    drv("บอส ไม่ต้องบอกผมก็รู้ ผมรู้ว่าอะไรเสี่ยง", "Boss, you don't have to tell me. I know what's at stake."),
    drv("บอกเขาให้หยุดตะโกนหน่อย ผมทำเต็มที่แล้ว", "Tell him to stop shouting, I'm doing my best!"),
    drv("บอส ขอรถที่ไม่สั่นได้ไหม", "Boss, just give me a car that doesn't wobble, please."),
    drv("พวกคุณดูการแข่งอยู่หรือเปล่า หรือกำลังคุยโทรศัพท์อีกแล้ว", "Are you actually watching the race, or on the phone again?"),
    drv("ได้ เอาแต้มก็ได้ อย่าหวังว่าผมจะยิ้ม", "Fine. I'll take the points. Don't expect a smile."),
    drv("ผมไม่มีแรงเกาะถนนเลย ยางนี่ใหม่จริงเหรอ", "I have no grip at all. Are these tyres even new?"),
    drv("เบรกนิ่มมาก มีอะไรผิดปกติที่แป้นเบรก", "Brakes feel soft. Something is wrong with the pedal."),
    drv("กำลังเครื่องตก เสียเปรียบบนทางตรง", "The engine is down on power, I'm losing it on the straight."),
    drv("บ้าเอ้ย ทำไมปล่อยให้เขาแซงแบบนั้น", "Damn it, why did they let him past like that?"),
    drv("ท่านั้นมันอะไรกัน เกือบชนผมแล้ว", "What the hell was that move? He nearly had me!"),
    drv("ธงน้ำเงิน? ผมไม่หลบให้ใครทั้งนั้น", "Blue flags? I'm not moving over for anybody."),
    drv("เหนื่อยมาก แขนแทบไม่มีแรงแล้ว", "That was hard. My arms are burning out there."),
)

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
    /** อยู่ในพิทเลน จนกว่าจะเห็นยางชุดใหม่จริง */
    var inPitLane = false; private set
    private var pitGone = 0
    private var freshByAge = false
    private var tyre = Steady<Wear?>(3, null)
    private var missing = Steady(5, "")
    private var wing = Steady(8, "")
    private var body = Steady<Wear?>(4, null)
    private var boardMisses = 0
    private var heatSteady = Steady<Heat?>(5, null)
    val heat get() = heatSteady.value
    private var toldCold = false
    private var hotLap = -9
    private var toLeader: Double? = null
    private var endedSeen = 0
    private var startPos: Int? = null
    private var lastGapAhead: Double? = null
    private var lastGapBehind: Double? = null
    private var conditionLap = 0
    var plan: Plan? = null; private set
    var targetLap: Int? = null; private set
    /** แผน B ที่ไม่เข้าพิทอีกแล้ว */
    private var toTheEnd = false
    private var manualPlan = false
    private var undercutLap = -1
    private var stuckLaps = 0
    private var orderLap = 0
    private var lastStint: Int? = null

    private fun lapsLeft() = if (totalLaps > 0) totalLaps - lap else Int.MAX_VALUE
    private fun clearPlan() { plan = null; targetLap = null; toTheEnd = false; manualPlan = false; undercutLap = -1; stuckLaps = 0 }

    /** ยางชุดต่อไป เลือกจากจำนวนรอบที่จะเหลือหลังเข้าพิท */
    private fun nextTyre(stop: Int): Radio {
        val after = if (totalLaps > 0) totalLaps - stop else if (tire == "SOFT") 10 else 20
        return if (after <= 6) Radio("เราจะใส่ยางซอฟต์", "We will fit the soft tyre.")
        else if (after <= 12) Radio("เราจะใส่ยางมีเดียม", "We will fit the medium tyre.")
        else Radio("เราจะใส่ยางฮาร์ด", "We will fit the hard tyre.")
    }

    private fun planLine(): Radio? = when (plan) {
        Plan.A -> targetLap?.takeIf { it > lap }?.let {
            val t = nextTyre(it)
            Radio("แผน A เป้าหมายรอบที่ $it ${t.th}", "Plan A. Target lap $it. ${t.en}", topic = "tyre")
        } ?: Radio("แผน A เข้าพิทเมื่อยางถึงเวลา", "Plan A. We stop when the tyres are ready.", topic = "tyre")
        Plan.B -> if (toTheEnd) Radio("แผน B เราจะวิ่งยางชุดนี้จนจบ", "Plan B. We are going to the end on these tyres.", topic = "tyre")
            else Radio("แผน B ลากยางชุดนี้ให้ยาว", "Plan B. We go long on this set.", topic = "tyre")
        Plan.C -> Radio("แผน C เราจะอันเดอร์คัต ดันเลย รอบหน้าเข้าพิท", "Plan C. We go for the undercut. Push now, box next lap.", topic = "tyre")
        null -> null
    }

    /** ยางเริ่มเหลืองแปลว่ารู้อัตราสึกแล้ว ใช้คาดรอบที่จะเป็นสีส้ม (สัดส่วนจากคลิปจริง) */
    private fun makePlan(): Radio? {
        if (isQuali || manualPlan || lap == 0) return null
        val age = (tyreAge ?: (lap - maxOf(lastPitLap, 0))).coerceAtLeast(1)
        val stop = lap + maxOf(2, Math.round(age * 1.3).toInt())
        if (totalLaps > 0 && stop >= totalLaps - 2) { plan = Plan.B; toTheEnd = true; targetLap = null }
        else { plan = Plan.A; toTheEnd = false; targetLap = stop }
        return planLine()
    }

    /** กดค้างที่ปุ่มถาม */
    fun planReport(): Radio {
        val l = if (lap > 0 && !toTheEnd && lapsLeft() <= 2) Radio("ไม่ต้องเข้าพิทแล้ว", "No more stops needed.")
            else planLine() ?: Radio("แผน A เข้าพิทเมื่อยางถึงเวลา", "Plan A. We stop when the tyres are ready.")
        return l.copy(topic = "ask")
    }

    /** คนขับสั่งเปลี่ยนแผนเอง แผนนี้จะอยู่จนกว่าจะเข้าพิท */
    /** ทีมขอให้เปลี่ยนแผนเป็นอันเดอร์คัต ยังไม่เปลี่ยนจนกว่าคนขับจะตกลง */
    private var pendingPlan: Plan? = null
    private var declined = false

    /** ผู้เล่นกดตกลงหรือปฏิเสธแทนคนขับ */
    fun decide(accept: Boolean): Radio {
        val p = pendingPlan ?: return drv("รับทราบ", "Copy.")
        pendingPlan = null
        if (!accept) { declined = true; return drv("ไม่เอา ผมไม่เสี่ยงแบบนั้น", "Negative, I'm not risking that.", true) }
        plan = p; manualPlan = false; toTheEnd = false; targetLap = null
        undercutLap = lap + 1; warnLevel = 0
        return drv("รับทราบ อันเดอร์คัตมา", "Copy, undercut on.", true)
    }

    /** คนขับพูดเล่นหรือบ่นหนึ่งประโยค */
    fun talk(): Radio = DRIVER_BANTER.random().copy(topic = "ask")

    fun switchPlan(): Radio {
        val next = when (plan ?: Plan.A) { Plan.A -> Plan.B; Plan.B -> Plan.C; Plan.C -> Plan.A }
        plan = next; manualPlan = true; toTheEnd = false; warnLevel = 0
        undercutLap = if (next == Plan.C) lap + 1 else -1
        if (next != Plan.A) targetLap = null
        return when (next) {
            Plan.A -> Radio("รับทราบ เปลี่ยนเป็นแผน A", "Copy, switching to plan A.", topic = "ask")
            Plan.B -> Radio("รับทราบ เปลี่ยนเป็นแผน B ลากยาว", "Copy, switching to plan B.", topic = "ask")
            Plan.C -> Radio("รับทราบ เปลี่ยนเป็นแผน C อันเดอร์คัต", "Copy, switching to plan C.", topic = "ask")
        }
    }

    /** คำสั่งตามแผนเมื่อขึ้นรอบใหม่ */
    private fun planCall(): Radio? {
        val t = tyre.value ?: Wear.GREEN
        val f = gapAhead
        stuckLaps = if (f != null && f < 2.0) stuckLaps + 1 else 0
        if (lapsLeft() <= 2 || isSC) return null
        if (plan == Plan.C && undercutLap in 0..lap && warnLevel < 2) {
            warnLevel = 2
            return Radio("อันเดอร์คัตเริ่มแล้ว บ็อกซ์ บ็อกซ์ เข้าพิทรอบนี้", "Undercut is on. Box, box. Box this lap.", true)
        }
        val stop = targetLap ?: return null
        if (plan != Plan.A || t != Wear.YELLOW) return null
        if (!manualPlan && !declined && pendingPlan == null && stop - lap in 1..2 && stuckLaps >= 2 && lapsLeft() > 4) {
            pendingPlan = Plan.C
            return Radio("ทีมขอให้เปลี่ยนเป็นแผน C อันเดอร์คัต ตกลงไหม", "Team orders plan C, the undercut. Accept?", true, topic = "ask", decision = true)
        }
        return when (stop - lap) {
            2 -> Radio("เราต้องการระยะห่าง ขอสองรอบเร็วๆ", "We need a gap. Give me two quick laps.", topic = "tyre",
                then = listOf(drv("ยางเริ่มหมดแล้ว ผมดึงไม่ไหวแล้ว", "The tyres feel tired, the grip is fading lap by lap.")))
            1 -> Radio("ดันเลย ดันเลย ทุกเสี้ยววินาทีมีค่า", "Push now, push now. Every tenth counts.", topic = "tyre",
                then = listOf(drv("ผมกำลังดันเต็มที่แล้ว ให้ผมเห็นช่องหน่อย", "Right, I'm pushing now. Let's see what this car has got.")))
            else -> null
        }
    }

    /** คำสั่งวิธีขับ ตามระยะห่างและสภาพยางตอนนั้น */
    private fun order(): Radio? {
        val f = gapAhead; val b = gapBehind; val t = tyre.value ?: Wear.GREEN
        return when {
            f != null && f < 1.5 && heat == Heat.HOT -> Radio("ถอยออกมาหนึ่งวินาที ให้ยางเย็นลง", "Drop back a second and cool the tyres.")
            f != null && f < 1.0 -> Radio("โหมดบุก ใช้แบตบนทางตรง", "Attack mode. Use the battery on the straights.")
            b != null && b < 1.0 -> Radio("เราตั้งรับอยู่ เก็บแบตไว้ออกโค้ง", "We are defending now. Keep the battery for the corner exits.")
            t >= Wear.YELLOW && b != null && b > 3.0 -> Radio("ลดเพซลงนิดหนึ่ง เซฟยางไว้", "Bring the pace down a little. Save the tyres.")
            f != null && b != null && f > 3.0 && b > 3.0 -> Radio("ข้างหน้าโล่ง เข้าจังหวะของตัวเอง", "You have clean air. Settle into your rhythm.")
            (pos ?: 99) <= 3 -> Radio("ตำแหน่งบนสนามสำคัญที่สุด อย่าเสี่ยง", "Track position is key. Do not take risks.")
            plan != null && f != null -> Radio("แผนกำลังไปได้ดี ทำต่อไป", "The plan is working. Stick to it.")
            f != null -> Radio("ให้การแข่งมาหาเราเอง ใจเย็นๆ", "Let the race come to you. Be patient.")
            else -> null
        }
    }
    private var turn = 0

    /** สลับประโยคไปเรื่อยๆ จะได้ไม่พูดเหมือนเดิมทุกครั้ง */
    private fun <T> pick(vararg options: T): T = options[turn++ % options.size]
    private var lastPitLap = -1
    private var orangeSinceLap = 0
    private var finishedMisses = 0
    private var gapLap = -9
    private var posCalled: Int? = null
    private var threatened = false
    private var threatSeen = 0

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
            return listOf(Radio("รถเราจบแล้ว ดับเครื่องได้ ไม่เป็นไร เดี๋ยวเอาใหม่", "That is us out. Switch the car off. We go again.", true, then = listOf(
                Radio("โอเคไหม ดีแล้ว ไม่ต้องห่วงรถ รถซ่อมได้ กลับมาที่การาจแล้วค่อยคุยกัน", "Are you okay? Good. Don't worry about the car, we can fix cars. Come back to the garage and we will talk.", speaker = BOSS))))
        } else if (retired) {
            if (++retiredMisses < 4) return out
            reset()
        }
        if (Regex("""\bENDED\b""").containsMatchIn(text)) {
            finishedMisses = 0
            if (finished) return out
            // ENDED ขึ้นตอนผู้นำเข้าเส้น รอให้เราเข้าเส้นเองก่อน ตามระยะที่ห่างผู้นำ
            val wait = if (pos == 1) 1 else Math.ceil(((toLeader ?: 5.0) + 2) / 1.5).toInt().coerceIn(4, 45)
            rowPos?.let { seePos(it) }
            if (++endedSeen < wait) return out
            finished = true
            return listOf(finishScene())
        } else if (finished) {
            if (++finishedMisses < 4) return out
            reset()
        }
        if (text.contains("CHOOSE A TYRE")) { if (!isQuali) inPitLane = true; pitGone = 0; return out }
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
        lastStint = tyreAge ?: lastStint
        fitTire(tire); tyreAge = 0; orangeSinceLap = 0; inPitLane = false; pitGone = 0
        clearPlan()
        val last = totalLaps > 0 && lapsLeft() <= (lastStint ?: 5) + 2
        if (last) { plan = Plan.B; toTheEnd = true }
        return Radio("เปลี่ยนยางเรียบร้อย ระวังความเร็วในพิทเลน ออกไปแล้วดันได้เลย", "Tyres are on. Mind the pit lane limit, then push.", true, then = listOf(
            if (last) Radio("สตินท์สุดท้าย ไม่เข้าพิทแล้ว พารถไปถึงธง", "Final stint. No more stops, bring it to the flag.")
            else Radio("ยางใหม่ แผนใหม่ ดันสองรอบแล้วค่อยเข้าจังหวะ", "New tyres, new plan. Push for two laps, then settle in.")))
    }

    fun onBoard(row: BoardRow?): List<Radio> {
        if (row == null) { if (++boardMisses > 4) { gapAhead = null; gapBehind = null }; return emptyList() }
        boardMisses = 0
        if (finished || retired) return emptyList()
        if (row.driver == driverSeen) driverSeenCount++ else { driverSeen = row.driver; driverSeenCount = 1 }
        if (driver == null && driverSeenCount >= 3) driver = row.driver
        val out = mutableListOf<Radio>()
        ahead = row.ahead; gapAhead = row.gapAhead
        behind = row.behind; gapBehind = row.gapBehind
        row.toLeader?.let { toLeader = it }
        // PIT ขึ้นตั้งแต่เข้าเลน ยังไม่ได้เปลี่ยนยาง
        if (row.inPit && lap > 0 && lap != lastPitLap) { inPitLane = true; pitGone = 0 }
        else if (inPitLane && !row.inPit && ++pitGone > 12) { inPitLane = false; pitGone = 0 }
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
        if (out.isEmpty() && !row.inPit && !inPitLane) threat(row)?.let { out += it }
        return out
    }

    private fun sec(d: Double) = if (d >= 9.95) "${Math.round(d).coerceAtMost(78)}" else String.format(java.util.Locale.US, "%.1f", d.coerceAtLeast(0.1))
    private fun secEn(d: Double) = if (d >= 9.95) "${sec(d)} seconds" else sec(d)

    /** เตือนเมื่อคันหลังเข้ามาใกล้ */
    private fun threat(row: BoardRow): Radio? {
        if (isQuali || isSC || lap == 0) return null
        val b = row.gapBehind ?: return null
        if (b >= 1.5) { threatened = false; threatSeen = 0 }
        else if (b < 1.0 && !threatened && ++threatSeen >= 2) {
            threatened = true; threatSeen = 0
            val c = b.coerceAtLeast(0.2)
            return Radio("ระวัง คันหลังเข้ามาแล้ว ห่าง ${sec(c)} วินาที", "Car behind is closing. ${sec(c)}. Watch your mirrors.", topic = "alert")
        }
        return null
    }

    /** เรียกตอนวิทยุเงียบมานานพอ ใช้ตัวเลขล่าสุดเสมอ ไม่มีข้อมูลก็รอถามใหม่รอบหน้า */
    fun gapUpdate(): Radio? {
        if (isQuali || isSC || lap == 0 || inPitLane || finished || retired || lap == gapLap) return null
        val f = gapAhead; val b = gapBehind
        if (f == null && b == null) return null
        gapLap = lap
        val th = listOfNotNull(f?.let { "คันหน้าห่าง ${sec(it)} วินาที" }, b?.let { "คันหลังห่าง ${sec(it)} วินาที" }).joinToString(" ")
        val en = listOfNotNull(f?.let { "Gap ahead, ${secEn(it)}." }, b?.let { "Car behind, ${secEn(it)}." }).joinToString(" ")
        val f0 = lastGapAhead; val b0 = lastGapBehind
        lastGapAhead = f; lastGapBehind = b
        val tip = when {
            f != null && f < 1.0 -> pick(Radio("กดดันไว้", "Keep the pressure on."), Radio("ใกล้ไม่ถึงวินาทีแล้ว ลุยเลย", "You are within a second. Go get him."))
            b != null && b < 1.0 -> pick(Radio("ระวังหลัง", "Watch your mirrors."), Radio("คันหลังเร็วกว่า เตรียมป้องกัน", "Car behind is faster. Be ready to defend."))
            f != null && f0 != null && f < f0 - 0.4 -> Radio("เรากำลังไล่ทันคันหน้า", "We are catching the car ahead.")
            f != null && f0 != null && f > f0 + 0.8 -> Radio("เราเริ่มห่างคันหน้า", "We are losing time to the car ahead.")
            b != null && b0 != null && b > b0 + 0.4 -> Radio("เราทิ้งห่างคันหลังได้แล้ว", "We are pulling away from the car behind.")
            turn++ % 3 == 0 -> Radio("จังหวะดีแล้ว รักษาไว้", "Pace is good. Keep it there.")
            else -> null
        }
        return Radio(listOfNotNull(th, tip?.th).joinToString(" "), listOfNotNull(en, tip?.en).joinToString(" "))
    }

    /** เลขในวงกลมหน้าชื่อ ต้องอ่านได้ซ้ำและไม่เกินจำนวนรอบที่วิ่ง */
    fun onTyreAge(n: Int) {
        if (n == ageSeen) ageSeenCount++ else { ageSeen = n; ageSeenCount = 1 }
        if (ageSeenCount >= 2 && lap > 0 && n in 0..lap) {
            if (n == 0 && inPitLane && (tyreAge ?: 1) > 0) freshByAge = true
            tyreAge = n
        }
    }

    /** แต่ละเรื่องยืนยันแยกกัน ไอคอนส่วนหนึ่งกะพริบจะได้ไม่ทำให้อีกส่วนอ่านไม่ได้ */
    fun onCar(c: Car?): List<Radio> {
        if (c == null || retired || finished) return emptyList()
        car = c
        val out = mutableListOf<Radio>()
        val before = tyre.value
        val changed = c.seenTyres >= 3 && tyre.see(c.worstTyre)
        val now = tyre.value
        if (inPitLane) {
            // ในพิทล้อจะหายไปจากไอคอนตอนเปลี่ยน รอจนยางเขียวกลับมาครบ
            if ((changed && now == Wear.GREEN && before != null) || (freshByAge && now == Wear.GREEN && c.seenTyres == 4)) {
                freshByAge = false
                val hurt = (body.value ?: Wear.GREEN) > Wear.GREEN || wing.value != ""
                val fixed = hurt && c.body == Wear.GREEN && !c.brokenL && !c.brokenR
                pitted()?.let {
                    out += if (fixed) it.copy(th = it.th + " รถซ่อมแล้ว พร้อมลุย", en = it.en + " Car is repaired. You are good to go.") else it
                }
            }
            return out
        }
        val gone = when { c.seenTyres != 3 -> ""; c.fl == null -> "fl"; c.fr == null -> "fr"; c.rl == null -> "rl"; else -> "rr" }
        if (missing.see(gone) && gone != "") {
            val name = when (gone) { "fl" -> "หน้าซ้าย" to "front left"; "fr" -> "หน้าขวา" to "front right"
                "rl" -> "หลังซ้าย" to "rear left"; else -> "หลังขวา" to "rear right" }
            out += Radio("รถเสียหาย ล้อ${name.first}มีปัญหา ประคองรถไว้", "We have damage, ${name.second}. Take it easy.", true)
        }
        val broken = (if (c.brokenL) "L" else "") + (if (c.brokenR) "R" else "")
        val oldWing = wing.value
        if (wing.see(broken) && broken.length > oldWing.length) {
            val th = when (broken) { "LR" -> "ทั้งสองข้าง"; "L" -> "ฝั่งซ้าย"; else -> "ฝั่งขวา" }
            val en = when (broken) { "LR" -> "both sides"; "L" -> "left side"; else -> "right side" }
            out += Radio("ปีกหน้าเสียหาย$th หน้ารถจะไถลมากขึ้น", "Front wing damage, $en. Expect understeer.", true)
        }
        val oldBody = body.value ?: Wear.GREEN
        if (body.see(c.body) && (c.body ?: Wear.GREEN) > oldBody) out += when (c.body) {
            Wear.RED -> Radio("รถเสียหายหนัก เข้าพิทเมื่อมีจังหวะ", "Damage is critical. Box when you can.", true)
            Wear.ORANGE -> Radio("รถเสียหายมากขึ้น เลี่ยงเคิร์บไว้", "Damage is getting worse. Stay off the kerbs.", topic = "alert")
            else -> Radio("ตัวรถเริ่มเสียหาย เลี่ยงการปะทะ", "We are carrying some damage. Avoid contact.", topic = "alert")
        }
        if (!changed || now == null) return out
        if (now == Wear.ORANGE) orangeSinceLap = lap
        val ending = totalLaps > 0 && totalLaps - lap <= 2
        if (now > (before ?: Wear.GREEN)) out += when (now) {
            Wear.YELLOW -> pick(
                Radio("ยางเริ่มสึกแล้ว ถนอมไว้หน่อย", "Tyres are starting to go. Look after them.", topic = "tyre"),
                Radio("ยางเริ่มตกแล้ว บริหารยางหน่อย", "Some drop off now. Manage the tyres.", topic = "tyre")).let { m -> makePlan()?.let { m.copy(then = listOf(it)) } ?: m }
            Wear.ORANGE -> if (ending || isQuali || toTheEnd) Radio("ยางเป็นสีส้มแล้ว ประคองให้จบ", "Tyres are orange. Bring them to the end.", topic = "tyre")
                else Radio("ยางเป็นสีส้มแล้ว หน้าต่างพิทเปิด เตรียมเข้าพิท", "Tyres are orange. Pit window is open.", topic = "tyre", then = if (plan == Plan.B) emptyList() else listOf(nextTyre(lap + 1)))
            else -> if (ending || isQuali) Radio("ยางหมดแล้ว ประคองไว้", "Tyres are gone. Nurse it.", true) else boxNow()
        }
        return out
    }

    private fun boxNow(): Radio {
        warnLevel = 2
        return pick(
            Radio("บ็อกซ์ บ็อกซ์ ยางหมดแล้ว เข้าพิทรอบนี้", "Box, box. Tyres are finished. Box this lap.", true),
            Radio("โอเค เราจะเข้าพิท บ็อกซ์ บ็อกซ์", "Okay, we are boxing. Box, box.", true))
            .copy(then = listOf(drv("รับทราบ เข้าพิทแล้ว", "Understood. Box, box, I'm coming in.", true)))
    }

    /** สีไอคอนอุณหภูมิยาง เย็นแวบเดียวในโค้งช้าเป็นเรื่องปกติ ต้องค้างก่อนจึงเตือน */
    fun onHeat(h: Heat?): Radio? {
        if (h == null || retired || finished || inPitLane || !heatSteady.see(h)) return null
        return when (h) {
            Heat.COLD -> {
                toldCold = true
                if (isSC) Radio("เลี้ยงความร้อนยางไว้ด้วย", "Keep some heat in the tyres.", topic = "temp")
                else if (lastPitLap >= 0 && lap - lastPitLap <= 1) Radio("ยางยังเย็นอยู่ รอบแรกค่อยๆ ไป", "Cold tyres. Easy on the out lap.", topic = "temp")
                else pick(
                    Radio("ยางเย็นไป สร้างความร้อนก่อนค่อยดัน", "Tyres are cold. Build the temperature before you push.", topic = "temp"),
                    Radio("ยางยังเย็น ระวังตอนเบรก", "Tyres are still cold. Careful on the brakes.", topic = "temp"))
            }
            Heat.GOOD -> if (!toldCold || isSC) null else {
                toldCold = false
                Radio("อุณหภูมิยางได้ที่แล้ว ดันได้เลย", "Tyres are in the window. You can push now.", topic = "temp")
            }
            Heat.WARM -> null
            Heat.HOT -> if (lap - hotLap < 2) null else {
                hotLap = lap
                pick(Radio("ยางร้อนเกินไป ยกคันเร่งก่อนเบรก ให้เย็นลงหน่อย", "Tyres are overheating. Lift and coast, bring them down.", topic = "alert"),
                    Radio("อุณหภูมิยางสูงไป ผ่อนในโค้งเร็วหน่อย", "Tyre temps are too high. Ease off in the fast corners.", topic = "alert"))
            }
        }
    }

    /** สภาพยาง: ความร้อน ความสึก และเพลาที่สึกก่อน */
    private fun tyreState(): List<Radio> {
        val out = mutableListOf<Radio>()
        val t = temp?.takeIf { it in 40..110 && heat != null }
        if (t != null) out += Radio("อุณหภูมิยาง $t องศา", "Tyre temperature, $t degrees.")
        when (heat) {
            Heat.COLD -> out += Radio("ยางยังเย็น ระวังตอนเบรก", "Tyres are still cold. Careful on the brakes.")
            Heat.GOOD -> if (t == null) out += Radio("อุณหภูมิยางกำลังดี", "Tyre temps look good.")
            Heat.HOT -> out += Radio("อุณหภูมิยางสูงไป ผ่อนในโค้งเร็วหน่อย", "Tyre temps are too high. Ease off in the fast corners.")
            else -> {}
        }
        when (tyre.value) {
            Wear.GREEN -> out += Radio("ยางยังสภาพดี", "Tyres are still in good shape.")
            Wear.YELLOW -> out += Radio("ยางยังไหว สึกไปบ้าง", "Tyres are holding up, some wear.")
            else -> {}
        }
        val c = car
        if (c?.fl != null && c.fr != null && c.rl != null && c.rr != null) {
            val front = maxOf(c.fl, c.fr); val rear = maxOf(c.rl, c.rr)
            if (front > rear) out += Radio("ยางหน้าสึกเร็วกว่า", "Fronts are going off first.")
            else if (rear > front) out += Radio("ยางหลังสึกเร็วกว่า", "Rears are going off first.")
        }
        return out
    }

    private fun carState(): List<Radio> {
        if (car == null) return emptyList()
        val out = mutableListOf<Radio>()
        if (wing.value != "") out += Radio("ปีกหน้าเสียหาย เปลี่ยนได้ตอนเข้าพิท", "Front wing is damaged. We can change it at the stop.")
        when (body.value) {
            Wear.YELLOW -> out += Radio("รถเสียหายเล็กน้อย ไปต่อได้", "Damage is minor. We can carry on.")
            Wear.ORANGE -> out += Radio("รถเสียหายมากขึ้น เลี่ยงเคิร์บไว้", "Damage is getting worse. Stay off the kerbs.")
            Wear.RED -> out += Radio("รถเสียหายหนัก เข้าพิทเมื่อมีจังหวะ", "Damage is critical. Box when you can.")
            Wear.GREEN -> if (wing.value == "") out += Radio("รถดูสมบูรณ์ดี", "Car looks healthy from here.")
            null -> {}
        }
        return out
    }

    private fun join(parts: List<Radio>, topic: String) = if (parts.isEmpty()) null else
        Radio(parts.joinToString(" ") { it.th }, parts.joinToString(" ") { it.en }, topic = topic)

    /** กดถามซ้ำ: รายงานสภาพยางและรถ */
    fun carReport(): Radio = join(tyreState() + carState(), "ask") ?: report()

    /** เรื่องที่จะเล่าตอนวิทยุเงียบมานาน: ทุก 4 รอบเล่าสภาพรถ นอกนั้นเล่าระยะห่าง */
    fun smallTalk(): Radio? {
        if (isQuali || isSC || lap == 0 || inPitLane || finished || retired) return null
        if (lap % 4 == 3 && lap != conditionLap) {
            conditionLap = lap
            val worry = carState().filter { !it.en.startsWith("Car looks") }
            join((tyreState() + worry).take(3), "info")?.let { return it }
        }
        if (lap % 3 == 2 && lap != orderLap) order()?.let { orderLap = lap; return it }
        return gapUpdate()
    }

    private fun readSafetyCar(text: String): Radio? {
        if (text.contains("SAFETY CAR")) {
            scMisses = 0
            if (isSC) return null
            isSC = true
            if (text.contains("VIRTUAL")) return Radio("เวอร์ชวลเซฟตี้คาร์ ลดความเร็ว รักษาเดลต้าไว้",
                "Virtual safety car. Slow down and keep the delta positive.", true)
            val worn = (tyre.value ?: Wear.GREEN) >= Wear.YELLOW && (tyreAge ?: 0) >= 3
            val th = "เซฟตี้คาร์ออก เซฟตี้คาร์ออก ลดความเร็ว"; val en = "Safety car, safety car. Slow down."
            if (lap == 0 || isQuali) return Radio(th, en, true)
            if (worn && lapsLeft() > 3) {
                warnLevel = 2
                return Radio(th, en, true, then = listOf(Radio("เข้าพิทแบบคุ้มๆ ใต้เซฟตี้คาร์ บ็อกซ์ บ็อกซ์", "Cheap stop under the safety car. Box, box.")))
            }
            return Radio(th, en, true, then = listOf(Radio("อยู่ในสนาม อยู่ในสนาม เราไม่เข้าพิท", "Stay out, stay out. We are not stopping.")))
        }
        // OCR อ่านพลาดได้บางเฟรม ต้องหายไปต่อเนื่องก่อนจึงถือว่าจบ
        if (isSC && ++scMisses >= 4) {
            isSC = false
            return Radio("เซฟตี้คาร์จบแล้ว กรีนแฟลก ลุยได้เลย", "Safety car is ending. Green flag, go go go.", true)
        }
        return null
    }

    /** ฉากจบการแข่ง: วิศวกรบอกผล หัวหน้าทีมเข้ามาพูด แล้ววิศวกรพากลับพิท */
    private fun finishScene(): Radio {
        val slow = Radio("โอเค ลดความเร็วลง เก็บเศษยางระหว่างทางกลับด้วย", "Okay, slow the car down. Pick up some rubber on the way round.")
        val p = pos ?: return Radio("ธงตาหมากรุก", "Chequered flag.", true, then = listOf(slow))
        val gained = (startPos ?: p) - p
        val upTh = if (gained in 2..23) " วันนี้เราแซงขึ้นมา $gained อันดับ" else ""
        val upEn = if (gained in 2..23) " We made up $gained places today." else ""
        val podium = Radio("พารถกลับบ้าน จอดหลังป้าย แล้วดื่มด่ำกับมันให้เต็มที่", "Bring it home. Park behind the boards, and enjoy this one.")
        val pits = Radio("พารถกลับเข้าพิทเลน ขอบคุณมาก", "Bring it back to the pit lane, please. Thank you.")
        return when {
            p == 1 -> pick(
                Radio("ธงตาหมากรุก ธงตาหมากรุก พีวัน นายชนะการแข่งแล้ว สุดยอดจริงๆ", "Chequered flag, chequered flag. P1! You have won the race! Absolutely brilliant.", true),
                Radio("ธงมาแล้ว นายคือผู้ชนะ ขับได้สุดยอดมากเพื่อน", "And that is the flag. You are the race winner! What a drive, mate. What a drive.", true)
            ).copy(then = listOf(pick(
                Radio("สวัสดี จากพิทวอลล์นะ วันนี้ขับระดับปรมาจารย์ ไม่พลาดเลยสักครั้ง ทุกคนที่นี่กระโดดกันใหญ่ สนุกกับมัน นายคู่ควร", "Hello, it's the pit wall. That was a masterclass. Not one mistake all day. Everybody here is jumping up and down! Enjoy it. You earned this.", speaker = BOSS),
                Radio("เยส ชนะแล้ว ภูมิใจในตัวนายและทุกคนในการาจมาก รีบกลับมา แชมเปญจะหายเย็นแล้ว", "Yes! What a win! I am so proud of you, and of everybody in this garage. Get back here. The champagne is getting warm.", speaker = BOSS)), slow, podium))
            p <= 3 -> Radio("ธงตาหมากรุก อันดับ $p ขับได้เยี่ยมมาก ขึ้นโพเดียม$upTh", "Chequered flag. P$p. Superb drive, really well done. That is a podium.$upEn", true, then = listOf(
                Radio("วันนี้เยี่ยมมาก โพเดียมที่นายสู้มาทุกเมตร อันนี้เพื่อทั้งทีม เจอกันใต้โพเดียม", "Fantastic job today. A podium, and you fought for every metre of it. That one is for the whole team. See you under the podium.", speaker = BOSS), slow, podium))
            p <= 10 -> Radio("ธงตาหมากรุก อันดับ $p ได้แต้ม ทำได้ดีมาก$upTh", "Chequered flag. P$p. That is points. Solid job, well done.$upEn", true, then = listOf(
                Radio("วันนี้ดีมาก ได้แต้ม แข่งสะอาด รถกลับมาครบ แชมป์สร้างกันแบบนี้แหละ ขอบคุณ", "Good job today. Good points, clean race, and the car came home in one piece. That is how championships are built. Thank you.", speaker = BOSS), slow, pits))
            else -> Radio("ธงตาหมากรุก อันดับ $p วันนี้ยากหน่อย เดี๋ยวดูข้อมูลแล้วกลับมาให้แกร่งกว่าเดิม$upTh", "Chequered flag. P$p. Tough one today. We will look at the data and come back stronger.$upEn", true, then = listOf(
                Radio("เฮ้ วันนี้ไม่ใช่วันของเรา แต่นายไม่เคยยอมแพ้ และเราทุกคนเห็น อันนี้เป็นความผิดของทีม เดี๋ยวจะทำรถให้ดีกว่านี้", "Hey. Not our day, I know. But you never gave up, and we all saw that. This one is on us. We will give you a better car.", speaker = BOSS), slow, pits))
        }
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

    /** คำชมตอนแซงสำเร็จ แล้วคนขับตอบกลับทันที */
    private fun praise(th: String, en: String) = Radio(th, en, then = listOf(drv("ใช่เลย แซงได้แล้ว ดูสิ!", "Yes! I got past him, look at that!")))

    private fun seePos(p: Int): Radio? {
        if (p == posSeen) posSeenCount++ else { posSeen = p; posSeenCount = 1 }
        if (posSeenCount >= 2) pos = p
        // อันดับสลับไปมาตอนสู้กัน รอให้นิ่งราว 8 วินาทีก่อนค่อยพูด
        if (posSeenCount < 7 || p == posCalled) return null
        val old = posCalled
        posCalled = p
        if (startPos == null && !isQuali && lap in 1..2) startPos = p
        if (tyreAge == 0) return null
        return when {
            old == null -> null
            p == 1 -> Radio("ขึ้นนำแล้ว เราเป็นผู้นำ คุมจังหวะไว้", "You are P1. We lead the race. Manage the pace.")
            p < old -> pick(
                praise("ทำได้ดีมาก แซงสะอาดมาก", "Brilliant move, that's a clean pass."),
                praise("สวยมาก ตอนนี้นายขึ้นมาแล้ว", "Beautiful move, you're ahead now."),
                praise("แซงสุดยอด การแข่งสวยมาก", "What a pass! Great racing."),
                praise("แซงเยี่ยมมาก รักษาแรงกดดันไว้", "Super overtake, keep the pressure on."),
                Radio("แซงสวยมาก ตอนนี้อันดับ $p", "Good move. That is P$p."), Radio("เยี่ยม ทำได้ดีมาก ตอนนี้อันดับ $p", "Nice move. Well done. P$p."))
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
        planCall()?.let { return listOf(it) }
        // เรียกเข้าพิทไปแล้วแต่ยังไม่เข้า เตือนซ้ำอีกครั้งเดียวในรอบถัดไป
        if (warnLevel == 2 && left > 2 && plan != Plan.B && (tyre.value ?: Wear.GREEN) >= Wear.ORANGE) {
            val again = boxNow(); warnLevel = 3
            return listOf(again)
        }
        val boxAt = if (plan == Plan.B) Wear.RED else Wear.ORANGE
        if (left > 2 && (tyre.value ?: Wear.GREEN) >= boxAt && lap - orangeSinceLap >= 1 && warnLevel < 2) return listOf(boxNow())
        if (left == 3) return listOf(Radio("เหลืออีก 3 รอบ ขับให้สะอาด", "Three laps to go. Keep it clean."))
        if (totalLaps >= 10 && lap == totalLaps / 2 + 1) return listOf(Radio("ผ่านครึ่งทางแล้ว ทำได้ดีมาก", "Halfway there. You are doing a great job."))
        if (left == 5 && tyre.value.let { it != null && it <= Wear.YELLOW }) return listOf(Radio("เหลือ 5 รอบ ดันเต็มที่ ใส่มาให้หมด", "Five laps left. Full push, give me everything you have."))
        if (left == 5) return listOf(Radio("เหลืออีก 5 รอบ", "Five laps to go."))
        if (lap % 5 == 0 && pos != null && tyreAge != null)
            return listOf(Radio("รอบที่ $lap อันดับ $pos ยางใช้มา $tyreAge รอบ", "Lap $lap. P$pos. Tyres are $tyreAge laps old."))
        return emptyList()
    }

    /** สรุปสถานการณ์ตอนคนขับกดถาม */
    fun report(): Radio {
        fun g(d: Double) = sec(d)
        val th = mutableListOf<String>(); val en = mutableListOf<String>()
        pos?.let { th += "อันดับ $it"; en += "P$it." }
        gapAhead?.let { th += "คันหน้าห่าง ${g(it)} วินาที"; en += "Gap ahead, ${g(it)}." + if (it >= 9.95) " seconds." else "" }
        gapBehind?.let { th += "คันหลังห่าง ${g(it)} วินาที"; en += "Car behind, ${g(it)}." + if (it >= 9.95) " seconds." else "" }
        tyreAge?.let { th += "ยางใช้มา $it รอบ"; en += "Tyres are $it laps old." }
        if (!isQuali && (totalLaps == 0 || totalLaps - lap > 2)) when (tyre.value) {
            Wear.ORANGE -> { th += "ยางส้มแล้ว เข้าพิทได้"; en += "Tyres are orange. Pit window is open." }
            Wear.RED -> { th += "ยางหมดแล้ว เข้าพิทรอบนี้"; en += "Box, box. Tyres are finished. Box this lap." }
            else -> {}
        }
        if (heat == Heat.COLD || heat == Heat.HOT) tyreState().firstOrNull { it.en.startsWith("Tyres are still cold") || it.en.startsWith("Tyre temps are too") }?.let { th += it.th; en += it.en }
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
        retired = false; retiredMisses = 0; car = null; tyre = Steady(3, null); missing = Steady(5, ""); wing = Steady(8, ""); body = Steady(4, null); heatSteady = Steady(5, null); toldCold = false; hotLap = -9; lastGapAhead = null; lastGapBehind = null; conditionLap = 0; clearPlan(); orderLap = 0; lastStint = null; toLeader = null; endedSeen = 0; startPos = null; pitGone = 0; boardMisses = 0
        finished = false; finishedMisses = 0; driver = null; driverSeen = null; driverSeenCount = 0
        ahead = null; gapAhead = null; tyreAge = null; ageSeen = -1; ageSeenCount = 0
        compoundSeen = null; compoundSeenCount = 0; compoundKnown = false; penalty = 0; penaltySeen = 0
        inPitLane = false; freshByAge = false; lastPitLap = -1; orangeSinceLap = 0; behind = null; gapBehind = null; gapLap = -9; posCalled = null; threatened = false; threatSeen = 0
        temp = null; bestTime = null
        fitTire("SOFT")
    }
}

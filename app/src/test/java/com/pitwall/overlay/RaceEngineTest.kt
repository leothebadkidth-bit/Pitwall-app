package com.pitwall.overlay

import org.junit.Assert.*
import org.junit.Test

class RaceEngineTest {
    private fun RaceEngine.see(t: String, times: Int = 2) = (1..times).flatMap { onScreen(t) }

    @Test fun joinsMidRaceAndCountsLaps() {
        val e = RaceEngine("MAI")
        e.see("LAP 10/20"); assertEquals(10, e.lap); assertEquals(20, e.totalLaps)
        e.see("LAP 11/20"); assertEquals(11, e.lap)
    }
    @Test fun singleMisreadIsIgnored() {
        val e = RaceEngine("MAI")
        e.see("LAP 5/20"); e.see("LAP 6/20", 1); assertEquals(5, e.lap)
    }
    @Test fun lapTimesAreNotLapNumbers() {
        val e = RaceEngine("MAI")
        e.see("LAP 1:23.456"); e.see("BEST LAP 1:23.456"); assertEquals(0, e.lap)
        assertEquals("1:23.456", e.bestTime)
    }
    @Test fun safetyCarSurvivesDroppedFrames() {
        val e = RaceEngine("MAI")
        assertEquals(1, e.see("SAFETY CAR", 3).size)
        e.see("X", 2); assertTrue(e.isSC)
        e.see("SAFETY CAR", 1); e.see("X", 4); assertFalse(e.isSC)
    }
    @Test fun positionUsesChosenDriver() {
        val e = RaceEngine("LEO")
        e.see("3 MAI\n4 LEO"); assertEquals(4, e.pos)
        e.see("4 LEO", 5)
        assertEquals(0, e.see("3 LEO\n4 MAI").size); assertEquals(3, e.pos)
        assertEquals(0, e.see("4 LEO", 3).size); assertEquals(1, e.see("3 LEO", 9).size)
    }
    @Test fun warnsOncePerStageThenPitResets() {
        val e = RaceEngine("MAI")
        e.see("LAP 1/40")
        val msgs = (2..20).flatMap { e.see("LAP $it/40") }
        assertEquals(2, msgs.size)
        e.toggleBox(); e.see("LAP 21/40")
        assertEquals(100, e.wear); assertEquals("MED", e.tire); assertFalse(e.boxQueued)
    }
    @Test fun noBoxCallAtTheEnd() {
        val e = RaceEngine("MAI")
        e.see("LAP 1/14")
        val msgs = (2..14).flatMap { e.see("LAP $it/14") }
        assertTrue(msgs.none { it.en.startsWith("Box, box") })
        assertTrue(msgs.last().en.startsWith("Final lap"))
    }
    @Test fun newRaceResets() {
        val e = RaceEngine("MAI")
        e.see("LAP 9/20"); e.see("LAP 1/20"); assertEquals(1, e.lap); assertEquals(100, e.wear)
    }

    @Test fun qualifyingScreen() {
        val e = RaceEngine("MAI")
        val m = e.see("YELLOW FLAG\nSECTOR 2\n16:55 QUALI\n07 LEC OUT LAP 51 KPH\n04 ANT ----- P BEST TIME --:--.---\nFASTEST TIME 1:20.111\n24 MAI")
        assertTrue(e.isQuali); assertEquals("16:55", e.timeLeft); assertEquals(24, e.pos)
        assertEquals(0, e.lap); assertNull(e.bestTime); assertEquals(2, m.size)
        assertEquals(1, e.see("04:59 QUALI").size)
    }
    @Test fun retiredIsCalledOnceAndSilencesTheRest() {
        val e = RaceEngine("MAI")
        assertEquals(1, e.see("16:55 QUALI\nRETIRED\n24 MAI", 5).size); assertTrue(e.retired)
        e.see("LAP 1/20", 6); assertFalse(e.retired); assertEquals(1, e.lap)
    }
    private fun shot(name: String): Triple<Int, Int, (Int, Int) -> Int> {
        val d = java.io.DataInputStream(java.util.zip.GZIPInputStream(javaClass.getResourceAsStream("/$name.gz")!!))
        val (w, h, x0, y0, cw) = List(5) { d.readInt() }; val ch = d.readInt()
        val b = ByteArray(cw * ch * 3); d.readFully(b)
        return Triple(w, h) { x, y ->
            if (x - x0 in 0 until cw && y - y0 in 0 until ch) {
                val i = ((y - y0) * cw + x - x0) * 3
                (b[i].toInt() and 255 shl 16) or (b[i + 1].toInt() and 255 shl 8) or (b[i + 2].toInt() and 255)
            } else 0
        }
    }
    private fun car(name: String) = shot(name).let { (w, h, p) -> CarIcon().read(w, h, p) }

    @Test fun readsRealCarIcons() {
        val g = Wear.GREEN; val y = Wear.YELLOW; val o = Wear.ORANGE
        assertEquals(Car(y, g, g, g, y, null, y, y), car("leo_car"))
        assertEquals(Car(g, g, g, g, g, g, g, g), car("car157"))
        assertEquals(Car(y, g, g, g, y, y, y, y), car("car283"))
        assertEquals(Car(g, g, g, g, o, o, o, o), car("car787"))
        assertEquals(Car(y, null, g, g, y, y, y, y, brokenL = true), car("car1164"))
        assertEquals(Car(y, null, g, g, o, o, o, o, brokenL = true), car("car1416"))
        // เปิดปีกอยู่ (สีฟ้า) ต้องไม่ตีความว่าเสียหาย
        for (t in listOf(264, 545, 607)) assertNull("open$t", car("open$t"))
        // รถปี 2026 เปิดปีกหน้าด้วย: ทาปีกหน้าเป็นสีฟ้าบนภาพจริงของ Leo
        val (w, h, p) = shot("leo_car")
        assertNull(CarIcon().read(w, h) { x, yy -> if (x in 1904..1918 && yy !in 436..443 && Colors.classify(p(x, yy)) == g) 0x3030FF else p(x, yy) })
        // ปีกที่แค่จางหรือหายไป ไม่ใช่สีดำ ก็ห้ามบอกว่าหัก
        val faded = CarIcon().read(w, h) { x, yy -> if (x in 1904..1918 && yy !in 436..443) 0xB0B0B0 else p(x, yy) }!!
        assertFalse(faded.brokenL || faded.brokenR)
        assertNull(CarIcon().read(1280, 590) { _, _ -> 0x404040 })
    }

    /** ตำแหน่งคำวัดจากคลิปจริง: แถวละ 20 พิกเซล */
    private fun words(vararg rows: Triple<Int, String, String>, y0: Int = 92) = rows.flatMapIndexed { i, (n, tag, gap) ->
        val y = y0 + 20 * i
        listOf(Word("%02d".format(n), 85, y - 5, 101, y + 5), Word(tag, 110, y - 5, 134, y + 5), Word(gap, 200, y - 5, 243, y + 5))
    }
    @Test fun findsPlayerRowTyreAndGapFromRealBoards() {
        val (_, h, p) = shot("board787")
        val w = words(Triple(1, "POL", "LAP"), Triple(2, "NOR", "+0.130"), Triple(3, "PIA", "+4.180"), Triple(4, "VER", "+10.848"))
        val me = Board.read(w, h, null, p)!!
        assertEquals("NOR", me.driver); assertEquals(2, me.pos); assertEquals("POL", me.ahead)
        assertEquals(0.130, me.gapAhead!!, 1e-6); assertEquals("SOFT", me.ring?.compound)
        val ver = Board.read(w, h, "VER", p)!!
        assertEquals("HARD", ver.ring?.compound); assertEquals(6.668, ver.gapAhead!!, 1e-6)
        val (_, h3, p3) = shot("board283")
        assertEquals("MED", Board.read(words(Triple(1, "POL", "LAP"), Triple(2, "VER", "+1.343"), Triple(3, "PIA", "+2.274"), Triple(4, "ANT", "+3.623")), h3, "ANT", p3)!!.ring?.compound)
        val (_, h2, p2) = shot("board1164")
        val n = Board.read(words(Triple(1, "PIA", "LAP"), Triple(2, "NOR", "+0.316")), h2, null, p2)!!
        assertEquals("NOR", n.driver); assertEquals("MED", n.ring?.compound)
    }

    private fun all(c: Wear) = Car(Wear.GREEN, Wear.GREEN, Wear.GREEN, Wear.GREEN, c, c, c, c)
    private fun RaceEngine.car3(c: Car) = (1..3).flatMap { onCar(c) }
    @Test fun raceLikeTheClip() {
        val e = RaceEngine("MAI")
        assertTrue(e.see("VIRTUAL SAFETY CAR\nLAP 1/ 19 RACE")[0].en.startsWith("Virtual"))
        e.see("LAP 1/19", 4); assertFalse(e.isSC)
        repeat(3) { e.onBoard(BoardRow("NOR", 18, "PER", 0.4, false, null, Ring("SOFT", 0, 0, 8))) }
        assertEquals("NOR", e.driver); e.onTyreAge(1); e.onTyreAge(1)
        assertEquals(0, e.car3(all(Wear.GREEN)).size)
        e.see("LAP 2/19"); assertEquals(1, e.car3(all(Wear.YELLOW)).size)
        e.see("LAP 3/19"); e.see("LAP 4/19"); e.see("LAP 5/19"); assertEquals(5, e.tyreAge)
        assertTrue(e.car3(all(Wear.ORANGE)).single().en.contains("Pit window"))
        assertTrue(e.see("LAP 6/19").single().en.contains("Box, box"))
        // เข้าเลนแล้ว PIT ขึ้น แต่ยังไม่ถึงช่อง ต้องเงียบ
        val lane = BoardRow("NOR", 9, "TSU", null, true, null, Ring("SOFT", 0, 0, 8))
        assertEquals(0, (1..6).flatMap { e.onBoard(lane) + e.onCar(all(Wear.ORANGE)) }.size); assertTrue(e.inPitLane)
        val lifted = Car(Wear.GREEN, Wear.GREEN, Wear.GREEN, Wear.GREEN, null, null, null, null)
        assertEquals(0, (1..4).flatMap { e.onBoard(lane) + e.onCar(lifted) }.size)
        assertTrue(e.car3(all(Wear.GREEN)).single().en.startsWith("Tyres are on")); assertEquals(0, e.tyreAge)
        assertEquals(0, (1..6).flatMap { e.onBoard(lane) + e.onCar(all(Wear.GREEN)) }.size); assertFalse(e.inPitLane)
        val hurt = all(Wear.GREEN).copy(wingL = null, brokenL = true)
        assertEquals(0, (1..5).flatMap { e.onCar(hurt) }.size)
        assertTrue((1..5).flatMap { e.onCar(hurt) }.single().en.contains("left side"))
        e.onScreen("X", 2); e.onScreen("X", 2)
        assertEquals(0, e.see("RACE\n01 VER ENDED\n02 NOR +0.349", 2).size)
        assertTrue(e.see("RACE\n01 VER ENDED\n02 NOR +0.349", 10).single().en.contains("P2")); assertTrue(e.finished)
    }
    @Test fun staysOutOnOrangeGetsBoxCall() {
        val e = RaceEngine("MAI")
        e.see("LAP 6/19"); e.car3(all(Wear.ORANGE))
        assertTrue(e.see("LAP 7/19").single().en.startsWith("Box, box")); assertTrue(e.see("LAP 8/19").none { it.en.startsWith("Box") })
    }

    @Test fun gapsOnCompactAndFullBoards() {
        val none = { _: Int, _: Int -> 0 }
        val c = Board.read(words(Triple(4, "HAM", "GAP"), Triple(5, "NOR", "+0.856"), Triple(6, "PIA", "+2.864")), 590, "NOR", none)!!
        assertEquals(0.856, c.gapAhead!!, 1e-6); assertEquals(2.864, c.gapBehind!!, 1e-6); assertEquals("PIA", c.behind)
        val f = Board.read(words(Triple(1, "VER", "LAP"), Triple(2, "POL", "+3.316"), Triple(3, "NOR", "+3.497"), Triple(4, "PIA", "+5.000")), 590, "NOR", none)!!
        assertEquals(0.181, f.gapAhead!!, 1e-6); assertEquals(1.503, f.gapBehind!!, 1e-6)
        val p1 = Board.read(words(Triple(1, "NOR", "LAP"), Triple(2, "POL", "+0.525")), 590, "NOR", none)!!
        assertNull(p1.gapAhead); assertEquals(0.525, p1.gapBehind!!, 1e-6)
    }
    @Test fun gapUpdateUsesLatestNumbersOncePerLap() {
        val e = RaceEngine("NOR")
        fun row(f: Double?, b: Double?) = BoardRow("NOR", 3, "POL", f, false, null, null, "PIA", b)
        e.see("LAP 9/19"); e.onBoard(row(null, null)); assertNull(e.gapUpdate())
        e.onBoard(row(2.0, 3.0)); assertTrue(e.gapUpdate()!!.en.startsWith("Gap ahead, 2.0. Car behind, 3.0.")); assertNull(e.gapUpdate())
        e.see("LAP 10/19"); e.onBoard(row(0.4, 12.2))
        assertTrue(e.gapUpdate()!!.en.startsWith("Gap ahead, 0.4. Car behind, 12 seconds. "))
        assertTrue((1..5).flatMap { e.onBoard(row(2.0, 0.7)) }.single().topic == "alert")
    }
    @Test fun boardSurvivesCommonOcrMistakes() {
        val none = { _: Int, _: Int -> 0 }
        val w = words(Triple(4, "HAM", "GAP"), Triple(5, "NOR", "+O.856"), Triple(6, "P1A", "+2,864")).map { if (it.text == "05") it.copy(text = "O5") else it }
        val c = Board.read(w, 590, "NOR", none)!!
        assertEquals(5, c.pos); assertEquals(0.856, c.gapAhead!!, 1e-6); assertEquals(2.864, c.gapBehind!!, 1e-6)
    }

    @Test fun readsTyreHeatFromRealFrames() {
        fun heat(n: String) = shot(n).let { (w, h, p) -> CarIcon().run { read(w, h, p); heat(w, h, p) } }
        assertEquals(Heat.GOOD, heat("leo_car")); assertEquals(Heat.GOOD, heat("heatgood")); assertEquals(Heat.GOOD, heat("heatyellowbg"))
        assertEquals(Heat.COLD, heat("heatcold")); assertEquals(Heat.COLD, heat("heatcold2"))
    }
    @Test fun heatTalk() {
        val e = RaceEngine("NOR"); e.see("LAP 2/19")
        fun h(x: Heat, n: Int = 5) = (1..n).mapNotNull { e.onHeat(x) }
        assertEquals(0, h(Heat.GOOD).size); assertEquals(0, h(Heat.COLD, 3).size); assertEquals(0, h(Heat.GOOD).size)
        assertTrue(h(Heat.COLD).single().en.contains("cold")); assertTrue(h(Heat.GOOD).single().en.contains("in the window"))
        assertEquals("alert", h(Heat.HOT).single().topic)
    }
    private val clips = java.io.File("src/main/assets").let { ClipVoice(it.resolve("miles.txt").inputStream(), it.resolve("miles.ulaw").inputStream()) }
    @Test fun carReportsAreSpeakable() {
        for (t in Wear.values()) for (b in Wear.values()) for (h in Heat.values()) {
            val e = RaceEngine("NOR"); e.see("LAP 3/19\n94° KPH")
            val c = Car(b, Wear.GREEN, Wear.GREEN, Wear.GREEN, t, t, Wear.GREEN, Wear.GREEN, brokenL = b == Wear.RED)
            repeat(9) { e.onCar(c); e.onHeat(h) }
            for (r in listOf(e.carReport(), e.report(), e.smallTalk()!!)) assertNotNull(r.en, clips.plan(r.en))
            assertTrue(e.carReport().en.startsWith("Tyre temperature, 94 degrees."))
        }
    }
    @Test fun gapTipsVaryAndFollowTheTrend() {
        val e = RaceEngine("NOR")
        fun row(f: Double, b: Double) = BoardRow("NOR", 3, "POL", f, false, null, null, "PIA", b)
        e.see("LAP 8/19"); e.onBoard(row(4.0, 5.0)); e.gapUpdate()
        e.see("LAP 9/19"); e.onBoard(row(3.0, 5.0)); val m = e.gapUpdate()!!
        assertTrue(m.en.endsWith("We are catching the car ahead.")); assertNotNull(clips.plan(m.en))
    }

    @Test fun finishScenesForEveryPosition() {
        for (p in 1..24) for (n in 0..1) {
            val e = RaceEngine("NOR"); e.see("LAP 1/3")
            repeat(9) { e.onScreen("LAP 1/3", minOf(24, p + 4)) }
            repeat(3) { e.onScreen("LAP 3/3", p) }
            val r = (1..50).flatMap { e.onScreen("01 VER ENDED", p) }.single()
            val all = listOf(r) + r.then
            assertEquals(4, all.size); assertEquals(BOSS, all[1].speaker)
            all.forEach { assertNotNull(it.en, clips.plan(it.en)) }
            if (p in 2..20) assertTrue(r.en.contains("We made up 4 places today."))
        }
    }
    @Test fun waitsForOurOwnFinish() {
        val e = RaceEngine("NOR"); e.see("LAP 3/3"); e.onScreen("LAP 3/3", 9)
        repeat(3) { e.onScreen("LAP 3/3", 9) }
        e.onBoard(BoardRow("NOR", 9, "POL", 1.0, false, null, null, toLeader = 28.0))
        assertEquals(0, (1..19).flatMap { e.onScreen("01 VER ENDED", 9) }.size)
        assertEquals(1, (1..5).flatMap { e.onScreen("01 VER ENDED", 8) }.size)
    }

    private fun speakable(r: Radio) { (listOf(r) + r.then).forEach { assertNotNull(it.en, clips.plan(it.en)) } }
    @Test fun planAThenBoxOnTarget() {
        val e = RaceEngine("NOR"); (1..3).forEach { e.see("LAP $it/19") }; repeat(2) { e.onTyreAge(3) }
        val y = e.car3(all(Wear.YELLOW)).single(); speakable(y)
        assertEquals("Plan A. Target lap 7. We will fit the medium tyre.", y.then.single().en)
        assertEquals(y.then.single().en, e.planReport().en)
        e.see("LAP 4/19"); assertTrue(e.see("LAP 5/19").single().en.startsWith("We need a gap"))
        assertTrue(e.see("LAP 6/19").single().en.startsWith("Push now")); speakable(e.car3(all(Wear.ORANGE)).single())
        assertTrue(e.see("LAP 7/19").single().en.contains("Box, box"))
    }
    @Test fun undercutWhenStuckBehindSomeone() {
        val e = RaceEngine("NOR"); (1..3).forEach { e.see("LAP $it/19") }; repeat(2) { e.onTyreAge(3) }; e.car3(all(Wear.YELLOW))
        e.onBoard(BoardRow("NOR", 5, "POL", 0.8, false, null, null))
        e.see("LAP 4/19"); val c = e.see("LAP 5/19").single(); assertTrue(c.decision); assertTrue(c.en.startsWith("Team orders plan C")); speakable(c)
        assertEquals("Copy, undercut on.", e.decide(true).en)
        assertTrue(e.see("LAP 6/19").single().en.startsWith("Undercut is on"))
    }
    @Test fun declinedUndercutIsNotAskedAgain() {
        val e = RaceEngine("NOR"); (1..3).forEach { e.see("LAP $it/19") }; repeat(2) { e.onTyreAge(3) }; e.car3(all(Wear.YELLOW))
        e.onBoard(BoardRow("NOR", 5, "POL", 0.8, false, null, null))
        e.see("LAP 4/19"); assertTrue(e.see("LAP 5/19").single().decision)
        val no = e.decide(false); assertEquals("Negative, I'm not risking that.", no.en); assertEquals(DRIVER, no.speaker)
        assertTrue(e.see("LAP 6/19").none { it.decision })
    }
    @Test fun driverBanterIsSpokenByTheDriver() {
        val e = RaceEngine("NOR")
        repeat(20) { val r = e.talk(); assertEquals(DRIVER, r.speaker); assertTrue(r.en.isNotBlank()) }
        assertTrue(DRIVER_BANTER.all { it.speaker == DRIVER })
    }
    @Test fun goesToTheEndWhenRaceIsShort() {
        val e = RaceEngine("NOR"); (10..15).forEach { e.see("LAP $it/19") }; repeat(2) { e.onTyreAge(4) }
        assertTrue(e.car3(all(Wear.YELLOW)).single().then.single().en.startsWith("Plan B. We are going to the end"))
        assertTrue(e.car3(all(Wear.ORANGE)).single().en.contains("Bring them to the end"))
        assertTrue(e.see("LAP 16/19").none { it.en.contains("Box") })
    }
    @Test fun safetyCarDecision() {
        val a = RaceEngine("NOR"); a.see("LAP 2/19"); val stay = a.see("SAFETY CAR").single(); speakable(stay); assertTrue(stay.then.single().en.startsWith("Stay out"))
        val b = RaceEngine("NOR"); b.see("LAP 5/19"); repeat(2) { b.onTyreAge(5) }; b.car3(all(Wear.YELLOW))
        val box = b.see("SAFETY CAR").single(); speakable(box); assertTrue(box.then.single().en.startsWith("Cheap stop"))
    }
    @Test fun driverCanOrderPlans() {
        val e = RaceEngine("NOR"); e.see("LAP 6/19"); speakable(e.planReport())
        val said = (1..3).map { e.switchPlan().also { r -> speakable(r); speakable(e.planReport()) }.en }
        assertEquals(listOf("Copy, switching to plan B.", "Copy, switching to plan C.", "Copy, switching to plan A."), said)
        e.switchPlan(); e.car3(all(Wear.ORANGE)); assertTrue(e.see("LAP 7/19").none { it.en.contains("Box") })
    }
    @Test fun drivingOrdersAreSpeakable() {
        for (f in listOf(0.5, 2.0, 6.0)) for (b in listOf(0.5, 2.0, 6.0)) for (t in Wear.values()) for (h in Heat.values()) {
            val e = RaceEngine("NOR"); e.see("LAP 8/19"); repeat(9) { e.onCar(all(t)); e.onHeat(h) }
            e.onBoard(BoardRow("NOR", 5, "POL", f, false, null, null, "PIA", b)); speakable(e.smallTalk()!!)
        }
    }
}

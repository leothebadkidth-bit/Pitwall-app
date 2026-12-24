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
        assertEquals(1, e.see("3 LEO\n4 MAI").size); assertEquals(3, e.pos)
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
    @Test fun readsRealCarIcon() {
        val rows = javaClass.getResource("/car_icon.txt")!!.readText().trim().lines()
        val w = CarIcon.read(2436, 1080) { x, y ->
            rows[(y - 414) / 2].substring((x - 1900) / 2 * 6).take(6).toInt(16)
        }
        assertEquals(Wheels(Wear.YELLOW, null, Wear.YELLOW, Wear.YELLOW), w)
        assertNull(CarIcon.read(2436, 1080) { _, _ -> 0x404040 })
    }
    @Test fun tyreColoursDriveTheBoxCall() {
        val e = RaceEngine("MAI")
        fun all(c: Wear) = (1..3).flatMap { e.onWheels(Wheels(c, c, c, c)) }
        assertEquals(0, all(Wear.GREEN).size); assertEquals(1, all(Wear.YELLOW).size)
        assertEquals(1, all(Wear.ORANGE).size)
        assertTrue(all(Wear.RED).single().en.startsWith("Box, box"))
        assertTrue(all(Wear.GREEN).single().en.startsWith("Fresh"))
    }
}

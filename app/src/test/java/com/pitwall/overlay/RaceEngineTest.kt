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
}

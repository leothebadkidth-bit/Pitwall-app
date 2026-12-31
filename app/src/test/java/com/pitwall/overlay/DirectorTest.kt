package com.pitwall.overlay

import org.junit.Assert.*
import org.junit.Test

class DirectorTest {
    private val info = Radio("ก", "info one"); private val box = Radio("ข", "box", true)

    /** จำลองแข่ง 10 นาทีที่มีเรื่องใหม่ให้พูดทุก 1.2 วินาที */
    private fun spoken(t: Director.Talk): Int {
        val d = Director(t); var n = 0; var now = 0L; var busyUntil = 0L; var i = 0
        while (now < 600_000) {
            d.offer(Radio("", "msg ${i++}"), now)
            if (now >= busyUntil && d.next(now) != null) { n++; busyUntil = now + 3000; d.ended(busyUntil) }
            now += 1200
        }
        return n
    }
    @Test fun staysQuietMostOfTheTime() {
        assertEquals(0, spoken(Director.Talk.LOW))
        assertTrue(spoken(Director.Talk.NORMAL) in 8..12); assertTrue(spoken(Director.Talk.HIGH) in 16..23)
    }
    @Test fun urgentBreaksSilenceAndStaleInfoIsDropped() {
        val d = Director(); d.offer(info, 0); assertNotNull(d.next(0)); d.ended(3000)
        d.offer(Radio("", "info two"), 5000); assertNull(d.next(5000)); assertNull(d.next(60_000))
        d.offer(box, 61_000); assertEquals(box, d.next(61_000)); d.ended(63_000)
        d.offer(box, 70_000); assertNull(d.next(70_000))
    }
    @Test fun askAlwaysAnswers() {
        val d = Director(Director.Talk.LOW); val a = Radio("", "P3.", topic = "ask")
        d.offer(a, 0); assertEquals(a, d.next(0)); d.ended(1000); d.offer(a, 1100); assertEquals(a, d.next(1100))
    }
    @Test fun alertsDoNotRepeatQuickly() {
        val d = Director(); d.offer(Radio("", "closing 0.7", topic = "alert"), 0); assertNotNull(d.next(0)); d.ended(2000)
        d.offer(Radio("", "closing 0.6", topic = "alert"), 40_000); assertNull(d.next(40_000))
    }
}

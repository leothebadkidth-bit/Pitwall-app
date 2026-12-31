package com.pitwall.overlay

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ClipVoiceTest {
    private val v = File("src/main/assets").let { ClipVoice(it.resolve("miles.txt").inputStream(), it.resolve("miles.ulaw").inputStream()) }
    private val d = File("src/main/assets").let { ClipVoice(it.resolve("driver.txt").inputStream(), it.resolve("driver.ulaw").inputStream()) }

    @Test fun picksNumbersCorrectly() {
        assertEquals(listOf("gap ahead, 0.4", "car behind", "12", "seconds", "watch your mirrors"),
            v.plan("Gap ahead, 0.4. Car behind, 12 seconds. Watch your mirrors."))
        assertEquals(listOf("okay", "lap", "12", "p3", "tyres are", "4", "laps old"), v.plan("Okay. Lap 12. P3. Tyres are 4 laps old."))
        assertNull(v.plan("Something never recorded"))
    }
    @Test fun audioHasSensibleLengthAndLevel() {
        val p = v.speak("Box, box. Tyres are finished. Box this lap.")!!
        assertTrue(p.samples.size / p.rate.toFloat() in 2f..7f); assertTrue(p.samples.maxOrNull()!! in 0.5f..1f)
    }

    /** ทุกประโยคอังกฤษในโค้ดต้องพูดด้วยคลิปที่อัดไว้ได้ */
    @Test fun everyEngineLineIsRecorded() {
        val src = File("src/main/java/com/pitwall/overlay")
        val fill = listOf("p" to 3, "pos" to 4, "lap" to 7, "n" to 9, "it" to 16, "t" to 94, "tyreAge" to 5, "sector" to 2, "mark" to 5)
        val missing = mutableListOf<String>(); var count = 0
        for (f in listOf("RaceEngine.kt", "OverlayService.kt", "MainActivity.kt")) {
            val code = src.resolve(f).readText()
            Regex("\"[^\"\\n]*[฀-๿][^\"\\n]*\",\\s*\"([A-Z][^\"\\n]*)\"").findAll(code).forEach { m ->
                // บทคนขับอัดอยู่คนละชุด ต้องเทียบกับ driver.txt
                val driver = code.substring(maxOf(0, m.range.first - 6), m.range.first).endsWith("drv(")
                var t = m.groupValues[1]
                if (t.contains("mark minute") || t.contains("t.en")) return@forEach
                t = t.replace("\${name.second}", "front left").replace("\$upEn", " We made up 4 places today.").replace("\$en", "left side").replace("\${sec(c)}", "0.7")
                fill.forEach { (k, x) -> t = t.replace(Regex("\\$" + k + "\\b"), "$x") }
                count++
                if ((if (driver) d else v).plan(t) == null) missing += t
            }
        }
        listOf("Less than 5 minutes remaining.", "Less than 1 minute remaining.", "Qualifying. Session time remaining, 16 minutes. Warm the tyres and find a gap.",
            "P3. Gap ahead, 0.4. Tyres are orange. Pit window is open.", "Gap ahead, 12 seconds. Car behind, 0.8. Watch your mirrors.",
            "We have a 10 second penalty. Keep it clean.", "We have a time penalty. Keep it clean.", "Right. Car behind, 1.2. Watch your mirrors.",
            "Front wing damage, both sides. Expect understeer.", "Gap ahead, 0.4. Keep the pressure on.", "P4. Gap ahead, 12. seconds. Car behind, 0.8. Tyres are 6 laps old.").forEach { if (v.plan(it) == null) missing += it }
        for (n in 0..78) assertNotNull(v.plan("Lap $n."))
        for (n in 1..99) assertNotNull(v.plan("Gap ahead, ${n / 10}.${n % 10}."))
        if (missing.isNotEmpty()) println("MISSING $missing"); assertEquals(emptyList<String>(), missing); assertTrue("found $count", count > 20)
    }
}

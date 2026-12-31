package com.pitwall.overlay

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** คำหนึ่งคำที่ OCR อ่านได้พร้อมตำแหน่งบนจอ */
data class Word(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val cy get() = (top + bottom) / 2
}

data class Ring(val compound: String, val cx: Int, val cy: Int, val radius: Int)

data class BoardRow(
    val driver: String, val pos: Int, val ahead: String?, val gapAhead: Double?,
    val inPit: Boolean, val penalty: Int?, val ring: Ring?,
    val behind: String? = null, val gapBehind: Double? = null,
    /** ระยะถึงผู้นำ มีเฉพาะตอน leaderboard แบบเต็ม */
    val toLeader: Double? = null
)

/** อ่านแถวของผู้เล่นใน leaderboard แถวของเราคือแถวที่ช่องเวลาเป็นแถบสีเขียว */
object Board {
    private data class Row(val tag: String, val pos: Int, val x: Int, val cy: Int)

    /** แก้ตัวอักษรที่ OCR ชอบอ่านสลับกับตัวเลข */
    private fun digits(t: String) = t.map { when (it) { 'O', 'Q', 'D' -> '0'; 'I', 'L', '|' -> '1'; 'Z' -> '2'; 'S' -> '5'; 'B' -> '8'; else -> it } }.joinToString("")
    private fun number(t: String) = if (t.length in 1..2) digits(t).toIntOrNull() else null

    fun read(words: List<Word>, h: Int, driver: String?, pixel: (Int, Int) -> Int): BoardRow? {
        val rows = words.mapNotNull { w ->
            val joined = Regex("""^(\d{2})([A-Z]{3})$""").find(w.text)
            if (joined != null) Row(joined.groupValues[2], joined.groupValues[1].toInt(), w.left + (w.right - w.left) * 45 / 100, w.cy)
            else if (!Regex("""^[A-Z][A-Z0-9]{2}$""").matches(w.text)) null
            else words.filter { n ->
                n.right <= w.left + h / 200 && w.left - n.left < h * 0.075 && abs(n.cy - w.cy) < h * 0.012 && number(n.text) != null
            }.maxByOrNull { it.right }?.let { Row(w.text, number(it.text)!!, w.left, w.cy) }
        }.filter { it.pos in 1..24 }

        val me = rows.firstOrNull { driver != null && it.tag == driver }
            ?: (if (driver == null) rows.firstOrNull { isGreen(it, h, pixel) } else null) ?: return null
        fun line(r: Row) = words.filter { abs(it.cy - r.cy) < h * 0.012 && it.left > r.x + h * 0.05 && it.left < r.x + h * 0.30 }
            .sortedBy { it.left }.joinToString(" ") { it.text }
        fun gap(r: Row): Double? = line(r).split(" ").filter { t -> t.any { it.isDigit() } }.firstNotNullOfOrNull { t ->
            Regex("""^\D?(\d{1,3})[.,:]?(\d{3})$""").find(digits(t))?.let { "${it.groupValues[1]}.${it.groupValues[2]}".toDouble() }
        }

        val mine = line(me)
        // แถวติดกันบนจอเชื่อได้กว่าเลขอันดับที่อาจอ่านผิด
        val front = rows.firstOrNull { me.cy - it.cy in (h * 0.022).toInt()..(h * 0.045).toInt() } ?: rows.firstOrNull { it.pos == me.pos - 1 }
        val back = rows.firstOrNull { it.cy - me.cy in (h * 0.022).toInt()..(h * 0.045).toInt() } ?: rows.firstOrNull { it.pos == me.pos + 1 }
        val myGap = gap(me)
        val compact = front != null && Regex("""\b[GC6]A[PF]\b""").containsMatchIn(line(front))
        // แบบย่อ 3 แถวเวลาของเราคือระยะถึงคันหน้า แบบเต็มเป็นระยะถึงผู้นำ ต้องลบกัน
        val ahead = when {
            front == null || myGap == null -> null
            compact || front.pos == 1 -> myGap
            else -> gap(front)?.let { myGap - it }
        }?.takeIf { it >= 0 }
        // แบบย่อ 3 แถว เวลาคันหลังนับจากเราอยู่แล้ว (เทียบจากคลิปจริง) แบบเต็มนับจากผู้นำ
        val behindGap = back?.let { gap(it) }?.let { b ->
            if (compact || me.pos == 1) b else myGap?.let { b - it }
        }?.takeIf { it >= 0 }
        return BoardRow(
            me.tag, me.pos, front?.tag, ahead, mine.contains("PIT"),
            Regex("""(?:^|\D)(\d{1,2})S\b""").find(mine)?.groupValues?.get(1)?.toInt(),
            findRing(me, h, pixel), back?.tag, behindGap, if (compact) null else myGap
        )
    }

    private fun isGreen(r: Row, h: Int, pixel: (Int, Int) -> Int): Boolean {
        val n = (103..130 step 3).count {
            val p = pixel(r.x + h * it / 1000, r.cy)
            val red = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
            g > 110 && g > red * 1.4 && g > b * 1.4
        }
        return n >= 7
    }

    private fun compound(p: Int): String? {
        val r = p shr 16 and 255; val g = p shr 8 and 255; val b = p and 255
        if (minOf(r, g, b) > 170) return "HARD"
        return when (Colors.classify(p)) { Wear.RED -> "SOFT"; Wear.YELLOW -> "MED"; else -> null }
    }

    /** วงกลมหน้าเลขอันดับ: สีคือชนิดยาง ข้างในดำและมีเลขรอบยาง */
    private fun findRing(row: Row, h: Int, pixel: (Int, Int) -> Int): Ring? {
        val radius = h * 0.0110
        var best: Ring? = null; var bestScore = 0.6
        val reach = (h * 0.008).toInt()
        for (dy in -reach / 2..reach / 2) for (dx in -reach..reach) {
            val cx = (row.x - h * 0.0755).toInt() + dx; val cy = row.cy + dy
            val seen = HashMap<String, Int>(); var dark = 0
            for (i in 0 until 24) {
                val a = i * Math.PI / 12
                compound(pixel((cx + radius * cos(a)).toInt(), (cy + radius * sin(a)).toInt()))?.let { seen[it] = (seen[it] ?: 0) + 1 }
                val q = pixel((cx + radius * 0.6 * cos(a)).toInt(), (cy + radius * 0.6 * sin(a)).toInt())
                if (maxOf(q shr 16 and 255, q shr 8 and 255, q and 255) < 110) dark++
            }
            val top = seen.maxByOrNull { it.value } ?: continue
            val score = top.value / 24.0 * 0.7 + dark / 24.0 * 0.3
            if (score > bestScore) { bestScore = score; best = Ring(top.key, cx, cy, radius.toInt()) }
        }
        return best
    }
}

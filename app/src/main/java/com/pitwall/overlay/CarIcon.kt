package com.pitwall.overlay

enum class Wear(val dot: String) { GREEN("🟢"), YELLOW("🟡"), ORANGE("🟠"), RED("🔴") }

/** สีของแต่ละชิ้นในไอคอนรถ null = ชิ้นนั้นเป็นสีดำหรือหายไป */
data class Car(
    val body: Wear?, val wingL: Wear?, val wingR: Wear?, val rearWing: Wear?,
    val fl: Wear?, val fr: Wear?, val rl: Wear?, val rr: Wear?
) {
    val worstTyre: Wear? get() = listOfNotNull(fl, fr, rl, rr).maxOrNull()
    val wheelMissing get() = fl == null || fr == null || rl == null || rr == null
    val wingBroken get() = wingL == null || wingR == null || wingL >= Wear.ORANGE || wingR >= Wear.ORANGE
}

object Colors {
    fun classify(argb: Int): Wear? {
        val r = argb shr 16 and 255; val g = argb shr 8 and 255; val b = argb and 255
        val max = maxOf(r, g, b); val min = minOf(r, g, b)
        if (max < 150 || (max - min) < max * 0.6) return null
        val d = (max - min).toDouble()
        val hue = when (max) {
            r -> 60 * ((g - b) / d)
            g -> 60 * ((b - r) / d + 2)
            else -> 60 * ((r - g) / d + 4)
        }
        return when {
            hue < -15 -> null
            hue < 15 -> Wear.RED
            hue < 42 -> Wear.ORANGE
            hue < 75 -> Wear.YELLOW
            hue <= 160 -> Wear.GREEN
            else -> null
        }
    }
}

/**
 * หาไอคอนรถข้างเลขเกียร์ด้วยการเลื่อนแม่แบบหาจุดที่ตรงที่สุด จึงไม่ผูกกับรุ่นมือถือ
 * หัวรถหันซ้าย แถวบนจึงเป็นฝั่งขวาของคนขับ
 * N ตัวถัง, L/R ปีกหน้า, X ปีกหลัง, a หน้าซ้าย, b หน้าขวา, c หลังซ้าย, d หลังขวา (1 ช่อง = 2 พิกเซลที่จอสูง 1080)
 */
class CarIcon {
    private var last: Pair<Int, Int>? = null

    fun read(w: Int, h: Int, pixel: (Int, Int) -> Int): Car? {
        val s = h / 1080.0
        val gw = MASK[0].length + 2 * REACH; val gh = MASK.size + 2 * REACH
        val grid = arrayOfNulls<Wear>(gw * gh)
        for (gy in 0 until gh) for (gx in 0 until gw) {
            val x = (w - (2436 - 1904 - 2 * (gx - REACH)) * s).toInt()
            val y = ((417 + 2 * (gy - REACH)) * s).toInt()
            if (x in 0 until w && y in 0 until h) grid[gy * gw + gx] = Colors.classify(pixel(x, y))
        }
        fun score(dx: Int, dy: Int): Double {
            var hit = 0; var miss = 0
            for (y in MASK.indices) for (x in MASK[y].indices) if (grid[(y + dy) * gw + x + dx] != null) {
                if (MASK[y][x] == '.') miss++ else hit++
            }
            return hit / FILLED.toDouble() - miss / EMPTY.toDouble()
        }
        var at = last?.takeIf { score(it.first, it.second) >= GOOD }
        if (at == null) {
            var best = GOOD
            for (dy in 0..2 * REACH) for (dx in 0..2 * REACH) {
                val v = score(dx, dy)
                if (v > best) { best = v; at = dx to dy }
            }
        }
        last = at ?: return null
        val (dx, dy) = at
        fun part(k: Char): Wear? {
            val n = IntArray(4); var all = 0
            for (y in MASK.indices) for (x in MASK[y].indices) if (MASK[y][x] == k) {
                all++; grid[(y + dy) * gw + x + dx]?.let { n[it.ordinal]++ }
            }
            val i = n.indices.maxByOrNull { n[it] }!!
            return if (n[i] >= all * 0.45) Wear.values()[i] else null
        }
        return Car(part('N') ?: return null, part('L'), part('R'), part('X'), part('a'), part('b'), part('c'), part('d'))
    }

    companion object {
        private const val REACH = 25
        private const val GOOD = 0.55
        private val MASK = arrayOf(
        ".........bbbbbbbb................dddddd..........",
        "..RRRRR..bbbbbbbb...............dddddddd.........",
        "..RRRRR..bbbbbbbb...............dddddddd.........",
        "..RRRRR..bbbbbbbb...............dddddddd.........",
        "..RRRRR...bbbbbb.................dddddd...XXXXX..",
        "..RRRRR.....NNN..............NNNNNNNNNN..XXXXXX..",
        "..RRRRR.....NNNN.........NN.NNNNNNNNNNN..XXXXXX..",
        "..RRRRR.....NN.N........NNN.NNNNNNNNNNN..XXXXXX..",
        "..RRRRR...............NNNNN.NNNNNNNNNNN..XXXXXX..",
        "..RRRRRRNNNNNNNNNNNNNNNNNNN.NNNNNNNNNNNN.XXXXXX..",
        ".NNNNNNNNNNNNNNNNNNNNNN.NNNNNNN.NNNNNNNNNXXXXXX..",
        ".NNNNNNNNNNNNNNNNNNNNNN.NNNNNNN.NNNNNNNNNXXXXXX..",
        ".NNNNNNNNNNNNNNNNNNNNNN.NNNNNNN.NNNNNNNNNXXXXXX..",
        ".NNNNNNNNNNNNNNNNNNNNNNNNNN..NNNNNNNNNNN.XXXXXX..",
        "..LLLL................NNNNN.NNNNNNNNNNN..XXXXXX..",
        ".LLLLLL.....NN.N........NNN.NNNNNNNNNNN..XXXXXX..",
        ".LLLLLL.....NNNN.........NN.NNNNNNNNNNN..XXXXXX..",
        "..LLLLL.....NNN.............NNNNNNNNNNN..XXXXXX..",
        ".LLLLLL...aaaaaa.................cccccc..XXXXXX..",
        "..LLLLL..aaaaaaaa...............cccccccc.........",
        "..LLLLL..aaaaaaaa...............cccccccc.........",
        "..LLLLL..aaaaaaaa...............cccccccc.........",
        ".........aaaaaaaa................ccccccc.........",
        )
        private val FILLED = MASK.sumOf { r -> r.count { it != '.' } }
        private val EMPTY = MASK.sumOf { r -> r.count { it == '.' } }
    }
}

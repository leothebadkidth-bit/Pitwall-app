package com.pitwall.overlay

enum class Wear(val dot: String) { GREEN("🟢"), YELLOW("🟡"), ORANGE("🟠"), RED("🔴") }

/** อุณหภูมิยางตามสีไอคอนล้อ ฟ้าคือเย็น เขียวคือพอดี */
enum class Heat { COLD, GOOD, WARM, HOT }

/** สีของแต่ละชิ้นในไอคอนรถ null = ชิ้นนั้นเป็นสีดำหรือหายไป */
data class Car(
    val body: Wear?, val wingL: Wear?, val wingR: Wear?, val rearWing: Wear?,
    val fl: Wear?, val fr: Wear?, val rl: Wear?, val rr: Wear?,
    /** ปีกหน้าเป็นสีดำ แปลว่าหัก */
    val brokenL: Boolean = false, val brokenR: Boolean = false
) {
    val worstTyre: Wear? get() = listOfNotNull(fl, fr, rl, rr).maxOrNull()
    val seenTyres get() = listOfNotNull(fl, fr, rl, rr).size
}

object Colors {
    /** สีฟ้าเรืองแสงตอนเปิดปีก */
    fun isBlue(argb: Int): Boolean {
        val r = argb shr 16 and 255; val g = argb shr 8 and 255; val b = argb and 255
        return b > 130 && b > r * 1.3 && b > g * 1.25
    }
    fun isCyan(argb: Int): Boolean {
        val r = argb shr 16 and 255; val g = argb shr 8 and 255; val b = argb and 255
        return g > 150 && b > 150 && r < minOf(g, b) * 0.6 && kotlin.math.abs(g - b) < 70
    }
    fun isDark(argb: Int) = maxOf(argb shr 16 and 255, argb shr 8 and 255, argb and 255) < 70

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
    /** ตำแหน่งล่าสุดที่เจอไอคอนรถ ใช้ต่อได้แม้ตอนเปิดปีก */
    private var place: Pair<Int, Int>? = null

    fun read(w: Int, h: Int, pixel: (Int, Int) -> Int): Car? {
        val s = h / 1080.0
        val gw = MASK[0].length + 2 * REACH; val gh = MASK.size + 2 * REACH
        val grid = arrayOfNulls<Wear>(gw * gh)
        val raw = IntArray(gw * gh) { 0x808080 }
        for (gy in 0 until gh) for (gx in 0 until gw) {
            val x = (w - (2436 - 1904 - 2 * (gx - REACH)) * s).toInt()
            val y = ((417 + 2 * (gy - REACH)) * s).toInt()
            if (x in 0 until w && y in 0 until h) {
                raw[gy * gw + gx] = pixel(x, y)
                grid[gy * gw + gx] = Colors.classify(raw[gy * gw + gx])
            }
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
        place = at
        val (dx, dy) = at
        fun share(k: Char, test: (Int) -> Boolean): Double {
            var n = 0; var all = 0
            for (y in MASK.indices) for (x in MASK[y].indices) if (MASK[y][x] == k) { all++; if (test(raw[(y + dy) * gw + x + dx])) n++ }
            return n / all.toDouble()
        }
        // เปิดปีกอยู่ แสงฟ้ากลบทั้งปีกและล้อข้างๆ อ่านอะไรไม่ได้ ให้ใช้ค่าก่อนหน้าไปก่อน
        if ("LRX".any { share(it, Colors::isBlue) > 0.25 }) return null
        fun part(k: Char): Wear? {
            val n = IntArray(4); var all = 0
            for (y in MASK.indices) for (x in MASK[y].indices) if (MASK[y][x] == k) {
                all++; grid[(y + dy) * gw + x + dx]?.let { n[it.ordinal]++ }
            }
            val i = n.indices.maxByOrNull { n[it] }!!
            return if (n[i] >= all * 0.45) Wear.values()[i] else null
        }
        return Car(part('N') ?: return null, part('L'), part('R'), part('X'), part('a'), part('b'), part('c'), part('d'),
            share('L', Colors::isDark) > 0.55, share('R', Colors::isDark) > 0.55)
    }

    /** อ่านสีวงล้อข้างตัวเลขอุณหภูมิ อยู่ห่างจากไอคอนรถคงที่ ต้องเรียกหลัง read */
    fun heat(w: Int, h: Int, pixel: (Int, Int) -> Int): Heat? {
        val (dx, dy) = place ?: return null
        val s = h / 1080.0
        val x0 = w - (532 - 2 * (dx - REACH)) * s; val y0 = (417 + 2 * (dy - REACH)) * s
        var best: Heat? = null; var bestN = RING * 7 / 10
        for (ox in 330..358 step 3) for (oy in 17..28 step 3) {
            val n = IntArray(4)
            for (i in 0 until RING) {
                val a = 2 * Math.PI * i / RING
                val p = pixel((x0 + (ox + 21.5 * Math.cos(a)) * s).toInt(), (y0 + (oy + 21.5 * Math.sin(a)) * s).toInt())
                val k = if (Colors.isCyan(p)) Heat.COLD else when (Colors.classify(p)) {
                    Wear.GREEN -> Heat.GOOD; Wear.YELLOW -> Heat.WARM; Wear.ORANGE, Wear.RED -> Heat.HOT; else -> null
                }
                if (k != null) n[k.ordinal]++
            }
            val i = n.indices.maxByOrNull { n[it] }!!
            if (n[i] > bestN) { bestN = n[i]; best = Heat.values()[i] }
        }
        return best
    }

    companion object {
        private const val RING = 32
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

package com.pitwall.overlay

enum class Wear(val dot: String) { GREEN("🟢"), YELLOW("🟡"), ORANGE("🟠"), RED("🔴") }

/** สีของล้อทั้งสี่จากไอคอนรถ null = มองไม่เห็นล้อนั้นในไอคอน */
data class Wheels(val fl: Wear?, val fr: Wear?, val rl: Wear?, val rr: Wear?) {
    val all get() = listOf(fl, fr, rl, rr)
    val worst: Wear? get() = all.filterNotNull().maxOrNull()
    val missing get() = all.count { it == null }
}

/**
 * อ่านไอคอนรถข้างเลขเกียร์ พิกัดวัดจากภาพแคปจริงขนาด 2436x1080 โดยยึดขอบขวาของจอ
 * หัวรถในไอคอนหันซ้าย ล้อแถวบนจึงเป็นฝั่งขวาของคนขับ
 */
object CarIcon {
    private const val REF_W = 2436
    private const val REF_H = 1080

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
            hue in -15.0..15.0 -> Wear.RED
            hue in 15.0..42.0 -> Wear.ORANGE
            hue in 42.0..75.0 -> Wear.YELLOW
            hue in 75.0..160.0 -> Wear.GREEN
            else -> null
        }
    }

    /** คืน null เมื่อไม่เห็นไอคอนรถบนจอ */
    fun read(w: Int, h: Int, pixel: (Int, Int) -> Int): Wheels? {
        val s = h / REF_H.toDouble()
        fun box(x0: Int, y0: Int, x1: Int, y1: Int): Wear? {
            val count = IntArray(Wear.values().size); var n = 0
            for (y in y0..y1 step 2) for (x in x0..x1 step 2) {
                val px = (w - (REF_W - x) * s).toInt(); val py = (y * s).toInt()
                if (px !in 0 until w || py !in 0 until h) return null
                n++; classify(pixel(px, py))?.let { count[it.ordinal]++ }
            }
            val best = count.indices.maxByOrNull { count[it] }!!
            return if (count[best] * 10 >= n * 6) Wear.values()[best] else null
        }
        // ตัวถังต้องเห็นชัดก่อน ไม่งั้นถือว่าไม่ใช่หน้าขับรถ
        if (box(1964, 430, 1978, 434) == null || box(1964, 446, 1978, 450) == null || box(1910, 438, 1940, 442) == null) return null
        return Wheels(
            fl = box(1924, 456, 1934, 460), fr = box(1924, 418, 1934, 422),
            rl = box(1970, 456, 1980, 460), rr = box(1970, 418, 1980, 422)
        )
    }
}

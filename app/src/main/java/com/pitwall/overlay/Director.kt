package com.pitwall.overlay

/** ตัดสินใจว่าควรพูดหรือเงียบ วิศวกรจริงเงียบเป็นส่วนใหญ่และพูดเฉพาะที่คนขับต้องรู้ */
class Director(var talk: Talk = Talk.NORMAL) {
    enum class Talk(val label: String, val quietMs: Long) {
        LOW("น้อย (เฉพาะเรื่องสำคัญ)", Long.MAX_VALUE), NORMAL("ปกติ", 50_000), HIGH("เยอะ", 25_000)
    }

    private var waiting: Radio? = null
    private var waitingSince = 0L
    private var lastEnd = -1_000_000L
    private var lastAny = HashMap<String, Long>()

    fun offer(r: Radio, now: Long) {
        if (r.topic != "ask") {
            if (talk == Talk.LOW && !r.urgent && r.topic != "alert" && r.topic != "tyre") return
            val last = lastAny[r.en]
            if (last != null && now - last < 45_000) return
            lastAny[r.topic]?.let { if (now - it < cooldown(r)) return }
        }
        val w = waiting?.takeIf { now - waitingSince < fresh(it) }
        if (w == null || rank(r) >= rank(w)) { waiting = r; waitingSince = now }
    }

    /** ข้อความที่ถึงเวลาพูด ข้อมูลที่รอนานจนเก่าแล้วจะทิ้งไปเลย */
    fun next(now: Long): Radio? {
        val r = waiting ?: return null
        if (now - waitingSince > fresh(r)) { waiting = null; return null }
        val quiet = when {
            r.topic == "ask" -> 0
            r.urgent -> 1_500
            r.topic == "alert" || r.topic == "tyre" -> 15_000
            r.topic == "temp" -> minOf(20_000L, talk.quietMs)
            else -> talk.quietMs
        }
        if (now - lastEnd < quiet) return null
        waiting = null
        lastAny[r.topic] = now; lastAny[r.en] = now
        return r
    }

    /** เงียบมานานพอที่จะรายงานเรื่องทั่วไปได้แล้ว */
    fun wantsInfo(now: Long) = talk != Talk.LOW && waiting == null && now - lastEnd >= talk.quietMs

    fun ended(now: Long) { lastEnd = now }

    private fun rank(r: Radio) = if (r.topic == "ask") 3 else if (r.urgent) 2 else if (r.topic == "alert" || r.topic == "tyre") 1 else 0
    private fun fresh(r: Radio) = if (r.urgent) 20_000L else if (r.topic == "tyre") 30_000L else if (r.topic == "temp") 12_000L else 6_000L
    private fun cooldown(r: Radio) = if (r.topic == "alert") 90_000L else if (r.topic == "temp") 120_000L else 0L
}

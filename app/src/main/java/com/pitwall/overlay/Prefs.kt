package com.pitwall.overlay

import android.content.Context

/** ค่าที่ผู้เล่นตั้งเอง เก็บไว้ในเครื่อง */
class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("pitwall", Context.MODE_PRIVATE)
    var driver: String
        get() = p.getString("driver", "MAI")!!
        set(v) = p.edit().putString("driver", v).apply()
    var team: String
        get() = p.getString("team", "TEAM RADIO")!!
        set(v) = p.edit().putString("team", v).apply()
    var color: Int
        get() = p.getInt("color", COLORS[0])
        set(v) = p.edit().putInt("color", v).apply()
    var thai: Boolean
        get() = p.getBoolean("thai", false)
        set(v) = p.edit().putBoolean("thai", v).apply()

    /** ปุ่มถามแบบลอย */
    var askButton: Boolean
        get() = p.getBoolean("askButton", true)
        set(v) = p.edit().putBoolean("askButton", v).apply()
    /** ตำแหน่งปุ่มลอย slot 0 = ถาม, slot 1 = คุย */
    fun askPos(landscape: Boolean, slot: Int = 0): Pair<Float, Float> {
        val k = key(landscape, slot)
        return if (landscape) p.getFloat("askX$k", 0.62f + 0.1f * slot) to p.getFloat("askY$k", 0.02f)
            else p.getFloat("askX$k", 0.96f) to p.getFloat("askY$k", 0.4f + 0.1f * slot)
    }
    fun setAskPos(landscape: Boolean, x: Float, y: Float, slot: Int = 0) {
        val k = key(landscape, slot)
        p.edit().putFloat("askX$k", x).putFloat("askY$k", y).apply()
    }
    private fun key(landscape: Boolean, slot: Int) = (if (landscape) "L" else "P") + (if (slot == 0) "" else "$slot")

    /** เอฟเฟกต์วิทยุทีม */
    var radioFx: Boolean
        get() = p.getBoolean("radioFx", true)
        set(v) = p.edit().putBoolean("radioFx", v).apply()
    var talk: Director.Talk
        get() = Director.Talk.values().getOrElse(p.getInt("talk", 1)) { Director.Talk.NORMAL }
        set(v) = p.edit().putInt("talk", v.ordinal).apply()
    var pitch: Float
        get() = p.getFloat("pitch", 0.88f)
        set(v) = p.edit().putFloat("pitch", v).apply()
    fun voice(thai: Boolean): String? = p.getString(if (thai) "voiceTh" else "voiceEn", null)
    /** ชุดเสียงที่อัดไว้ null = ใช้เสียงของเครื่อง */
    fun clipVoice(): String? = if (thai) null else (voice(false) ?: MILES).takeIf { it == MILES || it == ARCHIE }
    fun setVoice(thai: Boolean, name: String) = p.edit().putString(if (thai) "voiceTh" else "voiceEn", name).apply()

    companion object {
        const val ARCHIE = "archie"
        const val MILES = "miles"
        val COLORS = listOf("#E10600", "#FF8000", "#00D2BE", "#3671C6", "#229971", "#FF87BC", "#F5D000")
            .map { android.graphics.Color.parseColor(it) }
    }
}

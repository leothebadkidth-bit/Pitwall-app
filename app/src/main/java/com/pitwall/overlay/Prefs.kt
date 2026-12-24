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
        get() = p.getBoolean("thai", true)
        set(v) = p.edit().putBoolean("thai", v).apply()

    companion object {
        val COLORS = listOf("#E10600", "#FF8000", "#00D2BE", "#3671C6", "#229971", "#FF87BC", "#F5D000")
            .map { android.graphics.Color.parseColor(it) }
    }
}

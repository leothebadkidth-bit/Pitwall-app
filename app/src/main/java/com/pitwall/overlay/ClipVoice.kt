package com.pitwall.overlay

import java.io.InputStream
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

/** เสียงวิศวกรที่อัดไว้ล่วงหน้า ต่อประโยคจากคลิปสั้นๆ ใช้ได้โดยไม่ต้องมีเน็ต */
class ClipVoice(index: InputStream, audio: InputStream) {
    private class Clip(val at: Int, val size: Int)
    private val data = audio.use { it.readBytes() }
    private val clips = index.bufferedReader().use { it.readLines() }.filter { it.isNotBlank() }.associate {
        val (at, size, text) = it.split("\t", limit = 3)
        text.lowercase().trimEnd('.', ',', '!') to Clip(at.toInt(), size.toInt())
    }
    private val keys = clips.keys.sortedByDescending { it.length }

    /** แบ่งประโยคเป็นคลิป เลือกคลิปที่ยาวที่สุดก่อน คืน null ถ้ามีคำที่ไม่ได้อัดไว้ */
    fun plan(line: String): List<String>? {
        val s = line.lowercase(); val out = mutableListOf<String>(); var i = 0
        while (true) {
            while (i < s.length && s[i] in " .,!") i++
            if (i == s.length) return out
            val k = keys.firstOrNull { k ->
                val e = i + k.length
                s.startsWith(k, i) && (e == s.length || !(s[e].isLetterOrDigit() || (s[e] == '.' && e + 1 < s.length && s[e + 1].isDigit())))
            } ?: return null
            out += k; i += k.length
        }
    }

    fun speak(line: String): Pcm? {
        val parts = plan(line)?.map { clips.getValue(it) } ?: return null
        if (parts.isEmpty()) return null
        val gap = RATE * 7 / 100
        val out = FloatArray(parts.sumOf { it.size } + gap * (parts.size - 1))
        var o = 0
        for (c in parts) {
            for (i in 0 until c.size) {
                val u = (data[c.at + i].toInt() and 255) / 127.5 - 1
                out[o + i] = (sign(u) * (256.0.pow(abs(u)) - 1) / 255).toFloat()
            }
            o += c.size + gap
        }
        return Pcm(RATE, out)
    }

    companion object { const val RATE = 12000 }
}

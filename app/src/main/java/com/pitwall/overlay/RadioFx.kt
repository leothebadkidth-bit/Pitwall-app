package com.pitwall.overlay

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

class Pcm(val rate: Int, val samples: FloatArray)

/** ทำให้เสียงพูดสะอาดๆ ฟังเหมือนผ่านวิทยุทีม */
object RadioFx {
    fun readWav(b: ByteArray): Pcm? {
        if (b.size < 44 || String(b, 0, 4, Charsets.US_ASCII) != "RIFF") return null
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        var at = 12; var rate = 0; var ch = 1
        while (at + 8 <= b.size) {
            val id = String(b, at, 4, Charsets.US_ASCII)
            val size = bb.getInt(at + 4)
            val body = at + 8
            if (id == "fmt ") {
                if (bb.getShort(body).toInt() != 1 || bb.getShort(body + 14).toInt() != 16) return null
                ch = bb.getShort(body + 2).toInt(); rate = bb.getInt(body + 4)
            } else if (id == "data") {
                if (rate <= 0 || ch < 1) return null
                // บางเครื่องเขียนขนาดในหัวไฟล์ไม่ถูก ใช้ขนาดไฟล์จริงเป็นเพดาน
                val bytes = if (size <= 0 || size > b.size - body) b.size - body else size
                val n = bytes / 2 / ch
                return if (n == 0) null else Pcm(rate, FloatArray(n) { bb.getShort(body + it * 2 * ch) / 32768f })
            }
            if (size < 0) return null
            at = body + size + (size and 1)
        }
        return null
    }

    fun writeWav(p: Pcm): ByteArray {
        val n = p.samples.size * 2
        val bb = ByteBuffer.allocate(44 + n).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(p.rate).putInt(p.rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(n)
        p.samples.forEach { bb.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        return ByteArrayOutputStream(44 + n).apply { write(bb.array()) }.toByteArray()
    }

    /** ฟิลเตอร์ biquad แบบ Butterworth */
    private fun filter(x: FloatArray, rate: Int, hz: Double, high: Boolean) {
        val w = 2 * PI * hz / rate; val c = cos(w); val al = sin(w) / 1.4142
        val a0 = 1 + al; val a1 = -2 * c / a0; val a2 = (1 - al) / a0
        val b1 = (if (high) -(1 + c) else 1 - c) / a0
        val b0 = abs(b1) / 2
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        for (i in x.indices) {
            val v = x[i].toDouble()
            val y = b0 * v + b1 * x1 + b0 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = v; y2 = y1; y1 = y; x[i] = y.toFloat()
        }
    }

    fun apply(p: Pcm, seed: Int = 7): Pcm {
        val rate = p.rate
        val rnd = Random(seed)
        val v = p.samples.copyOf()
        val low = minOf(3500.0, rate * 0.42)
        repeat(2) { filter(v, rate, 300.0, true); filter(v, rate, low, false) }
        // กดเสียงดังเบาแค่บางส่วน เก็บน้ำหนักเสียงของคนไว้ และดันให้แตกเพียงเล็กน้อย
        val attack = exp(-1.0 / (rate * 0.004)).toFloat(); val release = exp(-1.0 / (rate * 0.12)).toFloat()
        var env = 0f
        for (i in v.indices) {
            val a = abs(v[i])
            env = if (a > env) attack * env + (1 - attack) * a else release * env + (1 - release) * a
            v[i] = tanh(v[i] / Math.pow(max(env, 0.03f).toDouble(), 0.6).toFloat() * 1.15f) * 0.75f
        }
        filter(v, rate, low, false)

        fun secs(s: Double) = (rate * s).toInt()
        val head = secs(0.30); val tail = secs(0.26)
        val hiss = FloatArray(head + v.size + tail) { rnd.nextFloat() * 2 - 1 }
        filter(hiss, rate, 700.0, true); filter(hiss, rate, low, false)
        val out = FloatArray(hiss.size)
        for (i in out.indices) {
            val inTail = i - head - v.size
            // ซ่าเบาๆ ตลอดประโยค และซ่าดังสั้นๆ ตอนปล่อยปุ่มวิทยุ
            val level = if (inTail in 0 until secs(0.11)) 0.30f else if (inTail >= 0) 0f else 0.022f
            out[i] = hiss[i] * level + if (i - head in v.indices) v[i - head] else 0f
        }
        // บี๊บเปิดสองจังหวะ
        for ((start, hz) in listOf(0.02 to 1250.0, 0.13 to 1650.0)) {
            val len = secs(0.075); val from = secs(start)
            for (i in 0 until len) {
                val fade = minOf(1f, minOf(i, len - i) / (rate * 0.006f))
                out[from + i] += (sin(2 * PI * hz * i / rate) * 0.26 * fade).toFloat()
            }
        }
        return Pcm(rate, out)
    }
}

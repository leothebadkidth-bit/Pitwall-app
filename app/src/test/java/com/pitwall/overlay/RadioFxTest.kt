package com.pitwall.overlay

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class RadioFxTest {
    private val rate = 24000
    private fun tone(hz: Double, amp: Float = 0.3f) = Pcm(rate, FloatArray(rate) { (sin(2 * PI * hz * it / rate) * amp).toFloat() })
    private fun rms(x: FloatArray, from: Int, to: Int): Double { var s = 0.0; for (i in from until to) s += x[i] * x[i]; return sqrt(s / (to - from)) }
    private fun mid(p: Pcm) = RadioFx.apply(p).samples.let { rms(it, it.size / 2 - 4000, it.size / 2 + 4000) }

    @Test fun wavRoundTrip() {
        val a = tone(1000.0); val b = RadioFx.readWav(RadioFx.writeWav(a))!!
        assertEquals(rate, b.rate); assertEquals(a.samples.size, b.samples.size); assertEquals(a.samples[777], b.samples[777], 1e-3f)
        assertNull(RadioFx.readWav(ByteArray(100)))
    }
    @Test fun cutsBassAndTrebleKeepsVoice() {
        val voice = mid(tone(1200.0))
        assertTrue(voice > 0.3); assertTrue(mid(tone(90.0)) < voice / 4); assertTrue(mid(tone(9000.0)) < voice / 4)
    }
    @Test fun quietAndLoudSpeechComeOutAlikeWithoutClipping() {
        val q = mid(tone(1000.0, 0.1f)); val l = mid(tone(1000.0, 0.9f))
        assertTrue(q < l && q > l * 0.35)
        assertTrue(RadioFx.apply(tone(1000.0, 0.95f)).samples.all { abs(it) < 1f })
    }
    @Test fun silenceStaysNearlySilent() { assertTrue(mid(Pcm(rate, FloatArray(rate))) < 0.03) }
}
